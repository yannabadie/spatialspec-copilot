#!/usr/bin/env bash
set -euo pipefail

# Deterministic SpatialSpec Copilot demo choreography driver (ORBITAL-DOCK-M4).
# Replays the full 8-step spatial inspection sequence via ACTION_SPATIAL_COMMAND broadcasts
# with zero hardcoded user paths, configurable ADB_SERIAL, and scalable pacing (PAUSE_SCALE).

PACKAGE_NAME="com.yannabadie.spatialspeccopilot"
LAUNCH_ACTIVITY="${PACKAGE_NAME}/.platform.LaunchActivity"
ACTION_SPATIAL_COMMAND="${PACKAGE_NAME}.ACTION_SPATIAL_COMMAND"

ADB_SERIAL="${ADB_SERIAL:-}"
PAUSE_SCALE="${PAUSE_SCALE:-1.0}"
HOLD_SIGNOFF=0
AUTO_LAUNCH=1

usage() {
    cat <<'EOF'
Usage: scripts/capture_demo_choreography.sh [options]

Options:
  --hold-signoff         Stop after Step 7 (Export Sign-Off) with the emerald
                         confirmation card held on screen for still capture.
  --pause-scale <float>  Multiply all step pauses by <float> (default: 1.0;
                         use e.g. 0.35 for a fast smoke pass).
  --serial <id>          Target specific ADB device serial (overrides ADB_SERIAL).
  --no-launch            Do not auto-launch LaunchActivity if the app is stopped.
  -h, --help             Show this help message.

Environment variables:
  ADB_SERIAL             Optional ADB serial (e.g. emulator-5554).
  PAUSE_SCALE            Optional pause multiplier (default: 1.0).
  ADB_BIN                Optional explicit path to adb binary.
EOF
}

