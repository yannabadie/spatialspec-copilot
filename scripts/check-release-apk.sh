#!/bin/bash
# Guard for the release APK: exact permissions, merged-manifest network policy, no receiver open
# to other applications, and no secret, prompt text or debug command in DEX or resources.
#
# Usage:
#   scripts/check-release-apk.sh <apk>              # network branch: INTERNET + exactly one .run.app
#   scripts/check-release-apk.sh --offline <apk>    # offline build: no INTERNET and no .run.app
set -euo pipefail

usage() {
  echo "Usage: scripts/check-release-apk.sh [--offline] <apk>" >&2
}

OFFLINE=0
APK=""
for arg in "$@"; do
  case "$arg" in
    --offline)
      OFFLINE=1
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    --*)
      echo "Unknown option: $arg" >&2
      usage
      exit 2
      ;;
    *)
      if [ -n "$APK" ]; then
        echo "Expected exactly one APK path" >&2
        usage
        exit 2
      fi
      APK="$arg"
      ;;
  esac
done

if [ -z "$APK" ]; then
  usage
  exit 2
fi
if [ ! -f "$APK" ]; then
  echo "APK not found: $APK" >&2
  exit 2
fi
if [ ! -r "$APK" ]; then
  echo "APK not readable: $APK" >&2
  exit 2
fi

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
PROMPT_FILE="$ROOT_DIR/contracts/change-request-v1/system_v1.txt"

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
AAPT2_BIN="${AAPT2:-}"
if [ -z "$AAPT2_BIN" ] && [ -d "$SDK_ROOT/build-tools" ]; then
  AAPT2_BIN="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name aapt2 2>/dev/null | sort | tail -1)"
fi
if [ -z "$AAPT2_BIN" ] || [ ! -x "$AAPT2_BIN" ]; then
  echo "aapt2 not found (set ANDROID_HOME or AAPT2)" >&2
  exit 2
fi
if ! command -v unzip >/dev/null 2>&1; then
  echo "unzip is required" >&2
  exit 2
fi
if ! command -v strings >/dev/null 2>&1; then
  echo "strings is required" >&2
  exit 2
fi
if ! command -v python3 >/dev/null 2>&1; then
  echo "python3 is required for the UTF-16LE scan" >&2
  exit 2
fi

FAILURES=0
fail() {
  FAILURES=$((FAILURES + 1))
  echo "FAIL: $*" >&2
}

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/check-release-apk.XXXXXX")"
trap 'rm -rf "$WORK_DIR"' EXIT

# 1. Exact requested permissions.
PERMS_RAW="$("$AAPT2_BIN" dump permissions "$APK")"
PACKAGE="$(printf '%s\n' "$PERMS_RAW" | sed -n "s/^package: *//p" | head -1)"
if [ -z "$PACKAGE" ]; then
  PACKAGE="$(printf '%s\n' "$PERMS_RAW" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -1)"
fi
if [ -z "$PACKAGE" ]; then
  fail "could not read package name from aapt2 dump permissions"
  PACKAGE="com.yannabadie.spatialspeccopilot"
fi
PERM_SPATIAL="com.picovr.permission.SPATIAL_DATA"
PERM_INTERNET="android.permission.INTERNET"
PERM_DYNAMIC="$PACKAGE.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
ACTUAL_PERMS="$(printf '%s\n' "$PERMS_RAW" | sed -n "s/^uses-permission[^:]*: name='\([^']*\)'.*/\1/p" | sort)"
if [ "$OFFLINE" -eq 1 ]; then
  EXPECTED_PERMS="$(printf '%s\n%s\n' "$PERM_SPATIAL" "$PERM_DYNAMIC" | sort)"
  EXPECTED_MODE="offline (no INTERNET)"
else
  EXPECTED_PERMS="$(printf '%s\n%s\n%s\n' "$PERM_SPATIAL" "$PERM_INTERNET" "$PERM_DYNAMIC" | sort)"
  EXPECTED_MODE="network (INTERNET allowed)"
fi
if [ "$ACTUAL_PERMS" != "$EXPECTED_PERMS" ]; then
  fail "permissions mismatch ($EXPECTED_MODE); expected: $(printf '%s' "$EXPECTED_PERMS" | tr '\n' ' ') / actual: $(printf '%s' "$ACTUAL_PERMS" | tr '\n' ' ')"
fi

# 2. Merged manifest: cleartext forbidden, no networkSecurityConfig, no debuggable, no receiver
# open to other applications. The text is read from a file, not through `printf ... | grep -q`:
# grep closes the pipe at its first match, and with `pipefail` a text it found counts as missing.
MANIFEST_TREE="$WORK_DIR/manifest.txt"
"$AAPT2_BIN" dump xmltree "$APK" --file AndroidManifest.xml > "$MANIFEST_TREE"
if ! grep -q 'usesCleartextTraffic.*=false' "$MANIFEST_TREE"; then
  fail "merged manifest must set android:usesCleartextTraffic=\"false\""
