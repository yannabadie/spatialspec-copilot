#!/usr/bin/env bash
if [ -z "${BASH_VERSION:-}" ]; then echo "ERROR: run with bash" >&2; exit 2; fi
# Scripted judge walkthrough for SpatialSpec Copilot on the PICO Emulator.
#
# Installs the APK, drives the v1.2 on-screen judge route through PICO CLI
# semantic actions (falling back to normalized emulator taps), visits the three
# rooms when the camera path is available, and writes a clean journal plus
# full-view captures to docs/evidence/judge-walkthrough/.
#
# v1.2 interface: the app opens on the module, one sign and one card. The
# panels of this route wait behind the "Engineer’s tools" switch of the card,
# pressed once in each room; diagnosis cases and +5 mm TEST live in the
# collapsed "Advanced" drawer. After Allow the camera looks down to frame the seated
# stage; the bedroom uses the visible round-table pose and shows the avionics bay + core manifold pair at 0.65x after Apply plan.
#
# No debug broadcast receiver is used: every action is a UI action or a
# documented emulator/camera input.
#
# Requires pico-cli 1.0.0+ (interact, emulator config, camera move, capture).
# The 0.7.0 package lacks emulator config/input commands and is rejected below.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
# shellcheck source=lib/emulator-guards.sh
source "${ROOT}/scripts/lib/emulator-guards.sh"

PACKAGE="com.yannabadie.spatialspeccopilot"
OUT_DIR="${OUT_DIR:-docs/evidence/judge-walkthrough}"
APK_PATH="${APK_PATH:-}"
ADB_SERIAL="${ADB_SERIAL:-}"
ROOMS_SPEC="${ROOMS_SPEC:-livingroom,museum,bedroom}"
UI_METHOD="${UI_METHOD:-auto}"

usage() {
    cat <<'EOF'
Usage: scripts/judge-walkthrough.sh [options]

Requires pico-cli 1.0.0+ (set PICO_CLI_BIN to a local 1.0.0 install if the
global pico-cli is older).

Options:
  --apk <path>        Compiled v1.2 APK to install (default:
                      app/build/outputs/apk/debug/app-debug.apk; must declare
                      versionName 1.2 and versionCode 3)
  --out-dir <path>    Output directory relative to the repository
                      (default: docs/evidence/judge-walkthrough)
  --serial <id>       ADB emulator serial (default: the single online device)
  --rooms <list>      Supported routes: livingroom (10 captures) or
                      livingroom,museum,bedroom (all 19 captures; default).
                      Other room lists are refused.
  --ui <method>       auto | interact (default: auto). tap is refused: the
                      v1.2 Advanced drawer, +5 mm TEST and Close need the
                      published UI nodes.
  -h, --help          Show this help message

Environment:
  PICO_CLI_BIN        Explicit pico-cli binary (default: PATH or local install)
  ADB_BIN             Explicit adb binary (default: PATH or Android SDK)
  ADB_SERIAL          Optional ADB serial
  OUT_DIR             Optional output directory
  APK_PATH            Optional v1.2 APK path
  AAPT2_BIN           Optional aapt2 binary for APK version validation
  UI_METHOD           auto | interact (tap refused)
  ROOMS_SPEC          livingroom or livingroom,museum,bedroom

Evidence written:
  <out-dir>/judge-walkthrough.log   sanitized journal (no local paths, hostname,
                                    email, raw UUID/surface id; stable aliases
                                    ANCHOR-01 and SURFACE-01)
  <out-dir>/SHA256SUMS              capture hashes
  <out-dir>/*.jpg or *.png          full-view screenshots (managed files only)
  <out-dir>/runs/<run-id>/          immutable archive of this execution

Cold install removes the app first: existing app data (preferences, exported
sign-off JSON) on the target emulator is lost. The script stages a run in a
temporary directory and only replaces its managed files after success; other
files in <out-dir> are preserved.

Two routes are documented: (1) full cold route (uninstall, no permission yet
-> Place it on my table -> Allow); (2) already-granted route after the living
room pass (museum/bedroom app relaunch with permission retained -> auto-seat,
no Allow dialog). The camera is reset to origin before every camera move.
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --apk)
            [[ $# -ge 2 ]] || { echo "ERROR: --apk requires a path" >&2; exit 2; }
            APK_PATH="$2"
            shift 2
            ;;
        --out-dir)
            [[ $# -ge 2 ]] || { echo "ERROR: --out-dir requires a path" >&2; exit 2; }
            OUT_DIR="$2"
            shift 2
            ;;
        --serial)
            [[ $# -ge 2 ]] || { echo "ERROR: --serial requires a device serial" >&2; exit 2; }
            ADB_SERIAL="$2"
            shift 2
            ;;
        --rooms)
            [[ $# -ge 2 ]] || { echo "ERROR: --rooms requires a list" >&2; exit 2; }
            ROOMS_SPEC="$2"
            shift 2
            ;;
        --ui)
            [[ $# -ge 2 ]] || { echo "ERROR: --ui requires auto|interact|tap" >&2; exit 2; }
            UI_METHOD="$2"
            shift 2
            ;;
        -h|--help)
            usage
            exit 0
            ;;
        *)
            echo "ERROR: Unknown option: $1" >&2
            usage >&2
            exit 2
            ;;
    esac
done

resolve_pico_cli() {
    resolve_pico_cli_shared
}

resolve_adb() {
    resolve_adb_shared
}

PICO_CLI="$(resolve_pico_cli)"
validate_pico_cli_version_shared "${PICO_CLI}" || exit 1
ADB_BIN="$(resolve_adb)"

online_devices() {
    "${ADB_BIN}" devices 2>/dev/null | awk '$2 == "device" { print $1 }'
}

validate_emulator_target() {
    local serial="$1"
    local out=""
    if ! out="$(validate_pico_emulator_target_shared "${ADB_BIN}" "${serial}")"; then
        echo "${out}" >&2
        return 1
    fi
    return 0
}

device_list="$(online_devices)"
device_count="$(printf '%s\n' "${device_list}" | sed '/^$/d' | wc -l | tr -d ' ')"
if [[ -n "${ADB_SERIAL}" ]]; then
    if ! printf '%s\n' "${device_list}" | grep -Fxq "${ADB_SERIAL}"; then
        echo "ERROR: requested ADB target '${ADB_SERIAL}' is not online." >&2
        exit 1
    fi
    if [[ "${device_count}" -ne 1 ]]; then
        echo "ERROR: ${device_count} online ADB devices (${device_list}); pico-cli emulator scene/tap operations are not serial-addressable, so a single online target is required even with --serial. Disconnect the others or fail before any mutation." >&2
        exit 1
    fi
else
    if [[ "${device_count}" -eq 0 ]]; then
        echo "ERROR: no online ADB device found. Start the PICO Emulator first." >&2
        exit 1
    fi
    if [[ "${device_count}" -ne 1 ]]; then
        echo "ERROR: multiple online ADB devices found (${device_list}); pass --serial <emulator-serial> for one PICO emulator target." >&2
        exit 1
    fi
    ADB_SERIAL="${device_list}"
fi
validate_emulator_target "${ADB_SERIAL}" || exit 1

if [[ -z "${APK_PATH}" ]]; then
    APK_PATH="app/build/outputs/apk/debug/app-debug.apk"
fi
if [[ -z "${APK_PATH}" || ! -f "${APK_PATH}" ]]; then
    echo "ERROR: v1.2 debug APK not found at '${APK_PATH}'. Build it with './gradlew assembleDebug --no-daemon' or pass --apk <path>." >&2
    exit 1
fi

resolve_aapt2() {
    resolve_aapt2_shared
}

AAPT2="$(resolve_aapt2 || true)"
if ! apk_badging="$(validate_apk_badging_shared "${AAPT2}" "${APK_PATH}" "${PACKAGE}")"; then
    printf '%s\n' "${apk_badging}" >&2
    exit 1
fi
apk_version_code="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package:.*versionCode='\([^']*\)'.*/\1/p" | head -n 1)"
apk_version_name="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package:.*versionName='\([^']*\)'.*/\1/p" | head -n 1)"
apk_package="$(printf '%s\n' "${apk_badging}" | sed -n "s/^package: name='\([^']*\)'.*/\1/p" | head -n 1)"
if [[ "${apk_package}" != "${PACKAGE}" || "${apk_version_code}" != "3" || "${apk_version_name}" != "1.2" ]]; then
    echo "ERROR: refusing APK '${APK_PATH}' (package='${apk_package:-?}', versionCode='${apk_version_code:-?}', versionName='${apk_version_name:-?}'); this route requires package ${PACKAGE}, versionCode 3, versionName 1.2." >&2
    exit 1
fi
if ! printf '%s\n' "${apk_badging}" | grep -q '^application-debuggable'; then
    echo "ERROR: refusing APK '${APK_PATH}': evidence walkthrough requires the debuggable debug variant (app-debug.apk), not a release/unsigned build." >&2
    exit 1
fi

case "${UI_METHOD}" in
    auto|interact) ;;
    tap)
        echo "ERROR: --ui tap is not supported for the v1.2 route (Advanced, +5 mm TEST and Close require the published UI nodes); use auto or interact." >&2
        exit 2
        ;;
    *) echo "ERROR: --ui must be auto or interact" >&2; exit 2 ;;
esac

case "${ROOMS_SPEC}" in
    livingroom|livingroom,museum,bedroom) ;;
    *)
        echo "ERROR: unsupported --rooms '${ROOMS_SPEC}'. Supported routes are 'livingroom' and 'livingroom,museum,bedroom'." >&2
        exit 2
        ;;
esac

APK_REL="${APK_PATH}"
case "${APK_REL}" in
    "${ROOT}/"*) APK_REL="${APK_REL#"${ROOT}/"}" ;;
esac

