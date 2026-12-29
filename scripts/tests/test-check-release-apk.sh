#!/bin/bash
# Synthetic fixtures for scripts/check-release-apk.sh.
# Each fixture is a minimal aapt2-linked APK with a fake classes.dex payload; no network,
# no emulator and no real signing key are involved.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/../.." && pwd)"
SCRIPT="$ROOT_DIR/scripts/check-release-apk.sh"
PROMPT_FILE="$ROOT_DIR/contracts/change-request-v1/system_v1.txt"

if [ ! -f "$SCRIPT" ]; then
  echo "FAIL: missing $SCRIPT" >&2
  exit 1
fi
if ! command -v python3 >/dev/null 2>&1; then
  echo "FAIL: python3 is required for UTF-16LE fixtures" >&2
  exit 1
fi

PACKAGE="com.yannabadie.spatialspeccopilot"
PERM_SPATIAL="com.picovr.permission.SPATIAL_DATA"
PERM_INTERNET="android.permission.INTERNET"
PERM_DYNAMIC="$PACKAGE.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
AAPT2_BIN="${AAPT2:-}"
if [ -z "$AAPT2_BIN" ] && [ -d "$SDK_ROOT/build-tools" ]; then
  AAPT2_BIN="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name aapt2 2>/dev/null | sort -V | tail -1)"
fi
if [ -z "$AAPT2_BIN" ] || [ ! -x "$AAPT2_BIN" ]; then
  echo "FAIL: aapt2 not found (set ANDROID_HOME or AAPT2)" >&2
  exit 1
fi
ANDROID_JAR=""
for candidate in \
  "$SDK_ROOT/platforms/android-35/android.jar" \
  "$SDK_ROOT/platforms/android-36/android.jar" \
  $(find "$SDK_ROOT/platforms" -maxdepth 2 -name android.jar 2>/dev/null | sort -V -r); do
  if [ -f "$candidate" ]; then
    ANDROID_JAR="$candidate"
    break
  fi
done
if [ -z "$ANDROID_JAR" ]; then
  echo "FAIL: android.jar not found under $SDK_ROOT/platforms" >&2
  exit 1
fi

TMP_ROOT="$(mktemp -d "${TMPDIR:-/tmp}/check-release-apk-test.XXXXXX")"
trap 'rm -rf "$TMP_ROOT"' EXIT

FAILURES=0
PASSES=0

pass() {
  PASSES=$((PASSES + 1))
  echo "PASS: $1"
}

fail() {
  FAILURES=$((FAILURES + 1))
  echo "FAIL: $1" >&2
}

# build_apk <out> <permissions-lines> <application-attrs> <payload-text> [<application-children>]
build_apk() {
  out="$1"
  perms="$2"
  app_attrs="$3"
  payload="$4"
  children="${5:-}"
  work="$(mktemp -d "$TMP_ROOT/fixture.XXXXXX")"
  mkdir -p "$work/payload"
  cat > "$work/AndroidManifest.xml" <<EOF
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="$PACKAGE">
$perms
    <application $app_attrs>
$children
    </application>
</manifest>
EOF
  link_args=(-o "$out" --manifest "$work/AndroidManifest.xml" -I "$ANDROID_JAR"
    --min-sdk-version 35 --target-sdk-version 35)
  case "$app_attrs" in
    *networkSecurityConfig*)
      mkdir -p "$work/res/xml"
      cat > "$work/res/xml/network_security_config.xml" <<'EOF'
<?xml version="1.0" encoding="utf-8"?>
<network-security-config>
    <base-config cleartextTrafficPermitted="false" />
</network-security-config>
EOF
      (cd "$work" && "$AAPT2_BIN" compile --dir res -o compiled.zip)
      link_args+=(-R "$work/compiled.zip")
      ;;
  esac
  "$AAPT2_BIN" link "${link_args[@]}" >/dev/null
  printf '%s' "$payload" > "$work/payload/classes.dex"
  (cd "$work/payload" && zip -q -r "$out" .)
}