fi
if grep -q 'usesCleartextTraffic.*=true' "$MANIFEST_TREE"; then
  fail "merged manifest must not set android:usesCleartextTraffic=\"true\""
fi
if grep -q 'networkSecurityConfig' "$MANIFEST_TREE"; then
  fail "merged manifest must not declare android:networkSecurityConfig"
fi
if grep -q ':debuggable(' "$MANIFEST_TREE"; then
  fail "merged manifest must not declare android:debuggable"
fi
if grep -q 'ProfileInstallReceiver' "$MANIFEST_TREE"; then
  fail "merged manifest must not declare androidx.profileinstaller.ProfileInstallReceiver"
fi
# In this dump an element is a line `E: name`, followed by its own attributes, one per line.
EXPORTED_RECEIVERS="$(awk '
  function tell() { if (receiver && exported) print name }
  /^ *E: / { tell(); receiver = ($2 == "receiver"); exported = 0; name = "without a name"; next }
  receiver && /:exported\(0x[0-9a-f]+\)=true/ { exported = 1 }
  receiver && /:name\(0x[0-9a-f]+\)="/ { name = $0; sub(/^[^"]*"/, "", name); sub(/".*$/, "", name) }
  END { tell() }
' "$MANIFEST_TREE")"
while IFS= read -r receiver; do
  [ -z "$receiver" ] && continue
  fail "merged manifest must not declare an exported receiver: $receiver"
done <<EOF
$EXPORTED_RECEIVERS
EOF

# 3. Extract the archive and scan every payload entry except signatures.
# Entries are written to numbered files: AGP resource shrinking can produce names that collide
# on a case-insensitive filesystem (for example res/9N.9.png and res/9n.9.png), which makes a
# plain `unzip -d` prompt or overwrite. Reading each entry separately keeps every payload byte.
EXTRACT_DIR="$WORK_DIR/extracted"
mkdir -p "$EXTRACT_DIR"
ENTRY_LIST="$WORK_DIR/entries.txt"
if ! unzip -Z1 "$APK" > "$ENTRY_LIST" 2>/dev/null; then
  fail "APK is not a readable zip archive"
else
  ENTRY_INDEX=0
  EXTRACT_ERROR=0
  while IFS= read -r entry; do
    case "$entry" in
      ""|*/)
        continue
        ;;
      META-INF/*)
        # Only JAR/APK signature artifacts are skipped; other META-INF payloads are scanned.
        base_entry="${entry#META-INF/}"
        case "$base_entry" in
          */*)
            ;;
          *)
            upper_base="$(printf '%s' "$base_entry" | tr '[:lower:]' '[:upper:]')"
            case "$upper_base" in
              MANIFEST.MF|*.SF|*.RSA|*.DSA|*.EC)
                continue
                ;;
            esac
            ;;
        esac
        ;;
    esac
    ENTRY_INDEX=$((ENTRY_INDEX + 1))
    target="$EXTRACT_DIR/entry-$ENTRY_INDEX.bin"
    # unzip treats member names as wildcard patterns; escape \, [, ], * and ? to read literally.
    escaped_entry="$(printf '%s' "$entry" | sed 's/\\/\\\\/g; s/[][*?]/\\&/g')"
    if ! unzip -p "$APK" "$escaped_entry" > "$target" 2>/dev/null; then
      fail "cannot read APK entry: $entry"
      EXTRACT_ERROR=1
      break
    fi
  done < "$ENTRY_LIST"

  if [ "$EXTRACT_ERROR" -eq 0 ] && [ "$ENTRY_INDEX" -eq 0 ]; then
    fail "APK archive contains no payload entries"
  fi

  PATTERN_FILE="$WORK_DIR/forbidden-patterns.txt"
  cat > "$PATTERN_FILE" <<'LITERALS'