TMP_DIR="$(mktemp -d)"
trap 'rm -rf "${TMP_DIR}"' EXIT
mkdir -p "${OUT_DIR}"
STAGE_DIR="${TMP_DIR}/run"
mkdir -p "${STAGE_DIR}"
RUN_ID="$(date -u +%Y%m%dT%H%M%SZ)"
LOG_FILE="${STAGE_DIR}/judge-walkthrough.log"
: > "${LOG_FILE}"
KNOWN_CAPTURE_BASES=(
  01-livingroom-onboarding 02-permission-dialog 03-livingroom-after-allow
  04-livingroom-seated 05-livingroom-alpha-proposal 06-livingroom-alpha-applied
  07-livingroom-beta-proposal 08-livingroom-beta-applied 09-livingroom-infeasible
  10-livingroom-export 11-museum-far 12-museum-seated 13-museum-scaled-165
  14-museum-alpha 15-bedroom-far 16-bedroom-visible-table-clean 17-bedroom-seated
  18-bedroom-alpha-proposal 19-bedroom-alpha-isolated
)

SANITIZE_ALIAS_FILE="${TMP_DIR}/journal-alias-map.json"
cat > "${TMP_DIR}/sanitize.py" <<'PY'
import json
import os
import re
import socket
import sys

root = os.environ.get("SANITIZE_ROOT", "")
home = os.environ.get("SANITIZE_HOME", "")
alias_file = os.environ.get("SANITIZE_ALIAS_FILE", "")
mapping = {}
if alias_file and os.path.exists(alias_file):
    try:
        with open(alias_file, encoding="utf-8") as fh:
            mapping = json.load(fh)
    except Exception:
        mapping = {}

def alias(kind, value):
    key = f"{kind}:{value}"
    if key not in mapping:
        used = sum(1 for k in mapping if k.startswith(kind + ":"))
        mapping[key] = f"{kind}-{used + 1:02d}"
    return mapping[key]

text = sys.stdin.read()
if root:
    text = text.replace(root + "/", "").replace(root, "")
if home:
    text = text.replace(home, "<home>")
def basename_path(raw):
    cleaned = raw.strip().strip("\"'")
    name = os.path.basename(cleaned.rstrip("/"))
    return name or "<path>"
text = re.sub(r"(?<![\w])/(?:Volumes|Users|home|private|tmp|var/folders)/[^\n\r\"']*?(?=\s+[A-Za-z_][A-Za-z0-9_]*=|\s*$|\"|')", lambda m: basename_path(m.group(0)), text)
text = re.sub(r"(?<![\w:/.-])(?:[A-Za-z0-9_.-]+/)+[A-Za-z0-9_.-]+\.(?:apk|json|log|jpg|jpeg|png|txt|kt|sh)\b", lambda m: basename_path(m.group(0)), text)
text = re.sub(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b", "<email>", text)
hosts = {socket.gethostname(), socket.gethostname().split(".")[0]}
for host in sorted((h for h in hosts if len(h) >= 3), key=len, reverse=True):
    text = re.sub(r"(?<![A-Za-z0-9])" + re.escape(host) + r"(?![A-Za-z0-9])", "<host>", text, flags=re.I)
text = re.sub(r"\b[A-Za-z0-9-]+\.local\b", "<host>", text)
text = re.sub(
    r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b",
    lambda m: alias("ANCHOR", m.group(0)),
    text
)
text = re.sub(r"\b(?:\d{1,3}\.){3}\d{1,3}(?::\d+)?\b", "<endpoint>", text)
text = re.sub(r"\b(?:[A-Za-z0-9-]+\.)+(?:example\.org|org|com|net|io|dev|local)\b", "<host>", text)
text = re.sub(
    r"\bPICO-PLANE-[A-Za-z0-9-]+\b",
    lambda m: alias("SURFACE", m.group(0)),
    text
)
text = re.sub(
    r"\bPICO-MESH-[A-Za-z0-9]+\b",
    lambda m: alias("SURFACE", m.group(0)),
    text
)
text = re.sub(r"\b(?:ctx|task|msg|run)_[0-9a-fA-F]{6,}\b", "<id>", text)
if alias_file:
    with open(alias_file, "w", encoding="utf-8") as fh:
        json.dump(mapping, fh, sort_keys=True)
sys.stdout.write(text)
PY
export SANITIZE_ROOT="${ROOT}"
export SANITIZE_HOME="${HOME}"
export SANITIZE_ALIAS_FILE

sanitize_stream() {
    python3 "${TMP_DIR}/sanitize.py"
}

log() {
    local sanitized
    sanitized="$(printf '%s\n' "$*" | sanitize_stream)"
    printf '%s\n' "${sanitized}" | tee -a "${LOG_FILE}"
}

log_block() {
    local sanitized
    sanitized="$(printf '%s\n' "$1" | sanitize_stream)"
    printf '%s\n' "${sanitized}" >> "${LOG_FILE}"
}

adb_cmd() {
    "${ADB_BIN}" -s "${ADB_SERIAL}" "$@"
}

show_json_summary() {
    python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    data = json.loads(raw)
except Exception:
    print(raw.strip()[:400])
    raise SystemExit
status = data.get("tool_status")
summary = data.get("summary")
if status or summary:
    print("tool_status=%s summary=%s" % (status or "?", summary or ""))
else:
    print(json.dumps(data)[:400])
'
}

LOG_MARKER_FILE="${TMP_DIR}/log-marker.raw"
cat > "${TMP_DIR}/log-after-marker.py" <<'PYM'
import datetime
import os
import re
import sys

marker_path = sys.argv[1]
current = sys.stdin.read().splitlines()
marker = open(marker_path, encoding="utf-8", errors="replace").read().splitlines() if os.path.exists(marker_path) else []

def parse_ts(line):
    m = re.match(r"^(\d\d)-(\d\d)\s+(\d\d):(\d\d):(\d\d)\.(\d{3})", line)
    if not m:
        return None
    mo, d, h, mi, s, ms = map(int, m.groups())
    now = datetime.datetime.now().timestamp()
    best = None
    for year in (datetime.datetime.now().year - 1, datetime.datetime.now().year, datetime.datetime.now().year + 1):
        try:
            t = datetime.datetime(year, mo, d, h, mi, s, ms * 1000).timestamp()
        except ValueError:
            continue
        if best is None or abs(t - now) < abs(best - now):
            best = t
    return best

marker_ts = max((parse_ts(l) for l in marker if parse_ts(l) is not None), default=None)
marker_set = set(marker)
for line in current:
    ts = parse_ts(line)
    if marker_ts is None or ts is None:
        if line not in marker_set:
            print(line)
        continue
    if ts > marker_ts or (ts == marker_ts and line not in marker_set):
        print(line)
PYM

log_marker() {
    local tmp="${LOG_MARKER_FILE}.tmp"
    if ! adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I > "${tmp}" 2>/dev/null; then
        log "ERROR: logcat boundary marker read failed"
        rm -f "${tmp}"
        return 1
    fi
    mv "${tmp}" "${LOG_MARKER_FILE}" || return 1
    return 0
}

current_app_pid() {
    adb_cmd shell pidof "${PACKAGE}" 2>/dev/null | tr -d '\r' | awk '{print $1}'
}

wait_log() {
    local pattern="$1"
    local description="$2"
    local timeout_seconds="${3:-45}"
    local deadline=$(( $(date +%s) + timeout_seconds ))
    local pid=""
    local filtered=""
    while [[ "$(date +%s)" -le "${deadline}" ]]; do
        if [[ ! -f "${LOG_MARKER_FILE}" ]]; then
            log "ERROR: logcat wait without boundary marker for ${description}"
            return 1
        fi
        pid="$(current_app_pid)"
        if [[ -n "${pid}" ]]; then
            filtered="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null \
                | python3 "${TMP_DIR}/log-after-marker.py" "${LOG_MARKER_FILE}" \
                | awk -v pid="${pid}" '$3 == pid { print }' || true)"
            if grep -Eq "${pattern}" <<< "${filtered}"; then
                return 0
            fi
        fi
        sleep 0.5
    done
    log "TIMEOUT waiting for ${description}"
    return 1
}

append_log_lines() {
    local pattern="$1"
    local raw="${TMP_DIR}/matches.raw"
    local clean="${TMP_DIR}/matches.clean"
    adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null \
        | grep -E "${pattern}" > "${raw}" || true
    if [[ -s "${raw}" ]]; then
        sanitize_stream < "${raw}" > "${clean}"
        if [[ -f "${TMP_DIR}/seen.log" ]]; then
            grep -Fvxf "${TMP_DIR}/seen.log" "${clean}" >> "${LOG_FILE}" || true
        else
            cat "${clean}" >> "${LOG_FILE}"
        fi
        cat "${clean}" >> "${TMP_DIR}/seen.log"
    fi
}

clear_logcat() {
    if ! adb_cmd logcat -c >/dev/null 2>&1; then
        log "ERROR: adb logcat -c failed; cannot delimit wait window"
        return 1
    fi
    return 0
}

capture_screen() {
    local name="$1"
    local description="$2"
    local base="${name%.png}"
    base="${base%.jpg}"
    local tmp_png="${TMP_DIR}/capture.png"
    local rel="${STAGE_DIR}/${base}.jpg"
    rm -f "${tmp_png}" "${STAGE_DIR}/${base}.png" "${rel}"
    if ! PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" capture screenshot -d "${ADB_SERIAL}" --out "${tmp_png}" --format plain >/dev/null 2>&1; then
        rm -f "${tmp_png}"
    fi
    if [[ ! -s "${tmp_png}" ]]; then
        adb_cmd exec-out screencap -p > "${tmp_png}"
    fi
    if [[ ! -s "${tmp_png}" ]]; then
        log "ERROR: capture failed for ${name} (${description})"
        return 1
    fi
    if command -v sips >/dev/null 2>&1; then
        sips -s format jpeg -s formatOptions 82 --resampleHeightWidthMax 1440 \
            "${tmp_png}" --out "${rel}" >/dev/null 2>&1 || true
    fi
    if [[ ! -s "${rel}" ]]; then
        rel="${STAGE_DIR}/${base}.png"
        cp "${tmp_png}" "${rel}"
    fi
    local hash bytes
    hash="$(shasum -a 256 "${rel}" | awk '{print $1}')"
    bytes="$(wc -c < "${rel}" | tr -d ' ')"
    local shown_rel="${rel#"${STAGE_DIR}/"}"
    log "capture ${shown_rel} bytes=${bytes} sha256=${hash} — ${description}"
}

tap_norm() {
    local x="$1"
    local y="$2"
    local label="$3"
    log "ui: normalized tap ${x},${y} for \"${label}\""
    local out
    out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" emulator input tap \
        --source controller --hand right --x "${x}" --y "${y}" --format json 2>&1 || true)"
    log_block "$(printf '%s' "${out}" | show_json_summary)"
}

fallback_tap() {
    local text="$1"
    case "${text}" in
        "Place it on my table") tap_norm 0.344 0.387 "${text}" ;;
        "Allow") tap_norm 0.592 0.582 "${text}" ;;
        "ALPHA") tap_norm 0.716 0.820 "${text}" ;;
        "BETA") tap_norm 0.769 0.820 "${text}" ;;
        "Apply plan") tap_norm 0.741 0.817 "${text}" ;;
        "Export Sign-Off") tap_norm 0.796 0.766 "${text}" ;;
        "Scale +") tap_norm 0.465 0.878 "${text}" ;;
        *)
            log "ERROR: no normalized-tap fallback recorded for \"${text}\""
            return 1
            ;;
    esac
}