add_asset_leak() {
  apk="$1"
  relative_path="$2"
  text="$3"
  work="$(mktemp -d "$TMP_ROOT/leak.XXXXXX")"
  mkdir -p "$work/$(dirname "$relative_path")"
  printf '%s' "$text" > "$work/$relative_path"
  (cd "$work" && zip -q -r "$apk" "$relative_path")
}

add_asset_utf16le() {
  apk="$1"
  relative_path="$2"
  text="$3"
  work="$(mktemp -d "$TMP_ROOT/leak.XXXXXX")"
  mkdir -p "$work/$(dirname "$relative_path")"
  python3 - "$work/$relative_path" "$text" <<'PY'
import sys
path, text = sys.argv[1], sys.argv[2]
with open(path, "wb") as handle:
    handle.write(text.encode("utf-16-le"))
PY
  (cd "$work" && zip -q -r "$apk" "$relative_path")
}

expect_ok() {
  label="$1"
  shift
  if "$SCRIPT" "$@" > "$TMP_ROOT/last.out" 2>&1; then
    pass "$label"
  else
    fail "$label"
    sed 's/^/    /' "$TMP_ROOT/last.out" >&2
  fi
}

expect_fail() {
  label="$1"
  shift
  if "$SCRIPT" "$@" > "$TMP_ROOT/last.out" 2>&1; then
    fail "$label (script unexpectedly succeeded)"
    sed 's/^/    /' "$TMP_ROOT/last.out" >&2
  else
    pass "$label"
  fi
}

# expect_refusal <label> <reason> <script args...>: refused, and for this reason.
expect_refusal() {
  label="$1"
  reason="$2"
  shift 2
  if "$SCRIPT" "$@" > "$TMP_ROOT/last.out" 2>&1; then
    fail "$label (script unexpectedly succeeded)"
    sed 's/^/    /' "$TMP_ROOT/last.out" >&2
  elif grep -q -F -- "$reason" "$TMP_ROOT/last.out"; then
    pass "$label"
  else
    fail "$label (wrong failure reason)"
    sed 's/^/    /' "$TMP_ROOT/last.out" >&2
  fi
}

# 1. Shell syntax in both required shells.
for shell_bin in bash zsh; do
  if command -v "$shell_bin" >/dev/null 2>&1; then
    if "$shell_bin" -n "$SCRIPT"; then
      pass "$shell_bin -n scripts/check-release-apk.sh"
    else
      fail "$shell_bin -n scripts/check-release-apk.sh"
    fi
  fi
done

NORMAL_PERMS="
    <uses-permission android:name=\"$PERM_SPATIAL\" />
    <uses-permission android:name=\"$PERM_INTERNET\" />
    <uses-permission android:name=\"$PERM_DYNAMIC\" />"
OFFLINE_PERMS="
    <uses-permission android:name=\"$PERM_SPATIAL\" />
    <uses-permission android:name=\"$PERM_DYNAMIC\" />"

URL="https://spatialspec-relay-check.run.app"
BASE_PAYLOAD="SpatialSpecCopilot/1.2
$URL
request timeout 40000"

NORMAL_APK="$TMP_ROOT/normal-valid.apk"
build_apk "$NORMAL_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
expect_ok "valid normal APK accepted" "$NORMAL_APK"

OFFLINE_PAYLOAD="SpatialSpecCopilot/1.2
request timeout 40000"
OFFLINE_APK="$TMP_ROOT/offline-valid.apk"
build_apk "$OFFLINE_APK" "$OFFLINE_PERMS" 'android:usesCleartextTraffic="false"' "$OFFLINE_PAYLOAD"
expect_ok "valid offline APK accepted with --offline" --offline "$OFFLINE_APK"
expect_fail "offline APK rejected without --offline" "$OFFLINE_APK"

# Permissions.
EXTRA_PERM_APK="$TMP_ROOT/extra-permission.apk"
build_apk "$EXTRA_PERM_APK" "$NORMAL_PERMS
    <uses-permission android:name=\"android.permission.ACCESS_NETWORK_STATE\" />" \
  'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
expect_fail "extra permission refused" "$EXTRA_PERM_APK"