while [[ $# -gt 0 ]]; do
    case "$1" in
        --hold-signoff)
            HOLD_SIGNOFF=1
            shift
            ;;
        --pause-scale)
            [[ $# -ge 2 ]] || { echo "ERROR: --pause-scale requires a numeric argument" >&2; exit 2; }
            PAUSE_SCALE="$2"
            shift 2
            ;;
        --serial)
            [[ $# -ge 2 ]] || { echo "ERROR: --serial requires a device serial" >&2; exit 2; }
            ADB_SERIAL="$2"
            shift 2
            ;;
        --no-launch)
            AUTO_LAUNCH=0
            shift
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

resolve_adb() {
    if [[ -n "${ADB_BIN:-}" && -x "${ADB_BIN}" ]]; then
        printf '%s\n' "${ADB_BIN}"
    elif command -v adb >/dev/null 2>&1; then
        command -v adb
    elif [[ -n "${ANDROID_HOME:-}" && -x "${ANDROID_HOME}/platform-tools/adb" ]]; then
        printf '%s\n' "${ANDROID_HOME}/platform-tools/adb"
    elif [[ -n "${ANDROID_SDK_ROOT:-}" && -x "${ANDROID_SDK_ROOT}/platform-tools/adb" ]]; then
        printf '%s\n' "${ANDROID_SDK_ROOT}/platform-tools/adb"
    elif [[ -x "${HOME}/Library/Android/sdk/platform-tools/adb" ]]; then
        printf '%s\n' "${HOME}/Library/Android/sdk/platform-tools/adb"
    elif [[ -x "${HOME}/Android/Sdk/platform-tools/adb" ]]; then
        printf '%s\n' "${HOME}/Android/Sdk/platform-tools/adb"
    else
        echo "ERROR: adb not found. Add platform-tools to PATH or set ANDROID_HOME/ADB_BIN." >&2
        exit 1
    fi
}

ADB_EXEC="$(resolve_adb)"
ADB_ARGS=()
if [[ -n "${ADB_SERIAL}" ]]; then
    ADB_ARGS+=(-s "${ADB_SERIAL}")
fi

adb_cmd() {
    "${ADB_EXEC}" "${ADB_ARGS[@]}" "$@"
}

pause_step() {
    local base_seconds="$1"
    local scaled
    scaled="$(LC_ALL=C awk -v b="${base_seconds}" -v s="${PAUSE_SCALE}" 'BEGIN { v = b * s; if (v < 0.10) v = 0.10; printf "%.2f", v }')"
    sleep "${scaled}"
}

send_spatial_cmd() {
    adb_cmd shell am broadcast -a "${ACTION_SPATIAL_COMMAND}" "$@" >/dev/null
}

verify_device_ready() {
    local state
    state="$(adb_cmd get-state 2>/dev/null || true)"
    if [[ "${state}" != "device" ]]; then
        echo "ERROR: Target ADB device is not online (state='${state:-none}', serial='${ADB_SERIAL:-default}')." >&2
        exit 1
    fi
}

ensure_app_running() {
    if [[ "${AUTO_LAUNCH}" -eq 0 ]]; then
        return 0
    fi
    local pid
    pid="$(adb_cmd shell pidof "${PACKAGE_NAME}" 2>/dev/null | tr -d '\r' || true)"
    if [[ -z "${pid}" ]]; then
        echo "[0/8] Launching ${LAUNCH_ACTIVITY}..."
        adb_cmd shell am start -W -n "${LAUNCH_ACTIVITY}" >/dev/null
        pause_step 4.0
    fi
}

echo "=== SpatialSpec Copilot · Demo Choreography ==="
echo "ADB=${ADB_EXEC} SERIAL=${ADB_SERIAL:-auto} PAUSE_SCALE=${PAUSE_SCALE} HOLD_SIGNOFF=${HOLD_SIGNOFF}"

verify_device_ready
ensure_app_running

echo "[1/8] Spatial onboarding (< 10s quick-start guide -> dismiss to nominal)"
send_spatial_cmd --es cmd RESET
pause_step 1.0
send_spatial_cmd --es onboarding show
pause_step 5.0
send_spatial_cmd --es onboarding dismiss
pause_step 2.0

echo "[2/8] Part inspection: M4-AVN-210 -> M4-OPT-402"
send_spatial_cmd --es cmd SELECT_PART --es part M4-AVN-210
pause_step 3.5
send_spatial_cmd --es cmd SELECT_PART --es part M4-OPT-402
pause_step 3.5
send_spatial_cmd --es cmd SELECT_PART --es part M4-AVN-210
pause_step 1.0

echo "[3/8] Explode 0% -> 75% + clearance envelopes + 3D caliper pins (-10.5 / -20.0 mm, Rev A)"
send_spatial_cmd --es cmd SET_EXPLODE --ef value 0.25
pause_step 0.8
send_spatial_cmd --es cmd SET_EXPLODE --ef value 0.50
pause_step 0.8
send_spatial_cmd --es cmd SET_EXPLODE --ef value 0.75
pause_step 1.4
send_spatial_cmd --es cmd SET_CLEARANCE --ef value 1.0
pause_step 2.5
send_spatial_cmd --es cmd SET_PINS --ef value 1.0
pause_step 3.5
send_spatial_cmd --es cmd SET_YAW --ef value -28.0
pause_step 3.0

echo "[4/8] Interactive laser cross-section cut along X axis"
send_spatial_cmd --es cmd SET_EXPLODE --ef value 0.25
pause_step 1.2
send_spatial_cmd --es cmd SET_SECTION --es axis X --ef value 0.50
pause_step 3.5
send_spatial_cmd --es cmd SET_SECTION_DEPTH --ef value 0.38
pause_step 1.5
send_spatial_cmd --es cmd SET_SECTION_DEPTH --ef value 0.58
pause_step 1.5
send_spatial_cmd --es cmd SET_SECTION_DEPTH --ef value 0.50
pause_step 2.0

echo "[5/8] Switch Rev A -> Rev B mitigated emerald (+4.5 mm / +4.5 mm, 5/5 PASS)"
send_spatial_cmd --es cmd SECTION_OFF
pause_step 1.0
send_spatial_cmd --es cmd SET_EXPLODE --ef value 0.35
pause_step 1.0
send_spatial_cmd --es cmd SET_YAW --ef value -18.0
pause_step 1.0
send_spatial_cmd --es cmd SET_VARIANT --es variant REV_B
pause_step 5.0

echo "[6/8] Anchor assembly on calibrated horizontal surface (surface=snap)"
send_spatial_cmd --es surface snap
pause_step 4.5

echo "[7/8] Export Engineering Sign-Off Brief (JSON + emerald confirmation card + ECS SFX)"
send_spatial_cmd --es cmd export_signoff
pause_step 6.0

if [[ "${HOLD_SIGNOFF}" -eq 1 ]]; then
    echo "[8/8] Holding on Rev B + Surface Lock + Engineering Sign-Off Brief (--hold-signoff)."
    echo "      Inspect JSON: adb ${ADB_SERIAL:+-s ${ADB_SERIAL} }shell run-as ${PACKAGE_NAME} cat files/signoff_orbital_dock_m4.json"
    echo "      Reset later:  adb ${ADB_SERIAL:+-s ${ADB_SERIAL} }shell am broadcast -a ${ACTION_SPATIAL_COMMAND} --es cmd RESET"
    exit 0
fi

echo "[8/8] Dismiss sign-off card and return cleanly to nominal docked stage"
send_spatial_cmd --es signoff dismiss
pause_step 1.5
send_spatial_cmd --es cmd RESET
pause_step 2.5

echo "=== Choreography complete (8/8 steps) ==="