resolve_control_selection() {
    # Resolve one fresh published node by exact name and role for a package. Without a role: the first one that can be clicked.
    local target_package="$1"
    local text="$2"
    local role="$3"
    local query_out=""
    query_out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" interact query \
        --package "${target_package}" -d "${ADB_SERIAL}" \
        --format json --compact 2>&1 || true)"
    printf '%s' "${query_out}" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    data = json.loads(raw)
except Exception:
    raise SystemExit
want_name = sys.argv[1] if len(sys.argv) > 1 else ""
want_role = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] else None

def walk(node):
    if isinstance(node, dict):
        yield node
        for value in node.values():
            yield from walk(value)
    elif isinstance(node, list):
        for item in node:
            yield from walk(item)

for node in walk(data):
    name = node.get("name") or node.get("label") or node.get("text")
    role = node.get("role")
    actions = node.get("actions")
    clicks = isinstance(actions, list) and any(isinstance(a, dict) and a.get("key") in ("click", "tap") for a in actions)
    if name == want_name and (clicks if want_role is None else role == want_role):
        node_id = node.get("id") or node.get("node") or node.get("publicId") or node.get("nodeId")
        action_id = node.get("actionId")
        if action_id is None and isinstance(actions, list):
            for action in actions:
                if isinstance(action, dict) and action.get("key") in ("click", "tap"):
                    action_id = action.get("id")
                    break
            if action_id is None:
                for action in actions:
                    if isinstance(action, dict) and action.get("id") is not None:
                        action_id = action.get("id")
                        break
        if node_id:
            print("%s\t%s" % (node_id, action_id if action_id is not None else ""))
            break
' "${text}" "${role}" 2>/dev/null || true
}

resolve_scroll_action() {
    # Return "<node>\t<action_id>" for the Copilot panel ScrollView in the requested direction.
    local target_package="$1"
    local direction="$2"
    local query_out=""
    query_out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" interact query \
        --package "${target_package}" -d "${ADB_SERIAL}" \
        --format json --compact 2>&1 || true)"
    printf '%s' "${query_out}" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    data = json.loads(raw)
except Exception:
    raise SystemExit
direction = sys.argv[1]
controls = ((data.get("data") or {}).get("controls") or [])
candidates = []
for c in controls:
    if c.get("role") != "ScrollView":
        continue
    name = c.get("name") or ""
    for action in c.get("actions") or []:
        if action.get("key") == direction:
            priority = 0 if ("SPATIALSPEC COPILOT" in name or "COMPUTED DIAGNOSIS" in name or "COPIOT" in name) else 1
            candidates.append((priority, c.get("node"), action.get("id")))
if candidates:
    candidates.sort(key=lambda item: item[0])
    _, node, action_id = candidates[0]
    if node and action_id is not None:
        print("%s\t%s" % (node, action_id))
' "${direction}" 2>/dev/null || true
}

perform_node_action() {
    local target_package="$1"
    local node_id="$2"
    local action_id="$3"
    local action_key="$4"
    local out rc=0
    out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" interact act \
        --package "${target_package}" -d "${ADB_SERIAL}" \
        --node "${node_id}" --action-id "${action_id}" \
        --action "${action_key}" --format json 2>&1)" || rc=$?
    if [[ ${rc} -ne 0 ]]; then
        return 1
    fi
    printf '%s' "${out}" | python3 -c '
import json, sys
try:
    data = json.loads(sys.stdin.read())
    ok = data.get("performed") is True or data.get("tool_status") == "SUCCESS"
except Exception:
    ok = False
raise SystemExit(0 if ok else 1)
' 2>/dev/null
}

reveal_control() {
    local target_package="$1"
    local text="$2"
    local selection=""
    selection="$(resolve_control_selection "${target_package}" "${text}" "Button")"
    if [[ -n "${selection}" ]]; then
        return 0
    fi
    local direction
    for direction in down up; do
        local attempt
        for attempt in 1 2 3 4; do
            local scroll_action=""
            scroll_action="$(resolve_scroll_action "${target_package}" "scroll_${direction}")"
            if [[ -z "${scroll_action}" ]]; then
                break
            fi
            local scroll_node scroll_id
            scroll_node="${scroll_action%%$'\t'*}"
            scroll_id="${scroll_action#*$'\t'}"
            perform_node_action "${target_package}" "${scroll_node}" "${scroll_id}" "scroll_${direction}" || break
            sleep 0.3
            selection="$(resolve_control_selection "${target_package}" "${text}" "Button")"
            if [[ -n "${selection}" ]]; then
                log "ui: scrolled Copilot panel ${direction} to reveal \"${text}\""
                return 0
            fi
        done
    done
    return 1
}

scroll_copilot_to_top() {
    local attempt
    for attempt in 1 2 3 4 5; do
        local scroll_action=""
        scroll_action="$(resolve_scroll_action "${PACKAGE}" "scroll_up")"
        if [[ -z "${scroll_action}" ]]; then
            return 0
        fi
        local scroll_node scroll_id
        scroll_node="${scroll_action%%$'\t'*}"
        scroll_id="${scroll_action#*$'\t'}"
        perform_node_action "${PACKAGE}" "${scroll_node}" "${scroll_id}" "scroll_up" || return 0
        sleep 0.2
    done
}

act_on_selection() {
    local target_package="$1"
    local text="$2"
    local selection="$3"
    local node_id action_id
    node_id="${selection%%$'\t'*}"
    action_id="${selection#*$'\t'}"
    local args=(interact act --package "${target_package}" -d "${ADB_SERIAL}" \
        --node "${node_id}" --text "${text}" --action click --format json)
    if [[ -n "${action_id}" && "${action_id}" != "${selection}" ]]; then
        args=(interact act --package "${target_package}" -d "${ADB_SERIAL}" \
            --node "${node_id}" --action-id "${action_id}" --text "${text}" --action click --format json)
    fi
    local out rc=0
    out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" "${args[@]}" 2>&1)" || rc=$?
    local ok=""
    ok="$(printf '%s' "${out}" | python3 -c '
import json, sys
try:
    data = json.loads(sys.stdin.read())
    print("ok" if (data.get("performed") is True or data.get("tool_status") == "SUCCESS") else "failed")
except Exception:
    print("failed")
' 2>/dev/null || true)"
    if [[ ${rc} -eq 0 && "${ok}" == "ok" ]]; then
        return 0
    fi
    return 1
}

click_text() {
    local text="$1"
    log_marker || return 1
    if [[ "${UI_METHOD}" != "tap" ]]; then
        local out rc=0
        out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" interact act \
            --package "${PACKAGE}" -d "${ADB_SERIAL}" \
            --text "${text}" --action click --format json 2>&1)" || rc=$?
        local status=""
        status="$(printf '%s' "${out}" | python3 -c '
import json, sys
raw = sys.stdin.read()
try:
    data = json.loads(raw)
except Exception:
    print("")
    raise SystemExit
performed = data.get("performed") is True or data.get("tool_status") == "SUCCESS"
parts = []
for key in ("tool_status", "execution", "performed", "elapsedMs"):
    if key in data:
        parts.append("%s=%s" % (key, data[key]))
if not parts:
    parts.append("status=unknown")
print(("ok " if performed else "failed ") + " ".join(parts))
' 2>/dev/null || true)"
        if [[ ${rc} -eq 0 && "${status}" == ok\ * ]]; then
            log "ui: clicked \"${text}\" via pico-cli interact act (${status#ok })"
            return 0
        fi
        reveal_control "${PACKAGE}" "${text}" || true
        local selection=""
        selection="$(resolve_control_selection "${PACKAGE}" "${text}" "Button")"
        if [[ -n "${selection}" ]] && act_on_selection "${PACKAGE}" "${text}" "${selection}"; then
            log "ui: clicked \"${text}\" via fresh published node ${selection%%$'\t'*}"
            return 0
        fi
        if [[ "${UI_METHOD}" == "interact" ]]; then
            log "ERROR: interact act failed for \"${text}\" (rc=${rc}, status=${status:-none})"
            return 1
        fi
        log "ui: interact act unavailable for \"${text}\" (rc=${rc}, status=${status:-none}); using normalized tap"
    fi
    fallback_tap "${text}"
}

click_system_allow() {
    log_marker || return 1
    # The PICO permission dialog is published under com.picoxr.systemui.
    # Text "Allow" alone is ambiguous with "Don't allow", so resolve one fresh
    # Allow node ID and invoke its published click action.
    if [[ "${UI_METHOD}" == "tap" ]]; then
        fallback_tap "Allow"
        return $?
    fi
    local selection=""
    selection="$(resolve_control_selection "com.picoxr.systemui" "Allow" "Button")"
    if [[ -n "${selection}" ]] && act_on_selection "com.picoxr.systemui" "Allow" "${selection}"; then
        log "ui: clicked \"Allow\" via com.picoxr.systemui node ${selection%%$'\t'*}"
        return 0
    fi
    if [[ "${UI_METHOD}" == "interact" ]]; then
        log "ERROR: com.picoxr.systemui Allow node not actionable"
        return 1
    fi
    log "ui: com.picoxr.systemui Allow action failed; using normalized tap"
    fallback_tap "Allow"
}