MISSING_INTERNET_APK="$TMP_ROOT/missing-internet.apk"
build_apk "$MISSING_INTERNET_APK" "$OFFLINE_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
expect_fail "normal APK without INTERNET refused" "$MISSING_INTERNET_APK"

OFFLINE_WITH_INTERNET_APK="$TMP_ROOT/offline-with-internet.apk"
build_apk "$OFFLINE_WITH_INTERNET_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$OFFLINE_PAYLOAD"
expect_fail "offline APK with INTERNET refused" --offline "$OFFLINE_WITH_INTERNET_APK"

# Manifest attributes.
CLEARTEXT_TRUE_APK="$TMP_ROOT/cleartext-true.apk"
build_apk "$CLEARTEXT_TRUE_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="true"' "$BASE_PAYLOAD"
expect_fail "usesCleartextTraffic=true refused" "$CLEARTEXT_TRUE_APK"

CLEARTEXT_MISSING_APK="$TMP_ROOT/cleartext-missing.apk"
build_apk "$CLEARTEXT_MISSING_APK" "$NORMAL_PERMS" 'android:allowBackup="false"' "$BASE_PAYLOAD"
expect_fail "missing usesCleartextTraffic refused" "$CLEARTEXT_MISSING_APK"

NSC_APK="$TMP_ROOT/network-security-config.apk"
build_apk "$NSC_APK" "$NORMAL_PERMS" \
  'android:usesCleartextTraffic="false" android:networkSecurityConfig="@xml/network_security_config"' "$BASE_PAYLOAD"
expect_fail "networkSecurityConfig refused" "$NSC_APK"

DEBUGGABLE_APK="$TMP_ROOT/debuggable.apk"
build_apk "$DEBUGGABLE_APK" "$NORMAL_PERMS" \
  'android:usesCleartextTraffic="false" android:debuggable="true"' "$BASE_PAYLOAD"
expect_fail "debuggable refused" "$DEBUGGABLE_APK"

# Forbidden content in DEX/resources.
for leak in \
  "AIzaSyFakeKeyForTest" \
  "ya29.fake-access-token" \
  "BEGIN PRIVATE KEY" \
  "gemini-4-argon" \
  "Preset target=AVIONICS_BAY" \
  "GeminiSpatialCopilotClient" \
  "FakeAiRelayTransport"; do
  leak_apk="$TMP_ROOT/leak-$(printf '%s' "$leak" | tr -c 'A-Za-z0-9' '-').apk"
  build_apk "$leak_apk" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD
$leak"
  expect_fail "leak refused: $leak" "$leak_apk"
done

PROMPT_LINE="$(awk 'length($0) >= 40 { print; exit }' "$PROMPT_FILE")"
if [ -z "$PROMPT_LINE" ]; then
  fail "could not read a prompt line from $PROMPT_FILE"
else
  PROMPT_APK="$TMP_ROOT/leak-prompt.apk"
  build_apk "$PROMPT_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
  add_asset_leak "$PROMPT_APK" "res/raw/system_v1.txt" "$PROMPT_LINE"
  expect_fail "system_v1.txt prompt leak in resources refused" "$PROMPT_APK"

  PROMPT_DEX_APK="$TMP_ROOT/leak-prompt-dex.apk"
  build_apk "$PROMPT_DEX_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD
$PROMPT_LINE"
  expect_fail "system_v1.txt prompt leak in classes.dex refused" "$PROMPT_DEX_APK"
fi

# .run.app address counts.
NO_URL_APK="$TMP_ROOT/no-run-app.apk"
build_apk "$NO_URL_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$OFFLINE_PAYLOAD"
expect_fail "normal APK with zero .run.app refused" "$NO_URL_APK"

TWO_URLS_APK="$TMP_ROOT/two-run-app.apk"
build_apk "$TWO_URLS_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD
https://other-relay.run.app"
expect_fail "normal APK with two .run.app addresses refused" "$TWO_URLS_APK"

OFFLINE_URL_APK="$TMP_ROOT/offline-with-url.apk"
build_apk "$OFFLINE_URL_APK" "$OFFLINE_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
expect_fail "offline APK with .run.app refused" --offline "$OFFLINE_URL_APK"