AIza
ya29.
BEGIN PRIVATE KEY
gemini-4-argon
Preset target=
GeminiSpatialCopilotClient
FakeAiRelayTransport
ACTION_SPATIAL_COMMAND
LITERALS
  PATTERNS_READY=1
  if [ ! -f "$PROMPT_FILE" ]; then
    fail "contract prompt missing: $PROMPT_FILE"
    PATTERNS_READY=0
  else
    PROMPT_LINES_CHECKED=0
    while IFS= read -r prompt_line || [ -n "$prompt_line" ]; do
      trimmed="$(printf '%s' "$prompt_line" | sed 's/^[[:space:]]*//; s/[[:space:]]*$//')"
      if [ "${#trimmed}" -ge 40 ]; then
        PROMPT_LINES_CHECKED=$((PROMPT_LINES_CHECKED + 1))
        printf '%s\n' "$trimmed" >> "$PATTERN_FILE"
      fi
    done < "$PROMPT_FILE"
    if [ "$PROMPT_LINES_CHECKED" -eq 0 ]; then
      fail "no prompt lines found to check in $PROMPT_FILE"
      PATTERNS_READY=0
    fi
  fi

  if [ "$EXTRACT_ERROR" -eq 0 ] && [ "$PATTERNS_READY" -eq 1 ]; then
    if grep -r -a -F -q -f "$PATTERN_FILE" "$EXTRACT_DIR"; then
      while IFS= read -r needle; do
        if grep -r -a -F -q -- "$needle" "$EXTRACT_DIR"; then
          fail "forbidden string or system_v1.txt prompt text found in APK: $needle"
          break
        fi
      done < "$PATTERN_FILE"
    fi
  fi

  UTF16_URL_FILE="$WORK_DIR/utf16-run-app.txt"
  : > "$UTF16_URL_FILE"
  if [ "$EXTRACT_ERROR" -eq 0 ] && [ "$PATTERNS_READY" -eq 1 ]; then
    UTF16_OUTPUT="$(python3 - "$EXTRACT_DIR" "$PATTERN_FILE" <<'PY'
import os
import re
import sys

extract_dir, pattern_file = sys.argv[1], sys.argv[2]
patterns = [
    line.rstrip("\n")
    for line in open(pattern_file, encoding="utf-8")
    if line.strip()
]
encoded_patterns = [(pattern, pattern.encode("utf-16-le")) for pattern in patterns]
address_re = re.compile(
    r"(?<![A-Za-z0-9.-])([A-Za-z0-9](?:[A-Za-z0-9.-]*[A-Za-z0-9])?\.run\.app)(?![A-Za-z0-9.-])"
)
leaks = set()
addresses = set()
for root, _, files in os.walk(extract_dir):
    for name in files:
        path = os.path.join(root, name)
        try:
            data = open(path, "rb").read()
        except OSError:
            continue
        for pattern, encoded in encoded_patterns:
            if encoded in data:
                leaks.add(pattern)
                break
        if len(data) >= 2:
            for offset in (0, 1):
                if len(data) - offset >= 2:
                    text = data[offset:].decode("utf-16-le", errors="ignore")
                    for match in address_re.finditer(text):
                        addresses.add(match.group(1))
for leak in sorted(leaks):
    print("UTF16_LEAK:" + leak)
for address in sorted(addresses):
    print("UTF16_RUN_APP:" + address)
PY
)" || {
      fail "UTF-16LE scan failed"
      UTF16_OUTPUT=""
    }
    while IFS= read -r scan_line; do
      [ -z "$scan_line" ] && continue
      case "$scan_line" in
        UTF16_LEAK:*)
          fail "UTF-16LE forbidden string or system_v1.txt prompt text found in APK: ${scan_line#UTF16_LEAK:}"
          ;;
        UTF16_RUN_APP:*)
          printf '%s\n' "${scan_line#UTF16_RUN_APP:}" >> "$UTF16_URL_FILE"
          ;;
      esac
    done <<EOF
$UTF16_OUTPUT
EOF
  fi

  ASCII_RUN_APP_ADDRS="$(find "$EXTRACT_DIR" -type f -exec strings -a {} + 2>/dev/null \
    | grep -o -E '[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?\.run\.app([^A-Za-z0-9.-]|$)' \
    | sed -E 's/[^A-Za-z0-9.-]$//' \
    | sort -u || true)"
  RUN_APP_ADDRS="$( { if [ -n "$ASCII_RUN_APP_ADDRS" ]; then printf '%s\n' "$ASCII_RUN_APP_ADDRS"; fi; if [ -s "$UTF16_URL_FILE" ]; then cat "$UTF16_URL_FILE"; fi; } \
    | sed '/^$/d' | sort -u || true)"
  RUN_APP_COUNT=0
  if [ -n "$RUN_APP_ADDRS" ]; then
    RUN_APP_COUNT="$(printf '%s\n' "$RUN_APP_ADDRS" | sed '/^$/d' | wc -l | tr -d ' ')"
  fi
  if [ "$OFFLINE" -eq 1 ]; then
    if [ "$RUN_APP_COUNT" -ne 0 ]; then
      fail "offline APK must contain no .run.app address (found: $(printf '%s' "$RUN_APP_ADDRS" | tr '\n' ' '))"
    fi
  else
    if [ "$RUN_APP_COUNT" -ne 1 ]; then
      fail "network APK must contain exactly one .run.app address (found $RUN_APP_COUNT: $(printf '%s' "$RUN_APP_ADDRS" | tr '\n' ' '))"
    fi
  fi
fi

if [ "$FAILURES" -ne 0 ]; then
  echo "FAIL: $APK ($EXPECTED_MODE) — $FAILURES check(s) failed" >&2
  exit 1
fi

echo "PASS: $APK ($EXPECTED_MODE) — permissions, manifest and leak checks OK"
exit 0