click_if_present() {
    local text="$1"
    log_marker || return 1
    if [[ "${UI_METHOD}" == "tap" ]]; then
        return 1
    fi
    local selection=""
    selection="$(resolve_control_selection "${PACKAGE}" "${text}" "Button")"
    if [[ -n "${selection}" ]] && act_on_selection "${PACKAGE}" "${text}" "${selection}"; then
        log "ui: clicked optional \"${text}\" via fresh published node ${selection%%$'\t'*}"
        return 0
    fi
    return 1
}

launch_app_only() {
    log_marker || return 1
    local launch_out=""
    if ! launch_out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" app launch "${PACKAGE}" -d "${ADB_SERIAL}" --format plain 2>&1)"; then
        log "ERROR: pico-cli app launch failed"
        log_block "$(printf '%s' "${launch_out}")"
        return 1
    fi
    log_block "$(printf '%s' "${launch_out}")"
    return 0
}

launch_scene() {
    local scene="$1"
    log ""
    log "## Scene: ${scene}"
    local cfg_out=""
    if ! cfg_out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" emulator config set background "${scene}" 2>&1)"; then
        log "ERROR: emulator scene switch to '${scene}' failed"
        log_block "$(printf '%s' "${cfg_out}")"
        return 1
    fi
    if printf '%s' "${cfg_out}" | grep -Eq '"tool_status"[[:space:]]*:[[:space:]]*"(ERROR|FAILED)"'; then
        log "ERROR: emulator scene switch to '${scene}' reported failure"
        log_block "$(printf '%s' "${cfg_out}")"
        return 1
    fi
    log_block "$(printf '%s' "${cfg_out}")"
    log "background requested: ${scene}"
    adb_cmd shell am force-stop "${PACKAGE}" >/dev/null 2>&1 || true
    clear_logcat
    launch_app_only
}

camera_move() {
    log_marker || return 1
    local plan="$1"
    local description="$2"
    local out
    if ! out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" camera move -d "${ADB_SERIAL}" \
        --intent-json "${plan}" --format json 2>&1)"; then
        log "ERROR: camera move failed: ${description}"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    if printf '%s' "${out}" | grep -Eq '"tool_status"[[:space:]]*:[[:space:]]*"(ERROR|FAILED)"'; then
        log "ERROR: camera move reported failure: ${description}"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    log "camera: ${description}"
    log_block "$(printf '%s' "${out}" | show_json_summary)"
}

camera_move_text() {
    log_marker || return 1
    local text="$1"
    local description="$2"
    local out
    if ! out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" camera move -d "${ADB_SERIAL}" \
        --text "${text}" --format json 2>&1)"; then
        log "ERROR: camera move failed: ${description}"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    if printf '%s' "${out}" | grep -Eq '"tool_status"[[:space:]]*:[[:space:]]*"(ERROR|FAILED)"'; then
        log "ERROR: camera move reported failure: ${description}"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    log "camera: ${description}"
    log_block "$(printf '%s' "${out}" | show_json_summary)"
}

camera_reset() {
    log_marker || return 1
    local out
    if ! out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" camera reset -d "${ADB_SERIAL}" --format json 2>&1)"; then
        log "ERROR: camera reset failed"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    if printf '%s' "${out}" | grep -Eq '"tool_status"[[:space:]]*:[[:space:]]*"(ERROR|FAILED)"'; then
        log "ERROR: camera reset reported failure"
        log_block "$(printf '%s' "${out}" | show_json_summary)"
        return 1
    fi
    log "camera: reset to origin"
    log_block "$(printf '%s' "${out}" | show_json_summary)"
}

show_tools() {
    # The switch stands on the card, on one line with its name. It is no button for a tool that reads the screen: its role is not asked.
    # Its press is written in the log like every other action.
    log_marker || return 1
    local selection=""
    selection="$(resolve_control_selection "${PACKAGE}" "Engineer’s tools" "")"
    if [[ -z "${selection}" ]] || ! act_on_selection "${PACKAGE}" "Engineer’s tools" "${selection}"; then
        log "ERROR: the switch of the engineer's tools cannot be pressed (node ${selection:-not found})"
        return 1
    fi
    log "ui: clicked \"Engineer’s tools\" via fresh published node ${selection%%$'\t'*}"
    if ! wait_log "action=SET_ENGINEER_TOOLS\(true\)" "engineer's tools shown" 10; then
        log "ERROR: the engineer's tools did not open"
        return 1
    fi
    sleep 0.6
    return 0
}

ensure_advanced_open() {
    local selection=""
    selection="$(resolve_control_selection "${PACKAGE}" "Hide Advanced" "Button")"
    if [[ -n "${selection}" ]]; then
        log "ui: Advanced drawer already open"
        return 0
    fi
    click_text "Advanced" || return 1
    sleep 0.4
    selection="$(resolve_control_selection "${PACKAGE}" "Hide Advanced" "Button")"
    if [[ -z "${selection}" ]]; then
        reveal_control "${PACKAGE}" "Hide Advanced" || true
        selection="$(resolve_control_selection "${PACKAGE}" "Hide Advanced" "Button")"
    fi
    if [[ -z "${selection}" ]]; then
        log "ERROR: Advanced drawer did not open"
        return 1
    fi
    log "ui: Advanced drawer opened"
    return 0
}

close_advanced_if_open() {
    local selection=""
    selection="$(resolve_control_selection "${PACKAGE}" "Hide Advanced" "Button")"
    if [[ -n "${selection}" ]]; then
        scroll_copilot_to_top
        click_text "Hide Advanced" || true
        sleep 0.4
        log "ui: Advanced drawer closed"
    fi
}

wait_for_seat() {
    if wait_log "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE" "native TABLE seat" 30; then
        append_log_lines "PROBE_AUDIT|PROBE |SpatialSpecSurface DECISION|SCENE_VERDICT|SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE"
        return 0
    fi
    return 1
}

wait_for_verdict() {
    if wait_log "SCENE_VERDICT tone=" "3D scene verdict" "${VERDICT_WAIT_SECONDS:-15}"; then
        append_log_lines "SCENE_VERDICT"
        return 0
    fi
    log "ERROR: expected 3D scene verdict was not observed"
    return 1
}

wait_for_diagnosis() {
    local case_id="$1"
    if wait_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS\(${case_id}" "${case_id} proposal" 20; then
        append_log_lines "DIAGNOSIS action=|Copilot computed proposal"
        return 0
    fi
    return 1
}

mute_emulator_audio() {
    local vol_out="" dumps_out="" audio_report=""
    if ! adb_cmd shell cmd audio adj-mute 3 >/dev/null 2>&1; then
        log "ERROR: failed to mute emulator audio (cmd audio adj-mute 3 returned an error)"
        return 1
    fi
    vol_out="$(adb_cmd shell cmd audio get-stream-volume 3 2>/dev/null | tr -d '\r' || true)"
    dumps_out="$(adb_cmd shell dumpsys audio 2>/dev/null | tr -d '\r' || true)"
    audio_report="$(python3 - "$vol_out" "$dumps_out" <<'PYAUDIO'
import re
import sys

vol_text, dump = sys.argv[1], sys.argv[2]
lines = dump.splitlines()
blocks = []
i = 0
while i < len(lines):
    if lines[i].strip() == "- STREAM_MUSIC:":
        j = i + 1
        block = []
        while j < len(lines) and not lines[j].startswith("-") and lines[j].strip() != "--":
            block.append(lines[j])
            j += 1
        blocks.append(block)
        i = j
    else:
        i += 1

def fail(message):
    print("ERROR:" + message)
    raise SystemExit(0)

if len(blocks) != 1:
    fail("dumpsys audio has no unique STREAM_MUSIC block")
block = [line.strip() for line in blocks[0]]
muted = [line for line in block if re.match(r"^Muted:", line)]
if len(muted) != 1:
    fail("STREAM_MUSIC Muted field missing or contradictory")
if muted[0] != "Muted: true":
    fail("STREAM_MUSIC Muted is not true (%s)" % muted[0])
internal = [line for line in block if re.match(r"^Muted Internally:", line)]
internal_value = "unavailable"
if len(internal) > 1:
    fail("STREAM_MUSIC Muted Internally is contradictory")
if internal:
    match = re.match(r"^Muted Internally:\s*(true|false)$", internal[0])
    if not match:
        fail("STREAM_MUSIC Muted Internally is unreadable")
    internal_value = match.group(1)
    if internal_value == "true":
        fail("STREAM_MUSIC reports Muted Internally true (contradiction)")
vols = []
for line in block:
    match = re.match(r"^streamVolume:\s*(\d+)$", line)
    if match:
        vols.append(int(match.group(1)))
if len(set(vols)) > 1:
    fail("STREAM_MUSIC streamVolume is contradictory")
get_volume = None
match = re.search(r"(?:->|:)\s*(\d+)\b", vol_text.strip())
if match:
    get_volume = int(match.group(1))
    if get_volume != 0:
        fail("get-stream-volume 3 returned %d" % get_volume)
if vols and vols[0] != 0:
    fail("STREAM_MUSIC streamVolume is %d" % vols[0])
if get_volume is not None and vols and get_volume != vols[0]:
    fail("volume readings contradict")
if get_volume is None and not vols:
    volume_state = "unavailable"
elif get_volume is not None:
    volume_state = str(get_volume)
else:
    volume_state = str(vols[0])
print("OK:STREAM_MUSIC Muted: true; Muted Internally: %s; volume: %s; get-stream-volume 3: %s" % (
    internal_value, volume_state, "unavailable" if get_volume is None else str(get_volume)
))
PYAUDIO
)"
    case "${audio_report}" in
        OK:*)
            log "emulator audio: muted (adb shell cmd audio adj-mute 3; verified ${audio_report#OK:})"
            return 0
            ;;
        *)
            log "ERROR: emulator audio mute verification failed: ${audio_report#ERROR:}"
            return 1
            ;;
    esac
}
log ""
log "=== SpatialSpec Copilot — scripted judge walkthrough ==="
log "date_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ)"
log "package=${PACKAGE}"
log "apk=${APK_REL}"
log "apk_sha256=$(shasum -a 256 "${APK_PATH}" | awk '{print $1}')"
log "rooms=${ROOMS_SPEC}"
log "ui_method=${UI_METHOD}"