# Regression 1: only real signature files may be skipped in META-INF/.
METAINF_LEAK_APK="$TMP_ROOT/metainf-leak.apk"
build_apk "$METAINF_LEAK_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
add_asset_leak "$METAINF_LEAK_APK" "META-INF/not-a-signature.txt" "AIzaSyLeakInMetaInf"
expect_fail "leak in META-INF non-signature file refused" "$METAINF_LEAK_APK"

SIGNATURE_APK="$TMP_ROOT/metainf-signatures.apk"
build_apk "$SIGNATURE_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
add_asset_leak "$SIGNATURE_APK" "META-INF/MANIFEST.MF" "Manifest-Version: 1.0"
add_asset_leak "$SIGNATURE_APK" "META-INF/CERT.SF" "AIzaSyIgnoredSignatureFile"
add_asset_leak "$SIGNATURE_APK" "META-INF/CERT.RSA" "BEGIN PRIVATE KEY"
expect_ok "signature files in META-INF remain skipped" "$SIGNATURE_APK"

# Regression 2: entry names with glob metacharacters must be read literally.
GLOB_APK="$TMP_ROOT/glob-entry-leak.apk"
build_apk "$GLOB_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
add_asset_leak "$GLOB_APK" "res/a1x.txt" "benign decoy matched by unescaped glob"
add_asset_leak "$GLOB_APK" "res/a[1]?.txt" "AIzaSyLeakInGlobNamedEntry"
expect_fail "leak in glob-named entry refused" "$GLOB_APK"

# Regression 3: UTF-16LE secrets and .run.app addresses must be scanned with python3.
UTF16_SECRET_APK="$TMP_ROOT/utf16-secret.apk"
build_apk "$UTF16_SECRET_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
add_asset_utf16le "$UTF16_SECRET_APK" "res/raw/utf16_secret.bin" "AIzaSyUtf16Leak"
expect_fail "UTF-16LE secret leak refused" "$UTF16_SECRET_APK"

UTF16_URL_APK="$TMP_ROOT/utf16-second-url.apk"
build_apk "$UTF16_URL_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
add_asset_utf16le "$UTF16_URL_APK" "res/raw/utf16_url.bin" "https://second-relay.run.app"
expect_fail "UTF-16LE second .run.app address refused" "$UTF16_URL_APK"

# Regression 4: odd-aligned UTF-16LE .run.app address must also be detected.
UTF16_ODD_URL_APK="$TMP_ROOT/utf16-odd-url.apk"
build_apk "$UTF16_ODD_URL_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
python3 - "$UTF16_ODD_URL_APK" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a") as zf:
    zf.writestr("res/raw/utf16_odd_url.bin", b"\x00" + "https://odd-relay.run.app".encode("utf-16-le"))
PY
expect_fail "UTF-16LE odd-aligned second .run.app address refused" "$UTF16_ODD_URL_APK"

# Regression 5: entry names containing literal backslashes must be escaped for unzip -p.
BACKSLASH_OK_APK="$TMP_ROOT/backslash-entry-ok.apk"
build_apk "$BACKSLASH_OK_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
python3 - "$BACKSLASH_OK_APK" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a") as zf:
    zf.writestr("res/raw/a\\ok.txt", "benign payload")
PY
expect_ok "benign backslash-named entry accepted" "$BACKSLASH_OK_APK"

BACKSLASH_APK="$TMP_ROOT/backslash-entry-leak.apk"
build_apk "$BACKSLASH_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD"
python3 - "$BACKSLASH_APK" <<'PY'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "a") as zf:
    zf.writestr("res/raw/a\\b.txt", "AIzaSyLeakInBackslashEntry")
PY
if "$SCRIPT" "$BACKSLASH_APK" > "$TMP_ROOT/last.out" 2>&1; then
  fail "leak in backslash-named entry refused (script unexpectedly succeeded)"
  sed 's/^/    /' "$TMP_ROOT/last.out" >&2
elif grep -q "forbidden string" "$TMP_ROOT/last.out"; then
  pass "leak in backslash-named entry refused"
else
  fail "leak in backslash-named entry refused (wrong failure reason)"
  sed 's/^/    /' "$TMP_ROOT/last.out" >&2