# Mute the emulator before any install or app launch and verify the stream state.
mute_emulator_audio || exit 1

ROOMS_NORM=",${ROOMS_SPEC},"
case "${ROOMS_NORM}" in
    *,livingroom,*) include_livingroom=1 ;;
    *) include_livingroom=0 ;;
esac
case "${ROOMS_NORM}" in
    *,museum,*) include_museum=1 ;;
    *) include_museum=0 ;;
esac
case "${ROOMS_NORM}" in
    *,bedroom,*) include_bedroom=1 ;;
    *) include_bedroom=0 ;;
esac

log ""
log "run_id=${RUN_ID}"
log "## Cold install"
log "Cold install: uninstalling ${PACKAGE} wipes existing app data (preferences, exported sign-off JSON) on ${ADB_SERIAL}."
existing_path="$(adb_cmd shell pm path "${PACKAGE}" 2>/dev/null | tr -d '\r' || true)"
if printf '%s\n' "${existing_path}" | grep -q "package:"; then
    if ! uninstall_out="$(adb_cmd uninstall "${PACKAGE}" 2>&1)"; then
        log "ERROR: failed to uninstall existing ${PACKAGE} before cold install"
        log_block "${uninstall_out}"
        exit 1
    fi
    log_block "$(printf 'uninstalled=%s\n%s' "${PACKAGE}" "${uninstall_out}")"
fi
if ! install_out="$(PICO_CLI_NO_TELEMETRY=1 "${PICO_CLI}" app install "${APK_REL}" --replace -d "${ADB_SERIAL}" 2>&1)"; then
    log "ERROR: app install failed for ${APK_REL}"
    log_block "$(printf '%s' "${install_out}")"
    exit 1
fi
log_block "$(printf '%s' "${install_out}")"
if ! identity_error="$(validate_installed_package_identity_shared "${ADB_BIN}" "${ADB_SERIAL}" "${PACKAGE}")"; then
    log "ERROR: ${identity_error#ERROR: }"
    exit 1
fi
log "installed=${PACKAGE} versionCode=3 versionName=1.2 debuggable=true"
log "installed=${PACKAGE} versionCode=3 versionName=1.2 debuggable=true"
adb_cmd shell pm revoke "${PACKAGE}" com.picovr.permission.SPATIAL_DATA >/dev/null 2>&1 || true