fi

# The test commands of the debug build stay out of a release: no receiver that another application
# can call, no AndroidX profile receiver, and not the name of the command in the code.
LAUNCHER="
        <activity android:name=\"$PACKAGE.platform.LaunchActivity\" android:exported=\"true\" />"
OWN_RECEIVER_APK="$TMP_ROOT/own-exported-receiver.apk"
build_apk "$OWN_RECEIVER_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD" "$LAUNCHER
        <receiver android:name=\"$PACKAGE.copilot.CommandReceiver\" android:exported=\"true\" />"
expect_refusal "exported receiver refused" "exported receiver: $PACKAGE.copilot.CommandReceiver" "$OWN_RECEIVER_APK"

CLOSED_RECEIVER_APK="$TMP_ROOT/closed-receiver.apk"
build_apk "$CLOSED_RECEIVER_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD" "
        <receiver android:name=\"$PACKAGE.InnerReceiver\" android:exported=\"false\" />$LAUNCHER"
expect_ok "receiver closed to other applications accepted, before an exported activity" "$CLOSED_RECEIVER_APK"

PROFILE_RECEIVER_APK="$TMP_ROOT/profile-receiver.apk"
build_apk "$PROFILE_RECEIVER_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD" "
        <receiver android:name=\"androidx.profileinstaller.ProfileInstallReceiver\" android:exported=\"false\" />"
expect_refusal "ProfileInstallReceiver refused" "ProfileInstallReceiver" "$PROFILE_RECEIVER_APK"

DEBUG_COMMAND_APK="$TMP_ROOT/debug-command.apk"
build_apk "$DEBUG_COMMAND_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD
$PACKAGE.ACTION_SPATIAL_COMMAND"
expect_refusal "debug command in the code refused" "found in APK: ACTION_SPATIAL_COMMAND" "$DEBUG_COMMAND_APK"

# Regression 6: the answers do not depend on the length of the manifest. Its text went to `grep -q`
# through a pipe; grep closed the pipe at its first match, and the text found counted as missing.
LONG_MANIFEST="$(python3 -c '
for i in range(1500):
    print("        <meta-data android:name=\"filler.%04d\" android:value=\"%s\" />" % (i, "x" * 60))')"
LONG_APK="$TMP_ROOT/long-manifest.apk"
build_apk "$LONG_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="false"' "$BASE_PAYLOAD" "$LONG_MANIFEST"
expect_ok "valid APK with a long manifest accepted" "$LONG_APK"

LONG_NSC_APK="$TMP_ROOT/long-network-security-config.apk"
build_apk "$LONG_NSC_APK" "$NORMAL_PERMS" \
  'android:usesCleartextTraffic="false" android:networkSecurityConfig="@xml/network_security_config"' \
  "$BASE_PAYLOAD" "$LONG_MANIFEST"
expect_refusal "networkSecurityConfig refused in a long manifest" "must not declare android:networkSecurityConfig" "$LONG_NSC_APK"

LONG_DEBUGGABLE_APK="$TMP_ROOT/long-debuggable.apk"
build_apk "$LONG_DEBUGGABLE_APK" "$NORMAL_PERMS" \
  'android:usesCleartextTraffic="false" android:debuggable="true"' "$BASE_PAYLOAD" "$LONG_MANIFEST"
expect_refusal "debuggable refused in a long manifest" "must not declare android:debuggable" "$LONG_DEBUGGABLE_APK"

LONG_CLEARTEXT_APK="$TMP_ROOT/long-cleartext-true.apk"
build_apk "$LONG_CLEARTEXT_APK" "$NORMAL_PERMS" 'android:usesCleartextTraffic="true"' "$BASE_PAYLOAD" "$LONG_MANIFEST"
expect_refusal "usesCleartextTraffic=true refused in a long manifest" 'must not set android:usesCleartextTraffic="true"' "$LONG_CLEARTEXT_APK"

echo
echo "check-release-apk test summary: $PASSES passed, $FAILURES failed"
if [ "$FAILURES" -ne 0 ]; then
  exit 1
fi