if [[ "${include_livingroom}" -eq 1 ]]; then
    camera_reset || exit 1
    launch_scene "livingroom_day" || exit 1
    wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "USDZ startup" 45 || exit 1
    append_log_lines "mesh pipeline ready|ECS audio graph attached|STAGE_USABLE_READY"
    sleep 1
    capture_screen "01-livingroom-onboarding.png" "Fresh cold launch in livingroom_day with its first card: one button and the line about the room."

    log ""
    log "## Living room — place on my table, authorize, diagnose"
    click_text "Place it on my table" || exit 1
    sleep 1
    capture_screen "02-permission-dialog.png" "PICO scene-data permission dialog opened by Place it on my table."
    click_system_allow || exit 1
    if ! wait_for_seat; then
        log "ERROR: no native TABLE seat after Allow"
        exit 1
    fi
    wait_for_verdict || exit 1
    if ! wait_log "LOOK_DOWN_GUIDE visible=true" "look-down guide visible after Allow" 10; then
        log "ERROR: look-down guide did not become visible after Allow"
        append_log_lines "LOOK_DOWN_GUIDE|HMD_POSE|SURFACE_STATE"
        exit 1
    fi
    append_log_lines "LOOK_DOWN_GUIDE|HMD_POSE"
    sleep 0.3
    capture_screen "03-livingroom-after-allow.png" "After Allow and auto-seat at the horizontal eye-level pose: the table and seated assembly are below the field of view and the non-blocking 'Look down at your table' guide is visible below the gaze axis (documented look-down observation)."

    camera_move_text "turn right 12 degrees then look down 50 degrees" "lower the gaze 50 degrees and turn 12 degrees right to frame the seated model, verdict and panels" || exit 1
    if ! wait_log "LOOK_DOWN_GUIDE visible=false" "look-down guide hidden after looking down" 10; then
        log "ERROR: look-down guide did not hide after the gaze moved down"
        append_log_lines "LOOK_DOWN_GUIDE|HMD_POSE"
        exit 1
    fi
    append_log_lines "LOOK_DOWN_GUIDE"
    sleep 1.5
    capture_screen "04-livingroom-seated.png" "Seated model on the living-room TABLE: its two gaps marked in red, one sign and one card; the look-down guide is absent."

    show_tools || exit 1
    ensure_advanced_open || exit 1
    click_text "ALPHA" || exit 1
    wait_for_diagnosis "ALPHA" || exit 1
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "05-livingroom-alpha-proposal.png" "ALPHA proposal opened from the Advanced drawer, with room-constrained plan and Apply plan."
    click_text "Apply plan" || exit 1
    wait_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS\(\) decision=APPLIED.*caseId=ALPHA" "ALPHA applied" 20 || exit 1
    append_log_lines "DIAGNOSIS action=CONFIRM_DIAGNOSIS"
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "06-livingroom-alpha-applied.png" "ALPHA plan applied (AVN selected, X section, envelopes and pins)."

    ensure_advanced_open || exit 1
    click_text "BETA" || exit 1
    wait_for_diagnosis "BETA" || exit 1
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "07-livingroom-beta-proposal.png" "BETA proposal card over the ALPHA-applied scene."
    click_text "Apply plan" || exit 1
    wait_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS\(\) decision=APPLIED.*caseId=BETA" "BETA applied" 20 || exit 1
    append_log_lines "DIAGNOSIS action=CONFIRM_DIAGNOSIS"
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "08-livingroom-beta-applied.png" "BETA plan applied (OPT selected, Y section)."

    ensure_advanced_open || exit 1
    click_text "+5 mm TEST" || exit 1
    if ! wait_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS\(ALPHA.*status=INFEASIBLE" "+5 mm TEST infeasible proposal" 20; then
        log "ERROR: +5 mm TEST did not produce the INFEASIBLE proposal"
        exit 1
    fi
    append_log_lines "DIAGNOSIS action=|Copilot computed proposal"
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "09-livingroom-infeasible.png" "INFEASIBLE proposal from +5 mm TEST (red card, Close only)."
    click_text "Close" || exit 1
    sleep 0.4
    close_advanced_if_open
    scroll_copilot_to_top
    click_text "Export Sign-Off" || exit 1
    wait_log "Exported Engineering Sign-Off Brief" "sign-off export" 20 || exit 1
    append_log_lines "Exported Engineering Sign-Off Brief"
    scroll_copilot_to_top
    sleep 1.8
    capture_screen "10-livingroom-export.png" "Engineering Sign-Off Brief receipt card after BETA apply."
fi

if [[ "${include_museum}" -eq 1 ]]; then
    camera_reset || exit 1
    launch_scene "museum_day" || exit 1
    wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "museum startup" 45 || exit 1
    if ! wait_log "discovery=TABLE_TOO_FAR" "museum far-table state" 25; then
        log "ERROR: museum far-table REFERENCE_FALLBACK state was not observed"
        exit 1
    fi
    append_log_lines "PROBE_AUDIT|PROBE |SpatialSpecSurface DECISION"
    click_if_present "Dismiss" || true
    sleep 0.6
    capture_screen "11-museum-far.png" "museum_day default probe before moving toward the table."
    adb_cmd shell am force-stop "${PACKAGE}" >/dev/null 2>&1 || true
    camera_move '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":-35,"verticalDegrees":0,"durationMs":500},{"kind":"move","direction":"forward","distanceMeters":12.1,"durationMs":500}]}' "turn left 35° and move forward 12.1 m toward the museum table" || exit 1
    clear_logcat || exit 1
    launch_app_only || exit 1
    wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "museum startup at the table pose" 45 || exit 1
    if ! wait_for_seat; then
        log "ERROR: no native TABLE seat in museum_day after camera move"
        exit 1
    fi
    wait_for_verdict || exit 1
    sleep 1
    capture_screen "12-museum-seated.png" "Auto-seated on the about one metre museum TABLE: one sign and one card."
    show_tools || exit 1
    for _ in 1 2 3 4; do
        click_text "Scale +" || exit 1
        sleep 0.3
    done
    sleep 0.6
    capture_screen "13-museum-scaled-165.png" "Museum assembly scaled four steps to 1.65x: amber contour, section cut and 3D verdict."
    ensure_advanced_open || exit 1
    click_text "ALPHA" || exit 1
    wait_for_diagnosis "ALPHA" || exit 1
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "14-museum-alpha.png" "Museum ALPHA proposal from the Advanced drawer over the 1.65x section-cut scene."
fi

if [[ "${include_bedroom}" -eq 1 ]]; then
    camera_reset || exit 1
    launch_scene "bedroom_day" || exit 1
    wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "bedroom startup" 45 || exit 1
    if ! wait_log "discovery=TABLE_TOO_FAR" "bedroom far-table state" 25; then
        log "ERROR: bedroom far-table REFERENCE_FALLBACK state was not observed"
        exit 1
    fi
    append_log_lines "PROBE_AUDIT|PROBE |SpatialSpecSurface DECISION"
    click_if_present "Dismiss" || true
    sleep 0.6
    capture_screen "15-bedroom-far.png" "bedroom_day default probe before moving to the visible round table."
    adb_cmd shell am force-stop "${PACKAGE}" >/dev/null 2>&1 || true
    camera_move_text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees" "move to the visible-table pose (round wooden table 0.318 m in the foreground)" || exit 1
    sleep 1
    capture_screen "16-bedroom-visible-table-clean.png" "Clean bedroom scene at the visible-table pose: round wooden table 0.318 m with its cup in the foreground."
    clear_logcat || exit 1
    launch_app_only || exit 1
    cp "${LOG_MARKER_FILE}" "${TMP_DIR}/presence-session-marker.raw"
    wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "bedroom startup at the visible-table pose" 45 || exit 1
    if ! wait_for_seat; then
        log "ERROR: no native TABLE seat in bedroom_day at the visible-table pose"
        exit 1
    fi
    wait_for_verdict || exit 1
    sleep 1
    capture_screen "17-bedroom-seated.png" "Auto-seated on the visible 0.318 × 0.318 m round wooden table: the red sign says that it is too small, and by how much."
    show_tools || exit 1
    ensure_advanced_open || exit 1
    click_text "ALPHA" || exit 1
    wait_for_diagnosis "ALPHA" || exit 1
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "18-bedroom-alpha-proposal.png" "Bedroom ALPHA proposal over the visible round wooden table."
    click_text "Apply plan" || exit 1
    wait_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS\(\) decision=APPLIED.*caseId=ALPHA" "bedroom ALPHA isolation applied" 20 || exit 1
    if ! wait_log "SCENE_VERDICT .*visible=true isolation=AVIONICS_BAY\+CORE_MANIFOLD .*scale=0\.65" "bedroom isolated pair verdict at 0.65x" 10; then
        log "ERROR: confirmation verdict for the isolated pair at 0.65x was not observed on the current PID"
        exit 1
    fi
    hold_expected_pair="AVIONICS_BAY+CORE_MANIFOLD"
    hold_expected_scale="0.65"
    hold_pid_ref="$(current_app_pid)"
    hold_verdict_ref="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null \
        | python3 "${TMP_DIR}/log-after-marker.py" "${LOG_MARKER_FILE}" \
        | awk -v pid="${hold_pid_ref}" '$3 == pid { print }' \
        | grep -E "SCENE_VERDICT .*visible=true isolation=AVIONICS_BAY\+CORE_MANIFOLD .*scale=0\.65" | tail -n 1 || true)"
    if [[ -z "${hold_verdict_ref}" ]]; then
        log "ERROR: missing fresh ALPHA confirmation verdict reference"
        exit 1
    fi
    append_log_lines "DIAGNOSIS action=CONFIRM_DIAGNOSIS|DIAGNOSIS action=PROPOSE_DIAGNOSIS"
    scroll_copilot_to_top
    sleep 0.7
    capture_screen "19-bedroom-alpha-isolated.png" "After Apply plan: isolated conflict view on the visible round wooden table."
    hold_pid_before="$(adb_cmd shell pidof "${PACKAGE}" 2>/dev/null | tr -d '\r' | awk '{print $1}')"
    hold_expected_pair="${hold_expected_pair:-AVIONICS_BAY+CORE_MANIFOLD}"
    hold_expected_scale="${hold_expected_scale:-0.65}"
    hold_verdict_ref="${hold_verdict_ref:-}"
    if [[ -z "${hold_pid_before}" ]]; then
        log "ERROR: cannot read the app PID before the 25 s stability hold"
        exit 1
    fi
    if ! hold_log_before="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null)"; then
        log "ERROR: logcat read failed before the 25 s stability hold"
        exit 1
    fi
    if [[ -z "${hold_log_before}" ]]; then
        log "ERROR: empty logcat before the 25 s stability hold"
        exit 1
    fi
    hold_surface_before="$(printf '%s\n' "${hold_log_before}" | grep 'SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE' | tail -n 1 || true)"
    if [[ -z "${hold_surface_before}" ]]; then
        log "ERROR: no native SURFACE_STATE before the 25 s stability hold"
        exit 1
    fi
    hold_surface_id="$(printf '%s\n' "${hold_surface_before}" | sed -n 's/.*surfaceId=\([^ ]*\).*/\1/p')"
    hold_surface_source="$(printf '%s\n' "${hold_surface_before}" | sed -n 's/.*source=\([^ ]*\).*/\1/p')"
    hold_viewer="$(printf '%s\n' "${hold_surface_before}" | sed -n 's/.*viewer=\(([^)]*)\).*/\1/p')"
    hold_anchor="$(printf '%s\n' "${hold_surface_before}" | sed -n 's/.*anchorUuid=\([^ ]*\).*/\1/p' | head -n 1 || true)"
    if [[ -z "${hold_anchor}" || "${hold_anchor}" == "none" ]]; then
        hold_anchor="$(printf '%s\n' "${hold_log_before}" | grep -E 'ANCHOR_PRESENCE .*present=true verificationOk=true' | sed -n 's/.*anchorUuid=\([^ ]*\).*/\1/p' | head -n 1 || true)"
    fi
    if [[ -z "${hold_anchor}" ]]; then
        hold_anchor="$(printf '%s\n' "${hold_log_before}" | grep -E 'anchorUuid=' | sed -n 's/.*anchorUuid=\([^ ]*\).*/\1/p' | tail -n 1 || true)"
    fi
    if [[ -z "${hold_surface_id}" || -z "${hold_surface_source}" || -z "${hold_viewer}" || -z "${hold_anchor}" ]]; then
        log "ERROR: incomplete native anchor/view state before the 25 s stability hold"
        exit 1
    fi
    hold_presence_before="$(printf '%s\n' "${hold_log_before}" | grep -c 'ANCHOR_PRESENCE .*present=true verificationOk=true' || true)"
    hold_hmd_before="$(printf '%s\n' "${hold_log_before}" | grep 'HMD_POSE raw=' | sed -n 's/.*HMD_POSE raw=(\([^)]*\)).*/\1/p' | tail -n 1 || true)"
    hold_tmp_root="${TMP_DIR:-${TMPDIR:-/tmp}}"
    hold_before_file="$(mktemp "${hold_tmp_root}/hold-before.XXXXXX")"
    hold_after_file="$(mktemp "${hold_tmp_root}/hold-after.XXXXXX")"
    printf '%s\n' "${hold_log_before}" > "${hold_before_file}"
    hold_started_epoch="$(date +%s)"
    sleep 25
    if ! hold_log_after="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null)"; then
        log "ERROR: logcat read failed at T+25 s"
        exit 1
    fi
    if [[ -z "${hold_log_after}" ]]; then
        log "ERROR: empty logcat at T+25 s"
        exit 1
    fi
    printf '%s\n' "${hold_log_after}" > "${hold_after_file}"
    hold_pid_after="$(adb_cmd shell pidof "${PACKAGE}" 2>/dev/null | tr -d '\r' | awk '{print $1}')"
    if [[ -z "${hold_pid_after}" || "${hold_pid_after}" != "${hold_pid_before}" ]]; then
        log "ERROR: app process changed or died during the 25 s hold (${hold_pid_before} -> ${hold_pid_after:-none})"
        exit 1
    fi
    if ! hold_check_out="$(python3 - "${hold_before_file}" "${hold_after_file}" \
        "${hold_pid_before}" "${hold_pid_after}" "${hold_anchor}" "${hold_surface_id}" \
        "${hold_surface_source}" "${hold_viewer}" "${hold_started_epoch}" "${hold_presence_before}" \
        "${hold_expected_pair}" "${hold_expected_scale}" "${hold_verdict_ref}" <<'PYHOLD'
import datetime
import re
import sys

before_path, after_path, pid_before, pid_after, anchor, surface_id, source, viewer, started, count_before, expected_pair, expected_scale, ref_line = sys.argv[1:14]
before = open(before_path, encoding="utf-8").read().splitlines()
after = open(after_path, encoding="utf-8").read().splitlines()
errors = []
started_epoch = float(started)
base_year = datetime.datetime.fromtimestamp(started_epoch).year

def fields(line, key):
    m = re.search(r"(?:^|\s)" + re.escape(key) + r"=([^\s]+)", line)
    return m.group(1) if m else ""

def line_pid(line):
    m = re.match(r"^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d{3}\s+(\d+)\s+\d+\s+[IWE]\s+", line)
    return m.group(1) if m else ""

def resolve_ts(line):
    m = re.match(r"^(\d\d)-(\d\d)\s+(\d\d):(\d\d):(\d\d)\.(\d{3})", line)
    if not m:
        return None
    mo, d, h, mi, s, ms = map(int, m.groups())
    target = started_epoch + 50.0
    best = None
    for year in (base_year - 1, base_year, base_year + 1):
        try:
            t = datetime.datetime(year, mo, d, h, mi, s, ms * 1000).timestamp()
        except ValueError:
            continue
        if best is None or abs(t - target) < abs(best - target):
            best = t
    return best

def last_surface(lines):
    rows = [l for l in lines if "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE" in l]
    return rows[-1] if rows else None

sb = last_surface(before)
sa = last_surface(after)
if sb is None or sa is None:
    errors.append("native SURFACE_STATE missing before or after hold")
else:
    for key in ("surfaceId", "source", "viewer", "assemblyScale", "pivotY"):
        if fields(sb, key) != fields(sa, key):
            errors.append(f"SURFACE_STATE {key} changed during hold ({fields(sb, key)} -> {fields(sa, key)})")
    if "FLOATING_STAGE" in sa:
        errors.append("surface returned to floating during hold")
if any(re.search(r"SURFACE_LOST|TABLE_LOST|SCENE PERMISSION REQUIRED|PERMISSION_REVOKED", l) for l in after):
    errors.append("loss/revocation event observed during hold")
if any("HMD_POSE unavailable" in l or "poseAvailable=false" in l for l in after if "SURFACE_STATE" not in l):
    errors.append("HMD pose became unavailable during hold")
hmd_b = [l for l in before if "HMD_POSE raw=" in l]
hmd_a = [l for l in after if "HMD_POSE raw=" in l]
if hmd_b and hmd_a:
    raw_b = re.search(r"HMD_POSE raw=\(([^)]*)\)", hmd_b[-1])
    raw_a = re.search(r"HMD_POSE raw=\(([^)]*)\)", hmd_a[-1])
    if raw_b and raw_a and raw_b.group(1) != raw_a.group(1):
        errors.append("HMD view changed during hold")

# E11: the visible ALPHA confirmation verdict is the reference for every following
# verdict and surface state until the end of the hold.
ref_ts = resolve_ts(ref_line) if ref_line else None
if not ref_line:
    ref_ts = None  # standalone C6-tenue fragment replay without a reference line
elif ref_ts is None:
    errors.append("ALPHA confirmation verdict has no dated timestamp")
else:
    if ref_ts < started_epoch - 60.0 or ref_ts > started_epoch + 60.0:
        errors.append(f"ALPHA confirmation verdict is not fresh around the hold window (delta={ref_ts - started_epoch:.1f}s)")
    if fields(ref_line, "isolation") != expected_pair:
        errors.append("ALPHA confirmation verdict pair differs: " + fields(ref_line, "isolation"))
    try:
        if abs(float(fields(ref_line, "scale")) - float(expected_scale)) > 0.001:
            errors.append("ALPHA confirmation verdict scale differs: " + fields(ref_line, "scale"))
    except ValueError:
        errors.append("ALPHA confirmation verdict scale unreadable")
    ref_tone = fields(ref_line, "tone")
    verdicts = [
        l for l in after
        if "SCENE_VERDICT" in l and (line_pid(l) == pid_after) and (resolve_ts(l) or -1e18) >= ref_ts - 0.001
    ]
    if not verdicts:
        errors.append("no SCENE_VERDICT after the ALPHA confirmation verdict")
    for l in verdicts:
        iso = fields(l, "isolation")
        scale_txt = fields(l, "scale")
        tone = fields(l, "tone")
        if iso != expected_pair:
            errors.append(f"verdict pair drifted after confirmation: {iso} != {expected_pair}")
        if "visible=true" not in l:
            errors.append("verdict no longer visible during hold")
        if ref_tone and tone and tone != ref_tone:
            errors.append(f"verdict tone drifted after confirmation: {tone} != {ref_tone}")
        try:
            if abs(float(scale_txt) - float(expected_scale)) > 0.001:
                errors.append(f"verdict scale drifted after confirmation: {scale_txt} != {expected_scale}")
        except ValueError:
            errors.append(f"verdict scale unreadable after confirmation: {scale_txt!r}")
        if "FLOATING_STAGE" in l:
            errors.append("verdict reports FLOATING_STAGE during hold")
    surfaces_after_ref = [
        l for l in after
        if "SURFACE_STATE " in l and (line_pid(l) == pid_after) and (resolve_ts(l) or -1e18) >= ref_ts - 0.001
    ]
    for l in surfaces_after_ref:
        if "mode=DEVICE_SPATIAL_SURFACE" not in l or "FLOATING_STAGE" in l:
            errors.append("surface mode drifted after confirmation: " + l[-160:])
        if sb is not None:
            for key in ("surfaceId", "source", "viewer"):
                if fields(l, key) != fields(sb, key):
                    errors.append(f"surface state {key} drifted after confirmation")
        if fields(l, "assemblyScale") and abs(float(fields(l, "assemblyScale")) - float(expected_scale)) > 0.001:
            errors.append("surface state assemblyScale drifted after confirmation: " + fields(l, "assemblyScale"))

presence_all = [l for l in after if "ANCHOR_PRESENCE" in l]
positive = [l for l in presence_all if re.search(r"present=true verificationOk=true", l)]
if not positive:
    errors.append("no verified positive ANCHOR_PRESENCE at T+25")
else:
    last = positive[-1]
    for l in presence_all:
        if "present=false" in l or "verificationOk=false" in l or "state=ABSENT" in l or "state=INDETERMINATE" in l:
            errors.append("non-present/absent transition in ANCHOR_PRESENCE during hold: " + l[-160:])
            break
    if fields(last, "anchorUuid") != anchor:
        errors.append("final ANCHOR_PRESENCE anchor differs from seated anchor")
    if fields(last, "surfaceId") != surface_id or fields(last, "source") != source:
        errors.append("final ANCHOR_PRESENCE surface/source differs from native SURFACE_STATE")
    ts = resolve_ts(last)
    if ts is None:
        errors.append("final ANCHOR_PRESENCE has no dated timestamp")
    else:
        before_stamps = [x for x in (resolve_ts(l) for l in before) if x is not None]
        if before_stamps:
            diff = ts - max(before_stamps)
            if diff < 15.0:
                errors.append(f"final ANCHOR_PRESENCE is early/stale relative to the 25 s hold window (delta={diff:.1f}s; need >=15s)")
            if diff > 60.0:
                errors.append(f"final ANCHOR_PRESENCE is outside the hold window (delta={diff:.1f}s; need <=60s)")
        elif ts < started_epoch - 2.0:
            errors.append("final ANCHOR_PRESENCE predates the hold window")
    pids = re.findall(r"\s(\d+)\s+\d+\s+[IWE]\s+SpatialSpecStage:", last)
    if not pids or pids[0] != pid_after:
        errors.append("final ANCHOR_PRESENCE PID does not match the held app PID")
if len(positive) <= int(count_before or "0") and not any("capture" in e for e in errors):
    errors.append("no new verified positive ANCHOR_PRESENCE after hold start")
if errors:
    print("; ".join(errors), file=sys.stderr)
    raise SystemExit(1)
print("OK")
PYHOLD
)"; then
        log "ERROR: 25 s hold verification failed: ${hold_check_out}"
        exit 1
    fi
    hold_surface_after="$(printf '%s\n' "${hold_log_after}" | grep 'SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE' | tail -n 1 || true)"
    hold_surface_id_after="$(printf '%s\n' "${hold_surface_after}" | sed -n 's/.*surfaceId=\([^ ]*\).*/\1/p')"
    hold_surface_source_after="$(printf '%s\n' "${hold_surface_after}" | sed -n 's/.*source=\([^ ]*\).*/\1/p')"
    hold_viewer_after="$(printf '%s\n' "${hold_surface_after}" | sed -n 's/.*viewer=\(([^)]*)\).*/\1/p')"
    hold_presence_after_count="$(printf '%s\n' "${hold_log_after}" | grep -c 'ANCHOR_PRESENCE .*present=true verificationOk=true' || true)"
    hold_presence_last="$(printf '%s\n' "${hold_log_after}" | grep 'ANCHOR_PRESENCE .*present=true verificationOk=true' | tail -n 1 || true)"
    hold_hmd_after="$(printf '%s\n' "${hold_log_after}" | grep 'HMD_POSE raw=' | sed -n 's/.*HMD_POSE raw=(\([^)]*\)).*/\1/p' | tail -n 1 || true)"
    append_log_lines "ANCHOR_PRESENCE|SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE|SCENE_VERDICT|HMD_POSE raw="
    log "bedroom seat stability: held 25 s after isolation with same PID ${hold_pid_after}, fresh dated ANCHOR_PRESENCE on the same anchor (${hold_anchor}), same view (${hold_viewer}) and same isolation/scale, no SURFACE_LOST"
    log "hold checked pose before/after: surfaceId=${hold_surface_id} viewer=${hold_viewer} pivot/assembly unchanged, orientation HMD=${hold_hmd_after:-unchanged}"
    if declare -F click_if_present >/dev/null 2>&1; then
        if ! session_log_before_leave="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null)"; then
            log "ERROR: logcat read failed before leaving the seat"
            exit 1
        fi
        printf '%s\n' "${session_log_before_leave}" > "${TMP_DIR}/presence-session-before.txt"
        if ! click_if_present "Float Stage"; then
            log "ERROR: Float Stage control unavailable to leave the seated view after the hold"
            exit 1
        fi
        if ! wait_log "ANCHOR_PRESENCE_TRACKING stopped managers=" "presence tracking stopped after leaving the seat" 15; then
            log "ERROR: presence tracking managers did not stop after leaving the seated view"
            exit 1
        fi
        cp "${LOG_MARKER_FILE}" "${TMP_DIR}/leave-marker.raw"
        if ! after_leave_raw="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null)"; then
            log "ERROR: logcat read failed after leaving the seat"
            exit 1
        fi
        printf '%s\n' "${after_leave_raw}" > "${TMP_DIR}/leave-after.raw"
        if ! stop_check_out="$(python3 - "${TMP_DIR}/presence-session-marker.raw" "${TMP_DIR}/presence-session-before.txt" \
            "${TMP_DIR}/leave-marker.raw" "${TMP_DIR}/leave-after.raw" "${hold_pid_after}" "${TMP_DIR}/log-after-marker.py" <<'PYSTOP'
import re
import subprocess
import sys

session_marker, session_before, leave_marker, leave_after, pid, filter_script = sys.argv[1:7]

def fresh(marker, path):
    env_lines = subprocess.run(
        [sys.executable, filter_script, marker],
        input=open(path, encoding="utf-8", errors="replace").read(),
        capture_output=True,
        text=True,
        check=True,
    ).stdout.splitlines()
    return env_lines

def managers(lines, kind):
    found = set()
    for line in lines:
        if pid not in line.split()[:4]:
            continue
        m = re.search(r"ANCHOR_PRESENCE_TRACKING " + kind + r" managers=([^\s]*)", line)
        if m:
            for name in m.group(1).split(","):
                if name:
                    found.add(name)
    return found

session_lines = fresh(session_marker, session_before)
started = managers(session_lines, "started")
after_lines = fresh(leave_marker, leave_after)
failed_lines = [l for l in after_lines if "ANCHOR_PRESENCE_TRACKING stop failed managers=" in l]
stopped_lines = [l for l in after_lines if "ANCHOR_PRESENCE_TRACKING stopped managers=" in l]
if not stopped_lines:
    print("no fresh stopped managers line after Float Stage", file=sys.stderr)
    raise SystemExit(1)
if failed_lines:
    print("stop failure reported after leaving the seat", file=sys.stderr)
    raise SystemExit(1)
stopped = managers(after_lines, "stopped")
if stopped != started:
    print(f"stopped managers {sorted(stopped)} != started managers {sorted(started)}", file=sys.stderr)
    raise SystemExit(1)
print("OK started=" + (",".join(sorted(started))) + " stopped=" + (",".join(sorted(stopped))))
PYSTOP
)"; then
            log "ERROR: tracking stop set verification failed: ${stop_check_out}"
            exit 1
        fi
        log "presence tracking session check: ${stop_check_out}"
        append_log_lines "ANCHOR_PRESENCE_TRACKING stopped managers=|ANCHOR_PRESENCE_TRACKING started managers="
    fi
fi

log ""
log "## Captures"
(
    cd "${STAGE_DIR}"
    shopt -s nullglob
    capture_files=(*.jpg *.png)
    if [[ ${#capture_files[@]} -gt 0 ]]; then
        shasum -a 256 "${capture_files[@]}" | sort -k2 > SHA256SUMS
    else
        : > SHA256SUMS
    fi
)
expected_capture_bases=()
if [[ "${include_livingroom}" -eq 1 ]]; then
    expected_capture_bases+=(
        01-livingroom-onboarding 02-permission-dialog 03-livingroom-after-allow
        04-livingroom-seated 05-livingroom-alpha-proposal 06-livingroom-alpha-applied
        07-livingroom-beta-proposal 08-livingroom-beta-applied 09-livingroom-infeasible
        10-livingroom-export
    )
fi
if [[ "${include_museum}" -eq 1 ]]; then
    expected_capture_bases+=(11-museum-far 12-museum-seated 13-museum-scaled-165 14-museum-alpha)
fi
if [[ "${include_bedroom}" -eq 1 ]]; then
    expected_capture_bases+=(
        15-bedroom-far 16-bedroom-visible-table-clean 17-bedroom-seated
        18-bedroom-alpha-proposal 19-bedroom-alpha-isolated
    )
fi
if ! python3 - "${STAGE_DIR}" "${expected_capture_bases[@]}" <<'PY'
import hashlib
import pathlib
import re
import sys

stage = pathlib.Path(sys.argv[1])
expected = sys.argv[2:]
errors = []
if not expected:
    errors.append("no room selected")
actual = {}
for p in sorted(stage.iterdir()):
    if p.suffix.lower() in (".jpg", ".png"):
        actual.setdefault(p.stem, []).append(p.name)
expected_names = []
for base in expected:
    matches = actual.get(base, [])
    if len(matches) != 1:
        errors.append(f"expected one capture for {base}, found {len(matches)}")
    else:
        expected_names.append(matches[0])
extra = sorted(set(actual) - set(expected))
if extra:
    errors.append(f"unexpected captures: {', '.join(extra)}")
manifest_lines = (stage / "SHA256SUMS").read_text(encoding="utf-8").splitlines()
seen_names = []
seen_hashes = []
for line in manifest_lines:
    m = re.match(r"^([0-9a-f]{64})  (.+)$", line)
    if not m:
        errors.append(f"malformed manifest line: {line!r}")
        continue
    digest, name = m.group(1), m.group(2)
    seen_names.append(name)
    seen_hashes.append(digest)
    path = stage / name
    if not path.is_file():
        errors.append(f"manifest references missing file {name}")
    elif hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        errors.append(f"hash mismatch for {name}")
if sorted(seen_names) != sorted(expected_names):
    errors.append(f"manifest names {sorted(seen_names)} != expected captures {sorted(expected_names)}")
if len(seen_names) != len(expected):
    errors.append(f"manifest has {len(seen_names)} entries, expected {len(expected)}")
if len(set(seen_hashes)) != len(seen_names):
    errors.append("capture hashes are not pairwise distinct")
for name in seen_names:
    if pathlib.Path(name).suffix.lower() not in (".jpg", ".png"):
        errors.append(f"manifest entry has invalid extension: {name}")
if errors:
    print("; ".join(errors), file=sys.stderr)
    raise SystemExit(1)
PY
then
    log "ERROR: capture manifest verification failed for rooms=${ROOMS_SPEC}"
    exit 1
fi
if ! python3 "${ROOT}/scripts/tests/validate-capture-manifest.py" --stage-dir "${STAGE_DIR}" --repo-dir "${OUT_DIR}" "${LOG_FILE}" "${expected_capture_bases[@]}"; then
    log "ERROR: capture manifest verification failed for rooms=${ROOMS_SPEC} (journal linkage)"
    exit 1
fi
while IFS= read -r line; do
    log "  ${line}"
done < "${STAGE_DIR}/SHA256SUMS"
log ""
log "=== Walkthrough complete ==="

validate_journal() {
    python3 - "${LOG_FILE}" "${HOME}" "${ROOT}" <<'PY'
import os
import re
import socket
import sys

path = sys.argv[1]
home = sys.argv[2]
root = sys.argv[3]
text = open(path, encoding="utf-8").read()
if not text.strip():
    print("journal is empty", file=sys.stderr)
    raise SystemExit(1)
errors = []
if re.search(r"/(?:Users|Volumes|home|private|tmp|var/folders)/", text):
    errors.append("absolute personal/temporary path")
if home and home in text:
    errors.append("home path")
if root and root in text:
    errors.append("repository absolute path")
if re.search(r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b", text):
    errors.append("email address")
if re.search(r"\b(?:[A-Za-z0-9-]+\.)+(?:example\.org|org|com|net|io|dev|local)\b", text):
    errors.append("hostname/domain")
if re.search(r"\b(?:\d{1,3}\.){3}\d{1,3}(?::\d+)?\b", text):
    errors.append("IPv4 endpoint")
if re.search(r"(?<![\w:/.-])(?:[A-Za-z0-9_.-]+/)+[A-Za-z0-9_.-]+\.(?:apk|json|log|jpg|jpeg|png|txt|kt|sh)\b", text):
    errors.append("relative path leak")
for host in {socket.gethostname(), socket.gethostname().split(".")[0]}:
    if len(host) >= 3 and re.search(r"(?<![A-Za-z0-9])" + re.escape(host) + r"(?![A-Za-z0-9])", text, re.I):
        errors.append("hostname")
if re.search(r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b", text):
    errors.append("raw UUID anchor identifier")
if re.search(r"\bPICO-(?:MESH|PLANE)-[A-Za-z0-9-]+\b", text):
    errors.append("raw simulated surface identifier")
if re.search(r"\b(?:ctx|task|msg|run)_[0-9a-fA-F]{6,}\b", text):
    errors.append("orchestration identifier")
if errors:
    print("journal sanitization failed: " + ", ".join(errors), file=sys.stderr)
    raise SystemExit(1)
PY
    python3 "${ROOT}/scripts/tests/validate-journal.py" "${LOG_FILE}" "${HOME}" "${ROOT}"
}
validate_journal || { log "ERROR: final journal sanitization verification failed"; exit 1; }

publish_managed_outputs() {
    local run_dir="${OUT_DIR}/runs/${RUN_ID}"
    local suffix=1
    while [[ -e "${run_dir}" ]]; do
        run_dir="${OUT_DIR}/runs/${RUN_ID}-${suffix}"
        suffix=$((suffix + 1))
    done
    local publish_tmp="${OUT_DIR}/.publish-tmp.$$"
    rm -rf "${publish_tmp}"
    mkdir -p "${publish_tmp}" || { log "ERROR: cannot prepare publish staging"; return 1; }
    local f
    for f in "${STAGE_DIR}"/*.jpg "${STAGE_DIR}"/*.png "${STAGE_DIR}/SHA256SUMS" "${STAGE_DIR}/judge-walkthrough.log"; do
        [[ -f "${f}" ]] || continue
        cp "${f}" "${publish_tmp}/" || { rm -rf "${publish_tmp}"; log "ERROR: copy to publish staging failed"; return 1; }
    done
    mkdir -p "${OUT_DIR}/runs" || { rm -rf "${publish_tmp}"; return 1; }
    mv "${publish_tmp}" "${run_dir}" || { rm -rf "${publish_tmp}"; log "ERROR: cannot move run archive into place"; return 1; }
    if [[ "${ROOMS_SPEC:-}" != "livingroom,museum,bedroom" ]]; then
        # Partial route: never touch the documented root or its 19-view manifest.
        PUBLISHED_RUN_DIR="${run_dir}"
        return 0
    fi
    # Full route: stage root copies first, then replace only managed files in OUT_DIR.
    local root_tmp="${OUT_DIR}/.root-publish.$$"
    rm -rf "${root_tmp}"
    mkdir -p "${root_tmp}" || { log "ERROR: cannot prepare root publish staging"; return 1; }
    for f in "${run_dir}"/*; do
        cp "${f}" "${root_tmp}/" || { rm -rf "${root_tmp}"; log "ERROR: copy to root staging failed"; return 1; }
    done
    local base old
    for base in "${KNOWN_CAPTURE_BASES[@]}"; do
        old="${OUT_DIR}/${base}.jpg"
        [[ -f "${old}" ]] && rm -f "${old}"
        old="${OUT_DIR}/${base}.png"
        [[ -f "${old}" ]] && rm -f "${old}"
    done
    rm -f "${OUT_DIR}/SHA256SUMS" "${OUT_DIR}/judge-walkthrough.log"
    for f in "${root_tmp}"/*; do
        mv "${f}" "${OUT_DIR}/" || { rm -rf "${root_tmp}"; log "ERROR: moving root output failed"; return 1; }
    done
    rmdir "${root_tmp}" 2>/dev/null || rm -rf "${root_tmp}"
    PUBLISHED_RUN_DIR="${run_dir}"
}

publish_managed_outputs || exit 1
if git_root_check="$(git -C "${OUT_DIR}" rev-parse --show-toplevel 2>/dev/null)"; then
    abs_run_dir="$(cd "${PUBLISHED_RUN_DIR}" && pwd)" || { log "ERROR: cannot resolve archive path ${PUBLISHED_RUN_DIR}"; exit 1; }
    if ! git -C "${git_root_check}" add -f -- "${abs_run_dir}" >/dev/null 2>&1; then
        log "ERROR: cannot index the new archive ${PUBLISHED_RUN_DIR}"
        exit 1
    fi
    if ! python3 "${ROOT}/scripts/tests/validate-capture-manifest.py" \
        --stage-dir "${PUBLISHED_RUN_DIR}" --repo-dir "${OUT_DIR}" \
        "${PUBLISHED_RUN_DIR}/judge-walkthrough.log" "${expected_capture_bases[@]}"; then
        log "ERROR: post-publish archive index validation failed"
        exit 1
    fi
fi
printf 'Published run: %s\n' "${PUBLISHED_RUN_DIR}"
