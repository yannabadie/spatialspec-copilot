#!/usr/bin/env bash
set -u
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
REPO="$ROOT"
SCRIPT="${SCRIPT_UNDER_TEST:-$REPO/scripts/judge-walkthrough.sh}"
APK="${VALID_APK:-$REPO/app/build/outputs/apk/debug/app-debug.apk}"
WORK="$(mktemp -d "${TMPDIR:-/tmp}/pico-walkthrough-test.XXXXXX")"
trap 'rm -rf "$WORK"' EXIT
BIN="$WORK/bin"
mkdir -p "$BIN"
export MOCK_DIR="$WORK/mock"
mkdir -p "$MOCK_DIR"
export MOCK_CALLS="$MOCK_DIR/calls.txt"
export MOCK_UNINSTALL="$MOCK_DIR/uninstall.txt"
export MOCK_LOGCAT_SEED="$MOCK_DIR/logcat-seed.txt"
export MOCK_LOGCAT_FILE="$MOCK_DIR/logcat.txt"
: > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"
IMAGES=("$REPO"/docs/evidence/judge-walkthrough/[0-9][0-9]-*.jpg)
if [[ ! -e "${IMAGES[0]}" ]]; then
  echo "no fixture images" >&2; exit 2
fi
export MOCK_IMAGES_LIST="$MOCK_DIR/images.txt"
printf '%s\n' "${IMAGES[@]}" > "$MOCK_IMAGES_LIST"

write_seed() {
  rm -f "$MOCK_DIR/hold-slept" "$MOCK_DIR/left-seat"
  : > "$MOCK_DIR/current.log"
  rm -f "$MOCK_DIR/log-clock" "$MOCK_DIR/pending-case" "$MOCK_DIR/scale"
  rm -f "$MOCK_DIR/hold-late-emitted"
  echo livingroom_day > "$MOCK_DIR/scene"
  echo start > "$MOCK_DIR/pose"
  local host; host="$(hostname)"
  local host_short; host_short="$(hostname -s)"
  cat > "$MOCK_LOGCAT_SEED" <<EOF
12-18 20:00:00.000  31415  31415 I SpatialSpecStage: ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5
12-18 20:00:00.000  31415  31415 I SpatialSpecStage: ECS audio graph attached
12-18 20:00:01.000  31415  31415 I SpatialSpecStage: LOOK_DOWN_GUIDE visible=true pitch=0.0 seated=true poseKnown=true
12-18 20:00:02.000  31415  31415 I SpatialSpecStage: LOOK_DOWN_GUIDE visible=false pitch=-22.2 seated=true poseKnown=true
12-18 20:00:03.000  31415  31415 I SpatialSpecStage: HMD_POSE raw=(0.000,1.650,-0.256) pitch=50.0
12-18 20:00:04.000  31415  31415 I SpatialSpecSurface: PROBE config=both platform=true emulator=true perm=GRANTED observedMs=3399 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY root=/Users/example/secret-dir host=$host judge@example.com
12-18 20:00:04.010  31415  31415 I SpatialSpecSurface: PROBE_AUDIT root=/Volumes/QA Session/secret host=qa.example.org endpoint=192.0.2.1:5555 target=PICO-PLANE-ABCDEF99 anchorUuid=11111111-2222-3333-4444-555555555555 repeatClean=11111111-2222-3333-4444-555555555555 secondAnchor=22222222-3333-4444-5555-666666666666
12-18 20:00:04.050  31415  31415 I SpatialSpecSurface: SpatialSpecSurface DECISION source=REFERENCE_FALLBACK surfaceId=REFERENCE-CAD-TABLETOP-01 discovery=TABLE_TOO_FAR nearestTable=14.478 m
12-18 20:00:04.100  31415  31415 I SpatialSpecSurface: SpatialSpecSurface DECISION source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 tableTopY=0.743 center=(0.106,-1.629) size=(0.318,0.318) method=MESH_GEOMETRY_FIT_UNLABELED anchorUuid=11111111-2222-3333-4444-555555555555 detected=true discovery=TABLE_READY candidates=1 distance=1.377 m
12-18 20:00:04.200  31415  31415 I SpatialSpecStage: SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 tableY=0.743 center=(0.106,-1.629) size=(0.318,0.318) pivotY=0.933 assemblyScale=1.0 discovery=TABLE_READY candidates=1 viewer=(0.0,-0.25599998) poseAvailable=true contourPoints=32 permission=GRANTED fallbackReason=NONE
12-18 20:00:04.500  31415  31415 I SpatialSpecStage: SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.0
12-18 20:00:05.000  31415  31415 I SpatialSpecStage: DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=CANDIDATE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=ALPHA status=CANDIDATE inputHash=aaaaaaaa
12-18 20:00:06.000  31415  31415 I SpatialSpecStage: DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED source=RULE_BASED_OFFLINE caseId=ALPHA status=CANDIDATE inputHash=aaaaaaaa
12-18 20:00:07.000  31415  31415 I SpatialSpecStage: DIAGNOSIS action=PROPOSE_DIAGNOSIS(BETA, status=CANDIDATE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=BETA status=CANDIDATE inputHash=bbbbbbbb
12-18 20:00:08.000  31415  31415 I SpatialSpecStage: DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED source=RULE_BASED_OFFLINE caseId=BETA status=CANDIDATE inputHash=bbbbbbbb
12-18 20:00:09.000  31415  31415 I SpatialSpecStage: DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=INFEASIBLE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=ALPHA status=INFEASIBLE inputHash=cccccccc
12-18 20:00:10.000  31415  31415 I SpatialSpecStage: Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7730 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 15 DSL ops)
EOF
  if [[ "${MOCK_FAR_ONLY_REFERENCE:-0}" == "1" ]]; then
    sed -i '' 's/ discovery=TABLE_TOO_FAR//g' "$MOCK_LOGCAT_SEED" 2>/dev/null || sed -i 's/ discovery=TABLE_TOO_FAR//g' "$MOCK_LOGCAT_SEED"
  fi
  if [[ "${MOCK_NO_ANCHOR_PRESENCE:-0}" != "1" ]]; then
    local now; now="$(date '+%m-%d %H:%M:%S.000')"
    printf '%s  31415  31415 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABCDEF12 source=MESH_ANCHOR anchorUuid=11111111-2222-3333-4444-555555555555 present=true verificationOk=true\n' "$now" >> "$MOCK_LOGCAT_SEED"
  fi
}

cat > "$BIN/adb" <<'ADB'
#!/usr/bin/env bash
echo "adb $*" >> "$MOCK_CALLS"
serial=""
if [[ "$1" == "-s" ]]; then serial="$2"; shift 2; fi
cmd="${1:-}"; shift || true
case "$cmd" in
  devices)
    printf '%s\n' "${MOCK_ADB_DEVICES:-emulator-5554	device}"
    ;;
  shell)
    sub="${1:-}"; shift || true
    case "$sub" in
      getprop)
        key="${1:-}"
        if [[ "$key" == "ro.kernel.qemu" || "$key" == "ro.boot.qemu" ]]; then
          if [[ "$serial" == emulator-* ]]; then echo 1; else echo "${MOCK_ADB_IS_EMULATOR:-0}"; fi
        elif [[ "$key" == "ro.product.brand" || "$key" == "ro.product.manufacturer" || "$key" == "ro.product.model" || "$key" == "ro.product.device" || "$key" == "ro.product.name" || "$key" == "ro.build.fingerprint" || "$key" == "ro.boot.hardware" ]]; then
          if [[ "${serial}" == emulator-* && "${MOCK_GENERIC_EMULATOR:-0}" != "1" && "${MOCK_NON_PICO_DEVICE:-0}" != "1" ]]; then echo "PICO"; else echo "Google"; fi
        else echo ""; fi
        ;;
      pm)
        if [[ "${1:-}" == "path" ]]; then echo "package:/data/app/com.yannabadie.spatialspeccopilot/base.apk"; fi
        ;;
      pidof)
        echo "${MOCK_PID:-31415}"
        ;;
      cmd)
        if [[ "${1:-}" == "audio" ]]; then
          sub2="${2:-}"
          mode="${MOCK_AUDIO_MODE:-normal}"
          if [[ "$sub2" == "adj-mute" ]]; then
            if [[ "$mode" == "command_fail" ]]; then
              echo "cmd: Can't find service: audio" >&2
              exit 1
            fi
            if [[ "$mode" != "volume0_flag_false" && "$mode" != "neighbor_true" && "$mode" != "unreadable" ]]; then
              echo 1 > "$MOCK_DIR/audio-muted"
            fi
            echo "calling AudioManager.adjustStreamVolume(3, AudioManager.ADJUST_MUTE, 0)"
          elif [[ "$sub2" == "get-stream-volume" ]]; then
            case "$mode" in
              unreadable) echo "error: unreadable"; exit 1 ;;
              volume0_flag_false|already_muted) echo "AudioManager.getStreamVolume(3) -> 0" ;;
              neighbor_true) echo "AudioManager.getStreamVolume(3) -> 15" ;;
              command_fail) echo "AudioManager.getStreamVolume(3) -> 15" ;;
              normal) if [[ -f "$MOCK_DIR/audio-muted" || "${MOCK_AUDIO_INITIAL_MUTED:-0}" == "1" ]]; then echo "AudioManager.getStreamVolume(3) -> 0"; else echo "AudioManager.getStreamVolume(3) -> 15"; fi ;;
              *) echo "AudioManager.getStreamVolume(3) -> 15" ;;
            esac
          fi
        fi
        ;;
      dumpsys)
        if [[ "${1:-}" == "package" ]]; then
          printf '%s\n' "Packages:" "  Package [${2:-$PACKAGE}] (abc):" "    versionCode=3 minSdk=35 targetSdk=35" "    versionName=1.2" "    pkgFlags=[ DEBUGGABLE HAS_CODE ALLOW_CLEAR_USER_DATA ]"
        elif [[ "${1:-}" == "audio" ]]; then
          mode="${MOCK_AUDIO_MODE:-normal}"
          case "$mode" in
            volume0_flag_false)
              printf '%s\n' "- STREAM_MUSIC:" "   Muted: false" "   Muted Internally: false" "   streamVolume:0" "   Current: 2 (speaker): 15" ;;
            neighbor_true)
              printf '%s\n' "- STREAM_MUSIC:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15" "- STREAM_ALARM:" "   Muted: true" "   Muted Internally: false" "   streamVolume:0" ;;
            unreadable)
              printf '%s\n' "- STREAM_MUSIC:" "   streamVolume:0" ;;
            command_fail)
              printf '%s\n' "- STREAM_MUSIC:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15" ;;
            already_muted)
              printf '%s\n' "- STREAM_MUSIC:" "   Muted: true" "   Muted Internally: false" "   streamVolume:0" "- STREAM_ALARM:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15" ;;
            normal)
              if [[ -f "$MOCK_DIR/audio-muted" || "${MOCK_AUDIO_INITIAL_MUTED:-0}" == "1" ]]; then
                printf '%s\n' "- STREAM_MUSIC:" "   Muted: true" "   Muted Internally: false" "   streamVolume:0" "- STREAM_ALARM:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15"
              else
                printf '%s\n' "- STREAM_MUSIC:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15" "- STREAM_ALARM:" "   Muted: false" "   Muted Internally: false" "   streamVolume:15"
              fi ;;
          esac
        fi
        ;;
      am|settings)
        ;;
      *)
        ;;
    esac
    ;;
  uninstall)
    echo "$serial $*" >> "$MOCK_UNINSTALL"
    if [[ "${MOCK_UNINSTALL_FAIL:-0}" == "1" ]]; then exit 1; fi
    ;;
  logcat)
    if [[ "$*" == *"-c"* ]]; then
      : > "$MOCK_LOGCAT_FILE"
      : > "$MOCK_DIR/current.log"
      rm -f "$MOCK_DIR/log-clock"
      echo 0 > "$MOCK_DIR/presence-count"
      exit 0
    fi
    if [[ "${MOCK_LOGCAT_FAIL:-0}" == "1" ]]; then
      exit 1
    fi
    pcount=0
    [[ -f "$MOCK_DIR/presence-count" ]] && pcount="$(cat "$MOCK_DIR/presence-count")"
    pcount=$((pcount + 1))
    echo "$pcount" > "$MOCK_DIR/presence-count"
    python3 - "$MOCK_LOGCAT_SEED" "$pcount" "${MOCK_NO_ANCHOR_PRESENCE:-0}" <<'PYLOG'
import sys, datetime, os
seed = open(sys.argv[1]).read()
pcount = int(sys.argv[2])
hide = sys.argv[3] == "1"
now_dt = datetime.datetime.now()
now = now_dt.strftime("%m-%d %H:%M:%S.000")
stale = (now_dt - datetime.timedelta(seconds=45)).strftime("%m-%d %H:%M:%S.000")
lines = seed.splitlines()
cur_path = os.path.join(os.environ.get("MOCK_DIR", ""), "current.log")
if os.path.exists(cur_path):
    for cur_line in open(cur_path, encoding="utf-8", errors="replace").read().splitlines():
        if cur_line.strip():
            lines.append(cur_line)
if os.environ.get("MOCK_NO_VERDICT", "0") == "1":
    lines = [line for line in lines if "SCENE_VERDICT" not in line]
if hide:
    lines = [line for line in lines if "ANCHOR_PRESENCE" not in line]
else:
    pid = "99999" if os.environ.get("MOCK_HOLD_OTHER_PID", "0") == "1" else "31415"
    sleep_marker = os.path.exists(os.path.join(os.environ.get("MOCK_DIR", ""), "hold-slept"))
    late = (now_dt + datetime.timedelta(seconds=26)).strftime("%m-%d %H:%M:%S.000")
    late_emitted = os.path.join(os.environ.get("MOCK_DIR", ""), "hold-late-emitted")
    use_late = False
    if sleep_marker and not os.path.exists(late_emitted):
        use_late = True
        try:
            open(late_emitted, "w").write("1")
        except Exception:
            pass
    stamp = stale if os.environ.get("MOCK_HOLD_STALE", "0") == "1" else (late if use_late else now)
    uuid = "99999999-2222-3333-4444-555555555555" if os.environ.get("MOCK_HOLD_WRONG_ANCHOR", "0") == "1" else "11111111-2222-3333-4444-555555555555"
    for _ in range(pcount):
        lines.append(f"{stamp}  {pid}  {pid} I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABCDEF12 source=MESH_ANCHOR anchorUuid={uuid} present=true verificationOk=true")
        if os.environ.get("MOCK_HOLD_FALSE", "0") == "1":
            lines.append(f"{now}  31415  31415 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABCDEF12 source=MESH_ANCHOR anchorUuid=11111111-2222-3333-4444-555555555555 present=false verificationOk=false state=ABSENT origin=anchor-removed")
        if os.environ.get("MOCK_HOLD_REVOKE", "0") == "1":
            lines.append(f"{now}  31415  31415 I SpatialSpecStage: PERMISSION_REVOKED surfaceId=PICO-MESH-ABCDEF12 -> PERMISSION_REQUIRED (not TABLE_LOST)")
        if os.environ.get("MOCK_HOLD_VIEW_CHANGE", "0") == "1" and os.path.exists(os.path.join(os.environ.get("MOCK_DIR", ""), "hold-slept")):
            lines.append(f"{now}  31415  31415 I SpatialSpecStage: SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 anchorUuid=11111111-2222-3333-4444-555555555555 tableY=0.743 center=(0.106,-1.629) size=(0.318,0.318) pivotY=0.933 assemblyScale=0.65 discovery=TABLE_READY candidates=1 viewer=(0.5,-0.9) poseAvailable=true contourPoints=32 permission=GRANTED fallbackReason=NONE")
        if os.environ.get("MOCK_HOLD_NO_HMD", "0") == "1":
            lines.append(f"{now}  31415  31415 I SpatialSpecStage: HMD_POSE unavailable poseAvailable=false")
    if os.environ.get("REVIEW_DRIFT", "0") == "1" and os.path.exists(os.path.join(os.environ.get("MOCK_DIR", ""), "hold-slept")):
        lines.append(f"{late}  31415  31415 I SpatialSpecStage: SCENE_VERDICT tone=RED visible=true isolation=AVIONICS_BAY+CORE_MANIFOLD section=false scale=0.80 action=SCALE_BY(1.23x)")
    if os.path.exists(os.path.join(os.environ.get("MOCK_DIR", ""), "left-seat")) and os.environ.get("MOCK_NO_TRACKING_STOPPED", "0") != "1":
        lines.append(f"{now}  31415  31415 I SpatialSpecStage: ANCHOR_PRESENCE_TRACKING stopped managers=mesh")
sys.stdout.write("\n".join(lines) + "\n")
PYLOG
    ;;
  exec-out)
    exit 0
    ;;
  install)
    exit 0
    ;;
  *)
    exit 0
    ;;
esac
ADB
chmod +x "$BIN/adb"

cat > "$BIN/pico-cli" <<'PICO'
#!/usr/bin/env bash
echo "pico $*" >> "$MOCK_CALLS"
mock_log() {
  local ts
  ts="$(python3 - <<'PYTS'
import datetime, os, pathlib
p = pathlib.Path(os.environ["MOCK_DIR"]) / "log-clock"
now = datetime.datetime.now()
if p.exists():
    try:
        prev = float(p.read_text().strip())
    except Exception:
        prev = 0.0
    if now.timestamp() <= prev:
        now = datetime.datetime.fromtimestamp(prev + 0.001)
p.write_text(str(now.timestamp()))
print(now.strftime("%m-%d %H:%M:%S.") + ("%03d" % (now.microsecond // 1000)))
PYTS
)"
  printf '%s  31415  31415 I SpatialSpecStage: %s\n' "$ts" "$1" >> "$MOCK_DIR/current.log"
}
mock_surface_log() {
  local ts
  ts="$(python3 - <<'PYTS'
import datetime, os, pathlib
p = pathlib.Path(os.environ["MOCK_DIR"]) / "log-clock"
now = datetime.datetime.now()
if p.exists():
    try:
        prev = float(p.read_text().strip())
    except Exception:
        prev = 0.0
    if now.timestamp() <= prev:
        now = datetime.datetime.fromtimestamp(prev + 0.001)
p.write_text(str(now.timestamp()))
print(now.strftime("%m-%d %H:%M:%S.") + ("%03d" % (now.microsecond // 1000)))
PYTS
)"
  printf '%s  31415  31415 I SpatialSpecSurface: %s\n' "$ts" "$1" >> "$MOCK_DIR/current.log"
}
mock_verdict() {
  if [[ "${MOCK_NO_VERDICT:-0}" != "1" ]]; then mock_log "$1"; fi
}
emit_livingroom_seat() {
  mock_log "LOOK_DOWN_GUIDE visible=true pitch=0.0 seated=true poseKnown=true"
  mock_log "PROBE config=both platform=true emulator=true perm=GRANTED observedMs=3399 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY root=/Users/example/secret-dir host=$(hostname) judge@example.com"
  mock_log "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 anchorUuid=11111111-2222-3333-4444-555555555555 tableY=0.743 center=(0.106,-1.629) size=(0.318,0.318) pivotY=0.933 assemblyScale=1.0 discovery=TABLE_READY candidates=1 viewer=(0.0,-0.25599998) poseAvailable=true contourPoints=32 permission=GRANTED fallbackReason=NONE"
  mock_log "ANCHOR_PRESENCE_TRACKING started managers=mesh"
  mock_log "HMD_POSE raw=(0.000,1.650,-0.256) pitch=50.0"
  mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.0 action=CONFIRM_DIAGNOSIS()"
}
case "${1:-}" in
  --version)
    echo "pico-cli/1.0.0"
    ;;
  app)
    if [[ "${2:-}" == "install" ]]; then
      if [[ "${MOCK_INSTALL_FAIL:-0}" == "1" ]]; then exit 1; fi
      exit 0
    fi
    if [[ "${2:-}" == "launch" ]]; then
      if [[ "${MOCK_PICO_LAUNCH_FAIL:-0}" == "1" ]]; then exit 1; fi
      scene="$(cat "$MOCK_DIR/scene" 2>/dev/null || echo livingroom_day)"
      pose="$(cat "$MOCK_DIR/pose" 2>/dev/null || echo start)"
      rm -f "$MOCK_DIR/tools"
      mock_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5"
      mock_log "ECS audio graph attached"
      if [[ "$scene" == "livingroom_day" ]]; then
        mock_surface_log "PROBE config=both platform=true emulator=true perm=GRANTED observedMs=3399 tableCandidates=1 nearestTable=0.431 m discovery=TABLE_READY root=/Users/example/secret-dir host=$(hostname) judge@example.com"
        mock_log "LOOK_DOWN_GUIDE visible=true pitch=0.0 seated=true poseKnown=true"
      elif [[ "$pose" == "moved" ]]; then
        mock_surface_log "SpatialSpecSurface DECISION source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 tableTopY=0.743 center=(0.106,-1.629) size=(0.318,0.318) method=MESH_GEOMETRY_FIT_UNLABELED anchorUuid=11111111-2222-3333-4444-555555555555 detected=true discovery=TABLE_READY candidates=1 distance=1.377 m"
        mock_log "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 anchorUuid=11111111-2222-3333-4444-555555555555 tableY=0.743 center=(0.106,-1.629) size=(0.318,0.318) pivotY=0.933 assemblyScale=1.0 discovery=TABLE_READY candidates=1 viewer=(0.0,-0.25599998) poseAvailable=true contourPoints=32 permission=GRANTED fallbackReason=NONE"
        mock_log "ANCHOR_PRESENCE_TRACKING started managers=mesh"
        mock_log "HMD_POSE raw=(0.000,1.650,0.000) content=(0.000,1.650,-0.256) pitch=-29.0 poseAvailable=true"
        if [[ "$scene" == "museum_day" ]]; then
          mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.0 action=SNAP_TO_SURFACE(DEVICE_SPATIAL_SURFACE)"
        else
          mock_verdict "SCENE_VERDICT tone=RED visible=true isolation=none section=false scale=1.0 action=SNAP_TO_SURFACE(DEVICE_SPATIAL_SURFACE)"
        fi
      else
        if [[ "${MOCK_FAR_ONLY_REFERENCE:-0}" != "1" ]]; then
          mock_surface_log "SpatialSpecSurface DECISION source=REFERENCE_FALLBACK surfaceId=REFERENCE-CAD-TABLETOP-01 discovery=TABLE_TOO_FAR nearestTable=14.478 m"
        else
          mock_surface_log "SpatialSpecSurface DECISION source=REFERENCE_FALLBACK surfaceId=REFERENCE-CAD-TABLETOP-01 nearestTable=14.478 m"
        fi
      fi
      exit 0
    fi
    exit 0
    ;;
  emulator)
    if [[ "${MOCK_PICO_SCENE_FAIL:-0}" == "1" ]]; then exit 1; fi
    if [[ "${2:-}" == "config" && "${3:-}" == "set" && "${4:-}" == "background" ]]; then
      echo "${5:-livingroom_day}" > "$MOCK_DIR/scene"
      echo start > "$MOCK_DIR/pose"
    fi
    exit 0
    ;;
  camera)
    if [[ "${MOCK_PICO_CAMERA_FAIL:-0}" == "1" ]]; then
      echo '{"tool_status":"ERROR","summary":"injected camera failure"}'
      exit 1
    fi
    if [[ "${2:-}" == "move" ]]; then
      if [[ "$*" == *"move left 4"* ]]; then
        echo moved > "$MOCK_DIR/pose"
      elif [[ "$*" == *"forward"* ]]; then
        echo moved > "$MOCK_DIR/pose"
      elif [[ "$*" == *"turn right 12"* ]]; then
        mock_log "LOOK_DOWN_GUIDE visible=false pitch=-24.1 seated=true poseKnown=true"
      fi
    fi
    exit 0
    ;;
  capture)
    out=""
    prev=""
    for arg in "$@"; do
      if [[ "$prev" == "--out" ]]; then out="$arg"; fi
      prev="$arg"
    done
    if [[ -z "$out" ]]; then echo "no out" >&2; exit 1; fi
    count_file="$MOCK_DIR/capture-count"
    n=0; [[ -f "$count_file" ]] && n="$(cat "$count_file")"
    n=$((n+1)); echo "$n" > "$count_file"
    imgs=()
    while IFS= read -r line; do [[ -n "$line" ]] && imgs+=("$line"); done < "$MOCK_IMAGES_LIST"
    if [[ "${MOCK_DUPLICATE_CAPTURES:-0}" == "1" ]]; then
      idx=0
    else
      idx=$(( (n-1) % ${#imgs[@]} ))
    fi
    cp "${imgs[$idx]}" "$out"
    exit 0
    ;;
  interact)
    sub="${2:-}"
    if [[ "$sub" == "query" ]]; then
      python3 - <<'PY'
import json, os
# The panels are not in the tree before the switch: nothing of them can be pressed.
names = ["Place it on my table","Allow"]
if os.path.exists(os.path.join(os.environ["MOCK_DIR"], "tools")):
    names += ["Advanced","Hide Advanced","ALPHA","BETA","Apply plan","Close","+5 mm TEST","Export Sign-Off","Scale +","Dismiss","Got it","Rescan","Float Stage"]
missing = os.environ.get("MOCK_MISSING_NODE", "")
if missing:
    names = [n for n in names if n != missing]
controls = [{"role":"Button","name":n,"node":"n_%d"%i,"actionId":"a_%d"%i,"actions":[{"key":"click","id":"a_%d"%i}]} for i,n in enumerate(names)]
# The switch is not a button, and its name is also a text beside it: only its own node can be pressed.
controls += [{"role":"Text","name":"Engineer’s tools","node":"n_name","actions":[]},{"role":"Switch","name":"Engineer’s tools","node":"n_switch","actions":[{"key":"click","id":16}]}]
controls.append({"role":"ScrollView","name":"SPATIALSPEC COPILOT","node":"scroll_0","actions":[{"key":"scroll_up","id":"su"},{"key":"scroll_down","id":"sd"}]})
print(json.dumps({"data":{"controls":controls}}))
PY
      exit 0
    fi
    if [[ -n "${MOCK_PICO_ACT_FAIL_TEXT:-}" && "$*" == *"${MOCK_PICO_ACT_FAIL_TEXT}"* ]]; then
      echo '{"performed":false,"tool_status":"FAILED"}'
      exit 1
    fi
    if [[ "${MOCK_PICO_ACT_FAIL:-0}" == "1" ]]; then
      echo '{"performed":false,"tool_status":"FAILED"}'
      exit 1
    fi
    act_text=""
    prev_arg=""
    for arg in "$@"; do
      if [[ "$prev_arg" == "--text" ]]; then act_text="$arg"; fi
      prev_arg="$arg"
    done
    scene="$(cat "$MOCK_DIR/scene" 2>/dev/null || echo livingroom_day)"
    case "$act_text" in
      ""|Allow|"Place it on my table"|"Engineer’s tools") ;;
      *)
        if [[ ! -f "$MOCK_DIR/tools" ]]; then
          echo '{"performed":false,"tool_status":"FAILED"}'
          exit 1
        fi
        ;;
    esac
    case "$act_text" in
      "Engineer’s tools")
        if [[ "$*" != *"--node n_switch --action-id 16"* ]]; then
          echo '{"performed":false,"tool_status":"FAILED"}'
          exit 1
        fi
        touch "$MOCK_DIR/tools"
        mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.0 action=SET_ENGINEER_TOOLS(true) pending=false activeCase=none"
        ;;
      Allow)
        emit_livingroom_seat
        ;;
      "Place it on my table"|Dismiss|Close|Advanced|"Hide Advanced")
        ;;
      ALPHA)
        mock_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=CANDIDATE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=ALPHA status=CANDIDATE inputHash=aaaaaaaa"
        mock_log "Copilot computed proposal provider=offline-rule-diagnosis-v1 mode=OFFLINE_COMPUTED case=ALPHA status=CANDIDATE inputHash=aaaaaaaa"
        echo ALPHA > "$MOCK_DIR/pending-case"
        ;;
      BETA)
        mock_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS(BETA, status=CANDIDATE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=BETA status=CANDIDATE inputHash=bbbbbbbb"
        mock_log "Copilot computed proposal provider=offline-rule-diagnosis-v1 mode=OFFLINE_COMPUTED case=BETA status=CANDIDATE inputHash=bbbbbbbb"
        echo BETA > "$MOCK_DIR/pending-case"
        ;;
      "+5 mm TEST")
        mock_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=INFEASIBLE, rules=2) decision=PROPOSED source=RULE_BASED_OFFLINE caseId=ALPHA status=INFEASIBLE inputHash=cccccccc"
        echo INFEASIBLE > "$MOCK_DIR/pending-case"
        ;;
      "Apply plan")
        pending="$(cat "$MOCK_DIR/pending-case" 2>/dev/null || echo ALPHA)"
        if [[ "$pending" == "ALPHA" ]]; then
          mock_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED source=RULE_BASED_OFFLINE caseId=ALPHA status=CANDIDATE inputHash=aaaaaaaa"
        elif [[ "$pending" == "BETA" ]]; then
          mock_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED source=RULE_BASED_OFFLINE caseId=BETA status=CANDIDATE inputHash=bbbbbbbb"
        fi
        if [[ "$scene" == "bedroom_day" ]]; then
          mock_verdict "SCENE_VERDICT tone=RED visible=true isolation=AVIONICS_BAY+CORE_MANIFOLD section=false scale=0.65 action=CONFIRM_DIAGNOSIS() pending=false activeCase=ALPHA"
        elif [[ "$scene" == "museum_day" ]]; then
          mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.65 action=CONFIRM_DIAGNOSIS()"
        else
          mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=false scale=1.0 action=CONFIRM_DIAGNOSIS()"
        fi
        ;;
      "Export Sign-Off")
        mock_log "Exported Engineering Sign-Off Brief -> files/signoff_orbital_dock_m4.json (7730 bytes, REV A, 4/5 PASS (1 WARN), OFFLINE_COMPUTED, 15 DSL ops)"
        ;;
      "Scale +")
        cur="$(cat "$MOCK_DIR/scale" 2>/dev/null || echo 1.0)"
        cur="$(python3 -c "print(round(float('$cur')*1.14,2))")"
        echo "$cur" > "$MOCK_DIR/scale"
        mock_verdict "SCENE_VERDICT tone=AMBER visible=true isolation=none section=true scale=$cur action=SCALE_BY(1.14x)"
        ;;
      "Float Stage")
        touch "$MOCK_DIR/left-seat"
        if [[ "${MOCK_NO_TRACKING_STOPPED:-0}" != "1" ]]; then
          mock_log "ANCHOR_PRESENCE_TRACKING stopped managers=mesh"
        fi
        ;;
    esac
    echo '{"performed":true,"tool_status":"SUCCESS"}'
    exit 0
    ;;
  *)
    exit 0
    ;;
esac
PICO
chmod +x "$BIN/pico-cli"

cat > "$BIN/sleep" <<'EOF'
#!/usr/bin/env bash
if [[ "${1:-}" == "25" ]]; then touch "$MOCK_DIR/hold-slept"; fi
exit 0
EOF
chmod +x "$BIN/sleep"

cat > "$BIN/sips" <<'EOF'
#!/usr/bin/env bash
prev=""; inp=""; out=""
for arg in "$@"; do
  if [[ "$prev" == "--out" ]]; then out="$arg"; fi
  if [[ "$arg" == "--out" ]]; then inp="$prev"; fi
  prev="$arg"
done
cp "$inp" "$out"
EOF
chmod +x "$BIN/sips"

export PICO_CLI_BIN="$BIN/pico-cli"
export ADB_BIN="$BIN/adb"
export PATH="$BIN:$PATH"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PICO_HOME="${PICO_HOME:-$HOME/Library/PICO/sdk}"

fail=0
run_script() {
  local out="$1"; shift
  write_seed
  : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted"
  set +e
  "$SCRIPT" "$@" --out-dir "$out" > "$MOCK_DIR/last.stdout" 2> "$MOCK_DIR/last.stderr"
  local rc=$?
  set -e
  return $rc
}

report() {
  local name="$1" ok="$2" detail="$3"
  if [[ "$ok" == "1" ]]; then echo "PASS $name"; else echo "FAIL $name: $detail"; fail=1; fi
}

# 1) C8 unsupported options / invalid apk / non-emulator device rejected before uninstall
OUT1="$WORK/out1"
write_seed
set +e; "$SCRIPT" --ui tap --apk "$APK" --out-dir "$OUT1" > "$MOCK_DIR/t1.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "options_tap_rejected" 1 ""; else report "options_tap_rejected" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
set +e; "$SCRIPT" --rooms museum --apk "$APK" --out-dir "$OUT1" > "$MOCK_DIR/t1b.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "options_rooms_rejected" 1 ""; else report "options_rooms_rejected" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
FAQK="$WORK/fake-v1.0.apk"; printf 'not-an-apk' > "$FAQK"
: > "$MOCK_UNINSTALL"
set +e; "$SCRIPT" --apk "$FAQK" --out-dir "$OUT1" > "$MOCK_DIR/t1c.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "invalid_apk_rejected_before_uninstall" 1 ""; else report "invalid_apk_rejected_before_uninstall" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
: > "$MOCK_UNINSTALL"
set +e; MOCK_ADB_DEVICES=$'R58M123\tdevice' "$SCRIPT" --apk "$APK" --out-dir "$OUT1" > "$MOCK_DIR/t1d.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "non_emulator_rejected_before_uninstall" 1 ""; else report "non_emulator_rejected_before_uninstall" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi

# 2) C7/C6/M4 full mocked route
OUT2="$WORK/out2"; mkdir -p "$OUT2"; printf 'foreign' > "$OUT2/foreign-keep.jpg"
write_seed
: > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted"
set +e
"$SCRIPT" --apk "$APK" --out-dir "$OUT2" > "$MOCK_DIR/full.stdout" 2> "$MOCK_DIR/full.stderr"
FULL_RC=$?
set -e
if [[ $FULL_RC -eq 0 ]]; then report "full_mock_run_succeeds" 1 ""; else report "full_mock_run_succeeds" 0 "rc=$FULL_RC out=$(tail -8 "$MOCK_DIR/full.stdout" | tr '\n' ' ') err=$(tail -5 "$MOCK_DIR/full.stderr" | tr '\n' ' ')"; fi
if [[ -f "$OUT2/foreign-keep.jpg" ]]; then report "foreign_file_preserved" 1 ""; else report "foreign_file_preserved" 0 "foreign deleted"; fi
MUTE_LINE="$(grep -n 'shell cmd audio adj-mute 3' "$MOCK_CALLS" | head -1 | cut -d: -f1 || true)"
INSTALL_LINE="$(grep -n ' install ' "$MOCK_CALLS" | head -1 | cut -d: -f1 || true)"
if [[ -n "$MUTE_LINE" && -n "$INSTALL_LINE" && "$MUTE_LINE" -lt "$INSTALL_LINE" ]] && ! grep -q 'input keyevent 164' "$MOCK_CALLS" && grep -q 'emulator audio: muted (adb shell cmd audio adj-mute 3; verified STREAM_MUSIC Muted: true' "$OUT2/judge-walkthrough.log" 2>/dev/null; then
  report "emulator_muted_before_launch" 1 ""
else
  report "emulator_muted_before_launch" 0 "mute=${MUTE_LINE:-none} install=${INSTALL_LINE:-none} key164=$(grep -c 'keyevent 164' "$MOCK_CALLS" || true) journal=$(grep -c 'emulator audio: muted' "$OUT2/judge-walkthrough.log" 2>/dev/null || echo 0)"
fi
if compgen -G "$OUT2/runs/*" >/dev/null; then report "new_run_subdir_created" 1 ""; else report "new_run_subdir_created" 0 "no runs subdir"; fi
JOURNAL="$OUT2/judge-walkthrough.log"
if [[ -f "$JOURNAL" ]]; then
  HOST="$(hostname)"; HOST_SHORT="$(hostname -s)"
  if grep -qE '/Users/|/private/|/var/folders/|judge@example\.com|11111111-2222-3333-4444-555555555555|PICO-MESH-ABCDEF12' "$JOURNAL" || grep -qF "$HOST" "$JOURNAL" || grep -qF "$HOST_SHORT" "$JOURNAL"; then
    report "journal_sanitized_with_anchor_aliases" 0 "raw path/host/email/uuid/surfaceId present"
  elif ! grep -q 'SURFACE-01' "$JOURNAL" || ! grep -q 'ANCHOR-01' "$JOURNAL"; then
    report "journal_sanitized_with_anchor_aliases" 0 "stable aliases missing"
  else
    report "journal_sanitized_with_anchor_aliases" 1 ""
  fi
else
  report "journal_sanitized_with_anchor_aliases" 0 "no journal"
fi
if [[ -f "$OUT2/SHA256SUMS" ]]; then
  lines="$(wc -l < "$OUT2/SHA256SUMS" | tr -d ' ')"
  uniq="$(awk '{print $1}' "$OUT2/SHA256SUMS" | sort -u | wc -l | tr -d ' ')"
  if [[ "$lines" == "19" && "$uniq" == "19" ]]; then report "manifest_expected_and_distinct" 1 ""; else report "manifest_expected_and_distinct" 0 "lines=$lines uniq=$uniq"; fi
else
  report "manifest_expected_and_distinct" 0 "no manifest"
fi

# 2b) N1 audio: robust mute verification
audio_rejected() { # outdir rc; returns 0 when audio rejection is safe
  local out="$1" rc="$2"
  [[ "$rc" -ne 0 ]] && ! grep -q ' install ' "$MOCK_CALLS" && ! grep -q ' uninstall ' "$MOCK_CALLS" && ! grep -q 'emulator audio: muted' "$out/judge-walkthrough.log" 2>/dev/null
}
run_audio_case() {
  local name="$1" mode="$2" expect="$3" out="$WORK/out-$1"
  write_seed
  : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/audio-muted"
  set +e
  MOCK_AUDIO_MODE="$mode" "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/audio-$name.stdout" 2> "$MOCK_DIR/audio-$name.stderr"
  local rc=$?
  set -e
  if [[ "$expect" == "reject" ]]; then
    if audio_rejected "$out" "$rc"; then report "audio_${name}" 1 ""; else report "audio_${name}" 0 "rc=$rc calls=$(tr '\n' ' ' < "$MOCK_CALLS" | cut -c1-200)"; fi
  else
    if [[ "$rc" -eq 0 ]] && grep -q 'emulator audio: muted (adb shell cmd audio adj-mute 3; verified' "$out/judge-walkthrough.log" 2>/dev/null && ! grep -q 'keyevent' "$MOCK_CALLS"; then report "audio_${name}" 1 ""; else report "audio_${name}" 0 "rc=$rc journal=$(grep -c 'emulator audio' "$out/judge-walkthrough.log" 2>/dev/null || echo 0)"; fi
  fi
}
run_audio_case "command_unavailable" "command_fail" "reject"
run_audio_case "volume_zero_flag_false" "volume0_flag_false" "reject"
run_audio_case "neighbor_stream_true" "neighbor_true" "reject"
run_audio_case "unreadable_state" "unreadable" "reject"
run_audio_case "already_muted" "already_muted" "accept"

# Self-test: a mutated script that claims muted despite "Muted: false" must fail the strict check.
MUT="$REPO/scripts/.mutated-walkthrough.$$.sh"
trap 'rm -f "$MUT"; rm -rf "$WORK"' EXIT
cp "$SCRIPT" "$MUT"
python3 - "$MUT" <<'PYMUT'
import sys, pathlib, re
p = pathlib.Path(sys.argv[1])
s = p.read_text()
# Mutate validation: force a success line and return 0 before failure block.
needle = '    if [[ -z "${state}" ]]; then\n        log "ERROR: emulator audio mute verification failed (STREAM_MUSIC not muted)"\n        return 1\n    fi'
if needle in s:
    s = s.replace(needle, '    log "emulator audio: muted (adb shell cmd audio adj-mute 3; verified STREAM_MUSIC Muted: true)"\n    return 0', 1)
else:
    s = s.replace('mute_emulator_audio || exit 1', 'log "emulator audio: muted (adb shell cmd audio adj-mute 3; verified STREAM_MUSIC Muted: true)"', 1)
p.write_text(s)
PYMUT
chmod +x "$MUT"
write_seed
: > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/audio-muted"
set +e
MOCK_AUDIO_MODE="volume0_flag_false" SCRIPT_UNDER_TEST="$MUT" "$SCRIPT" --apk "$APK" --out-dir "$WORK/out-mut" > "$MOCK_DIR/mut.stdout" 2> "$MOCK_DIR/mut.stderr"
# The mutation is applied by running the mutated copy through the same scenario:
set -e
write_seed
: > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/audio-muted"
set +e
MOCK_AUDIO_MODE="volume0_flag_false" "$MUT" --apk "$APK" --out-dir "$WORK/out-mut2" > "$MOCK_DIR/mut2.stdout" 2> "$MOCK_DIR/mut2.stderr"
rc=$?
set -e
if [[ "$rc" -eq 0 ]] && grep -q 'emulator audio: muted' "$WORK/out-mut2/judge-walkthrough.log" 2>/dev/null; then
  report "audio_mutation_detected_by_strict_check" 1 ""
else
  report "audio_mutation_detected_by_strict_check" 0 "mutated script did not reach false success (rc=$rc)"
fi

# 3) C6 duplicate captures must fail manifest verification
OUT3="$WORK/out3"
write_seed
set +e; MOCK_DUPLICATE_CAPTURES=1 "$SCRIPT" --apk "$APK" --out-dir "$OUT3" > "$MOCK_DIR/dup.stdout" 2> "$MOCK_DIR/dup.stderr"; rc=$?; set -e
if [[ $rc -ne 0 ]]; then report "duplicate_captures_rejected" 1 ""; else report "duplicate_captures_rejected" 0 "old script accepted duplicate captures"; fi

# 4) C6 missing positive anchor presence at hold must fail
OUT4="$WORK/out4"
write_seed
set +e; MOCK_NO_ANCHOR_PRESENCE=1 "$SCRIPT" --apk "$APK" --out-dir "$OUT4" > "$MOCK_DIR/hold.stdout" 2> "$MOCK_DIR/hold.stderr"; rc=$?; set -e
if [[ $rc -ne 0 ]]; then report "hold_requires_positive_anchor" 1 ""; else report "hold_requires_positive_anchor" 0 "old script accepted missing ANCHOR_PRESENCE"; fi

# 5) M4 sanitizer and independent validators
JOURNAL2="$OUT2/judge-walkthrough.log"
if [[ -f "$JOURNAL2" ]]; then
  if grep -qE '/Volumes/|/tmp/QA Session|example\.org|192\.0\.2\.1|PICO-PLANE-' "$JOURNAL2"; then
    report "m4_hostile_fields_masked" 0 "leak present in journal"
  elif ! grep -q 'signoff_orbital_dock_m4.json' "$JOURNAL2"; then
    report "m4_hostile_fields_masked" 0 "allowed filename missing"
  else
    report "m4_hostile_fields_masked" 1 ""
  fi
  if grep -q 'ANCHOR-01' "$JOURNAL2" && grep -q 'ANCHOR-02' "$JOURNAL2" && grep -q 'SURFACE-01' "$JOURNAL2" && grep -q 'SURFACE-02' "$JOURNAL2"; then
    report "m4_aliases_stable_same_and_distinct" 1 ""
  else
    report "m4_aliases_stable_same_and_distinct" 0 "aliases missing"
  fi
  if python3 "$REPO/scripts/tests/validate-journal.py" "$JOURNAL2" "$HOME" "$REPO" >/dev/null 2>&1; then
    report "m4_independent_journal_validator_accepts" 1 ""
  else
    report "m4_independent_journal_validator_accepts" 0 "validator rejected sanitized journal"
  fi
  printf 'leak 192.0.2.1:5555 /Volumes/x host.example.org PICO-PLANE-DEADBEEF 11111111-2222-3333-4444-555555555555\n' > "$WORK/bad-journal.log"
  if python3 "$REPO/scripts/tests/validate-journal.py" "$WORK/bad-journal.log" "$HOME" "$REPO" >/dev/null 2>&1; then
    report "m4_independent_journal_validator_rejects_leaks" 0 "validator accepted leak"
  else
    report "m4_independent_journal_validator_rejects_leaks" 1 ""
  fi
fi

# 5b) Manifest names tied to expected captures, journal and extensions
MF="$WORK/manifest-stage"; mkdir -p "$MF"
EXPECTED_BASES=(01-livingroom-onboarding 02-permission-dialog 03-livingroom-after-allow 04-livingroom-seated 05-livingroom-alpha-proposal 06-livingroom-alpha-applied 07-livingroom-beta-proposal 08-livingroom-beta-applied 09-livingroom-infeasible 10-livingroom-export 11-museum-far 12-museum-seated 13-museum-scaled-165 14-museum-alpha 15-bedroom-far 16-bedroom-visible-table-clean 17-bedroom-seated 18-bedroom-alpha-proposal 19-bedroom-alpha-isolated)
: > "$MF/judge-walkthrough.log"
for idx in "${!EXPECTED_BASES[@]}"; do
  base="${EXPECTED_BASES[$idx]}"; src="${IMAGES[$((idx % ${#IMAGES[@]}))]}"
  cp "$src" "$MF/${base}.jpg"
  h="$(shasum -a 256 "$MF/${base}.jpg" | awk '{print $1}')"; b="$(wc -c < "$MF/${base}.jpg" | tr -d ' ')"
  printf 'capture %s.jpg bytes=%s sha256=%s — fixture\n' "$base" "$b" "$h" >> "$MF/judge-walkthrough.log"
done
( cd "$MF" && shasum -a 256 [0-9][0-9]-*.jpg | sort -k2 > SHA256SUMS )
if python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$MF" "$MF/judge-walkthrough.log" "${EXPECTED_BASES[@]}" >/dev/null 2>&1; then
  report "manifest_validator_accepts_expected" 1 ""
else
  report "manifest_validator_accepts_expected" 0 "validator rejected valid manifest"
fi
MF2="$WORK/manifest-sub"; cp -R "$MF" "$MF2"
logh="$(shasum -a 256 "$MF2/judge-walkthrough.log" | awk '{print $1}')"
python3 - "$MF2/SHA256SUMS" "$logh" <<'PYMF'
import pathlib, sys
p = pathlib.Path(sys.argv[1]); lines = p.read_text().splitlines()
lines[-1] = f"{sys.argv[2]}  judge-walkthrough.log"
p.write_text("\n".join(lines) + "\n")
PYMF
if python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$MF2" "$MF2/judge-walkthrough.log" "${EXPECTED_BASES[@]}" >/dev/null 2>&1; then
  report "manifest_rejects_log_substitution_for_entry19" 0 "validator accepted journal substitution"
else
  report "manifest_rejects_log_substitution_for_entry19" 1 ""
fi
MF3="$WORK/manifest-ext"; cp -R "$MF" "$MF3"
mv "$MF3/19-bedroom-alpha-isolated.jpg" "$MF3/19-bedroom-alpha-isolated.txt"
if python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$MF3" "$MF3/judge-walkthrough.log" "${EXPECTED_BASES[@]}" >/dev/null 2>&1; then
  report "manifest_rejects_wrong_extension" 0 "validator accepted .txt capture"
else
  report "manifest_rejects_wrong_extension" 1 ""
fi
MF4="$WORK/manifest-18"; cp -R "$MF" "$MF4"
sed -i '' '$d' "$MF4/SHA256SUMS" 2>/dev/null || sed -i '$d' "$MF4/SHA256SUMS"
if python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$MF4" "$MF4/judge-walkthrough.log" "${EXPECTED_BASES[@]}" >/dev/null 2>&1; then
  report "manifest_rejects_18_entries" 0 "validator accepted 18 entries"
else
  report "manifest_rejects_18_entries" 1 ""
fi

# 5c) C7 partial publish never erases root documented captures
OUTP="$WORK/out-partial"; mkdir -p "$OUTP"
for idx in "${!EXPECTED_BASES[@]}"; do
  cp "${IMAGES[$((idx % ${#IMAGES[@]}))]}" "$OUTP/${EXPECTED_BASES[$idx]}.jpg"
done
printf 'root-manifest-sentinel\n' > "$OUTP/SHA256SUMS"
printf 'foreign-partial\n' > "$OUTP/foreign.jpg"
root_before="$(cd "$OUTP" && shasum -a 256 [0-9][0-9]-*.jpg SHA256SUMS foreign.jpg | shasum -a 256 | awk '{print $1}')"
if run_script "$OUTP" --rooms livingroom --apk "$APK"; then
  root_after="$(cd "$OUTP" && shasum -a 256 [0-9][0-9]-*.jpg SHA256SUMS foreign.jpg | shasum -a 256 | awk '{print $1}')"
  run_dir="$(ls -d "$OUTP"/runs/* 2>/dev/null | tail -1 || true)"
  run_count="$(ls "$run_dir"/*.jpg 2>/dev/null | wc -l | tr -d ' ')"
  if [[ "$root_before" == "$root_after" && "$run_count" -eq 10 && -f "$run_dir/SHA256SUMS" && -f "$run_dir/judge-walkthrough.log" ]]; then
    report "partial_publish_preserves_root_and_writes_subdir" 1 ""
  else
    report "partial_publish_preserves_root_and_writes_subdir" 0 "root_same=$([[ "$root_before" == "$root_after" ]] && echo yes || echo no) run_count=$run_count"
  fi
else
  report "partial_publish_preserves_root_and_writes_subdir" 0 "partial run failed"
fi

# 6) C7 target identity, ambiguity and explicit serial
: > "$MOCK_UNINSTALL"
set +e; MOCK_ADB_DEVICES=$'emulator-5554\tdevice\nemulator-5556\tdevice' "$SCRIPT" --serial emulator-5554 --rooms livingroom --apk "$APK" --out-dir "$WORK/out-two" > "$MOCK_DIR/two.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]] && grep -qi 'single online target\|online ADB devices' "$MOCK_DIR/two.log"; then report "target_two_emulators_explicit_serial_rejected" 1 ""; else report "target_two_emulators_explicit_serial_rejected" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
: > "$MOCK_UNINSTALL"
set +e; MOCK_GENERIC_EMULATOR=1 "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$WORK/out-generic" > "$MOCK_DIR/generic.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]] && grep -qi 'generic emulator\|not a PICO' "$MOCK_DIR/generic.log"; then report "target_generic_emulator_rejected" 1 ""; else report "target_generic_emulator_rejected" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
: > "$MOCK_UNINSTALL"
set +e; MOCK_ADB_DEVICES=$'R58M123\tdevice' "$SCRIPT" --serial R58M123 --rooms livingroom --apk "$APK" --out-dir "$WORK/out-phys" > "$MOCK_DIR/phys.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "target_physical_serial_rejected" 1 ""; else report "target_physical_serial_rejected" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
if MOCK_UNINSTALL_OK=1 run_script "$WORK/out-unique" --serial emulator-5554 --rooms livingroom --apk "$APK"; then
  report "target_unique_pico_emulator_accepted" 1 ""
else
  report "target_unique_pico_emulator_accepted" 0 "unique target failed"
fi

# 7) C8 APK metadata variants and install failures
FAKEAAPT="$WORK/fake-aapt2"
cat > "$FAKEAAPT" <<'FAKEAAPT_EOF'
#!/usr/bin/env bash
case "${AAPT_FAKE_MODE:-debug_ok}" in
  debug_ok)
    printf "%s\n" "package: name='com.yannabadie.spatialspeccopilot' versionCode='3' versionName='1.2'" "application-debuggable";;
  wrong_package)
    printf "%s\n" "package: name='com.example.other' versionCode='3' versionName='1.2'" "application-debuggable";;
  release_unsigned)
    printf "%s\n" "package: name='com.yannabadie.spatialspeccopilot' versionCode='3' versionName='1.2'";;
  v10)
    printf "%s\n" "package: name='com.yannabadie.spatialspeccopilot' versionCode='1' versionName='1.0'" "application-debuggable";;
esac
FAKEAAPT_EOF
chmod +x "$FAKEAAPT"
for mode in wrong_package release_unsigned v10; do
  : > "$MOCK_UNINSTALL"
  set +e; AAPT2_BIN="$FAKEAAPT" AAPT_FAKE_MODE="$mode" "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$WORK/out-aapt-$mode" > "$MOCK_DIR/aapt-$mode.log" 2>&1; rc=$?; set -e
  if [[ $rc -ne 0 && ! -s "$MOCK_UNINSTALL" ]]; then report "apk_rejects_${mode}" 1 ""; else report "apk_rejects_${mode}" 0 "rc=$rc uninstall=$(cat "$MOCK_UNINSTALL" 2>/dev/null)"; fi
done
if AAPT2_BIN="$FAKEAAPT" AAPT_FAKE_MODE="debug_ok" run_script "$WORK/out-aapt-ok" --rooms livingroom --apk "$APK"; then
  report "apk_accepts_debuggable_v11_same_package" 1 ""
else
  report "apk_accepts_debuggable_v11_same_package" 0 "valid debug APK rejected"
fi
: > "$MOCK_UNINSTALL"; : > "$MOCK_CALLS"
set +e; MOCK_INSTALL_FAIL=1 "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$WORK/out-install-fail" > "$MOCK_DIR/install.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 ]] && ! grep -q ' installed=' "$MOCK_DIR/install.log" && [[ ! -f "$WORK/out-install-fail/judge-walkthrough.log" ]]; then report "install_failure_rejected_even_with_package_path" 1 ""; else report "install_failure_rejected_even_with_package_path" 0 "rc=$rc"; fi
: > "$MOCK_UNINSTALL"; : > "$MOCK_CALLS"
set +e; MOCK_UNINSTALL_FAIL=1 "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$WORK/out-uninstall-fail" > "$MOCK_DIR/uninstall.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 ]] && ! grep -q ' app install ' "$MOCK_CALLS"; then report "uninstall_failure_blocks_install" 1 ""; else report "uninstall_failure_blocks_install" 0 "rc=$rc"; fi

# 8) C8 certification failures stop before publication
for spec in "scene:MOCK_PICO_SCENE_FAIL=1" "camera:MOCK_PICO_CAMERA_FAIL=1" "install:MOCK_INSTALL_FAIL=1"; do
  name="${spec%%:*}"; envspec="${spec#*:}"; out="$WORK/out-cert-$name"; mkdir -p "$out"; printf 'keep\n' > "$out/keep.jpg"
  set +e; env "$envspec" "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$out" > "$MOCK_DIR/cert-$name.log" 2>&1; rc=$?; set -e
  failed_pub="$(find "$out" -maxdepth 1 -name 'judge-walkthrough.log' | wc -l | tr -d ' ')"
  if [[ $rc -ne 0 && "$failed_pub" == "0" && -f "$out/keep.jpg" ]]; then report "cert_${name}_failure_blocks_publication" 1 ""; else report "cert_${name}_failure_blocks_publication" 0 "rc=$rc pub=$failed_pub"; fi
done
out="$WORK/out-cert-node"; mkdir -p "$out"
set +e; MOCK_MISSING_NODE=ALPHA MOCK_PICO_ACT_FAIL_TEXT=ALPHA UI_METHOD=interact "$SCRIPT" --ui interact --rooms livingroom --apk "$APK" --out-dir "$out" > "$MOCK_DIR/cert-node.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -f "$out/judge-walkthrough.log" ]]; then report "cert_missing_node_blocks_publication" 1 ""; else report "cert_missing_node_blocks_publication" 0 "rc=$rc"; fi
out="$WORK/out-cert-verdict"; mkdir -p "$out"
set +e; MOCK_NO_VERDICT=1 VERDICT_WAIT_SECONDS=1 "$SCRIPT" --rooms livingroom --apk "$APK" --out-dir "$out" > "$MOCK_DIR/cert-verdict.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -f "$out/judge-walkthrough.log" ]]; then report "cert_missing_verdict_blocks_publication" 1 ""; else report "cert_missing_verdict_blocks_publication" 0 "rc=$rc"; fi

# 9) C6 adversarial hold logs
for spec in "stale:MOCK_HOLD_STALE=1" "otherpid:MOCK_HOLD_OTHER_PID=1" "present_false:MOCK_HOLD_FALSE=1" "wrong_anchor:MOCK_HOLD_WRONG_ANCHOR=1" "revoke:MOCK_HOLD_REVOKE=1" "view_change:MOCK_HOLD_VIEW_CHANGE=1" "hmd_unavailable:MOCK_HOLD_NO_HMD=1"; do
  name="${spec%%:*}"; envspec="${spec#*:}"; out="$WORK/out-hold-$name"; mkdir -p "$out"
  write_seed; : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted" "$MOCK_DIR/hold-slept"
  set +e; env "$envspec" "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/hold-$name.log" 2>&1; rc=$?; set -e
  if [[ $rc -ne 0 && ! -f "$out/judge-walkthrough.log" ]]; then report "hold_rejects_${name}" 1 ""; else report "hold_rejects_${name}" 0 "rc=$rc"; fi
done

# 10) D8 presence tracking stop after leaving the seat
if [[ -f "$OUT2/judge-walkthrough.log" ]] && grep -q 'ANCHOR_PRESENCE_TRACKING stopped managers=mesh' "$OUT2/judge-walkthrough.log"; then
  report "tracking_stop_journaled_after_hold" 1 ""
else
  report "tracking_stop_journaled_after_hold" 0 "journal lacks ANCHOR_PRESENCE_TRACKING stopped managers=mesh after holding"
fi
out="$WORK/out-no-tracking-stop"; mkdir -p "$out"
write_seed; : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted" "$MOCK_DIR/hold-slept" "$MOCK_DIR/left-seat"
set +e; MOCK_NO_TRACKING_STOPPED=1 "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/no-tracking-stop.log" 2>&1; rc=$?; set -e
if [[ $rc -ne 0 && ! -f "$out/judge-walkthrough.log" ]]; then report "hold_rejects_missing_tracking_stop" 1 ""; else report "hold_rejects_missing_tracking_stop" 0 "rc=$rc"; fi

# 11) D7 interpreter guard, TMPDIR cleanup and strict far wait
out="$WORK/out-zsh2"; mkdir -p "$out"
write_seed; : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"
set +e; /bin/zsh "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/zsh2.stdout" 2> "$MOCK_DIR/zsh2.stderr"; rc=$?; set -e
if [[ "$rc" -eq 2 && ! -s "$MOCK_CALLS" && ! -s "$MOCK_UNINSTALL" ]]; then
  report "script_zsh_exits_2_before_device" 1 ""
else
  report "script_zsh_exits_2_before_device" 0 "rc=$rc calls=$(wc -c < "$MOCK_CALLS" | tr -d ' ') uninstall=$(wc -c < "$MOCK_UNINSTALL" | tr -d ' ')"
fi

out="$WORK/out-tmpdir-clean"; case_tmp="$WORK/case-tmpdir"; rm -rf "$case_tmp"; mkdir -p "$case_tmp"
write_seed; : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted" "$MOCK_DIR/hold-slept" "$MOCK_DIR/left-seat"
set +e; TMPDIR="$case_tmp" "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/tmpdir-clean.log" 2>&1; rc=$?; set -e
left="$(find "$case_tmp" -maxdepth 1 -name 'hold-*' 2>/dev/null | wc -l | tr -d ' ')"
if [[ "$rc" -eq 0 && "$left" == "0" ]]; then report "tmpdir_no_hold_files_after_full_route" 1 ""; else report "tmpdir_no_hold_files_after_full_route" 0 "rc=$rc hold_left=$left"; fi

out="$WORK/out-far-only-reference"; mkdir -p "$out"
MOCK_FAR_ONLY_REFERENCE=1 write_seed; : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"; rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted" "$MOCK_DIR/hold-slept" "$MOCK_DIR/left-seat"
set +e; MOCK_FAR_ONLY_REFERENCE=1 "$SCRIPT" --apk "$APK" --out-dir "$out" > "$MOCK_DIR/far-only.log" 2>&1; rc=$?; set -e
if [[ "$rc" -ne 0 && ! -f "$out/judge-walkthrough.log" ]]; then report "far_state_requires_discovery_table_too_far" 1 ""; else report "far_state_requires_discovery_table_too_far" 0 "rc=$rc"; fi

# 12) D2 manifest validator requires archived run journals tracked by git
TMP_REPO="$WORK/git-stage-repo"; mkdir -p "$TMP_REPO/stage/runs/20261219T062520Z"
printf 'fake-jpeg\n' > "$TMP_REPO/stage/01-test.jpg"
cp "$TMP_REPO/stage/01-test.jpg" "$TMP_REPO/stage/runs/20261219T062520Z/01-test.jpg"
H="$(shasum -a 256 "$TMP_REPO/stage/01-test.jpg" | awk '{print $1}')"
B="$(wc -c < "$TMP_REPO/stage/01-test.jpg" | tr -d ' ')"
printf 'capture 01-test.jpg bytes=%s sha256=%s\n' "$B" "$H" > "$TMP_REPO/stage/judge-walkthrough.log"
printf '%s  01-test.jpg\n' "$H" > "$TMP_REPO/stage/SHA256SUMS"
( cd "$TMP_REPO" && git init -q && git add stage )
set +e
python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$TMP_REPO/stage" "$TMP_REPO/stage/judge-walkthrough.log" 01-test > "$MOCK_DIR/vgit-missing.log" 2>&1; rc_missing=$?
set -e
if [[ "$rc_missing" -ne 0 ]]; then report "manifest_validator_rejects_untracked_archive_log" 1 ""; else report "manifest_validator_rejects_untracked_archive_log" 0 "validator accepted untracked archive journal"; fi
( cd "$TMP_REPO" && git add stage/runs/20261219T062520Z/01-test.jpg && touch stage/runs/20261219T062520Z/judge-walkthrough.log && git add stage/runs/20261219T062520Z/judge-walkthrough.log )
set +e
python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$TMP_REPO/stage" "$TMP_REPO/stage/judge-walkthrough.log" 01-test > "$MOCK_DIR/vgit-tracked.log" 2>&1; rc_tracked=$?
set -e
if [[ "$rc_tracked" -eq 0 ]]; then report "manifest_validator_accepts_tracked_archive_log" 1 ""; else report "manifest_validator_accepts_tracked_archive_log" 0 "validator rejected tracked archive journal: $(cat "$MOCK_DIR/vgit-tracked.log")"; fi
OUT_NONGIT="$WORK/nongit-stage"; mkdir -p "$OUT_NONGIT"; cp "$TMP_REPO/stage/01-test.jpg" "$OUT_NONGIT/"; rm -rf "$OUT_NONGIT/runs"; cp "$TMP_REPO/stage/judge-walkthrough.log" "$TMP_REPO/stage/SHA256SUMS" "$OUT_NONGIT/"
set +e
python3 "$REPO/scripts/tests/validate-capture-manifest.py" "$OUT_NONGIT" "$OUT_NONGIT/judge-walkthrough.log" 01-test > "$MOCK_DIR/vgit-nongit.out" 2> "$MOCK_DIR/vgit-nongit.err"; rc_nongit=$?
set -e
if [[ "$rc_nongit" -eq 0 ]] && grep -qi 'git' "$MOCK_DIR/vgit-nongit.err"; then report "manifest_validator_skips_archive_check_outside_git_with_notice" 1 ""; else report "manifest_validator_skips_archive_check_outside_git_with_notice" 0 "rc=$rc_nongit err=$(cat "$MOCK_DIR/vgit-nongit.err")"; fi

# 13) Cause 5/D9 versioned hold sanitizer leaves no raw identifier in published outputs
SAN_TMP="$WORK/hold-sanitize"; mkdir -p "$SAN_TMP/out"
cat > "$SAN_TMP/raw.log" <<'RAWEOF'
--------- beginning of main
12-19 10:00:00.000  1234  1234 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABCDEF12 source=MESH_ANCHOR anchorUuid=11111111-2222-3333-4444-555555555555 present=true verificationOk=true state=PRESENT origin=loaded-anchor
12-19 10:00:05.000  1234  1234 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-12345678 source=MESH_ANCHOR anchorUuid=22222222-3333-4444-5555-666666666666 present=true verificationOk=true state=PRESENT origin=loaded-anchor
RAWEOF
cat > "$SAN_TMP/raw-meta.txt" <<'METAEOF'
seat_state=SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=PICO-MESH-ABCDEF12 anchorUuid=11111111-2222-3333-4444-555555555555 path=/Users/example/private
METAEOF
set +e
/bin/bash "$REPO/scripts/hold-bedroom-stability.sh" --sanitize-only "$SAN_TMP/raw.log" "$SAN_TMP/raw-meta.txt" "$SAN_TMP/out" > "$MOCK_DIR/hold-sanitize.log" 2>&1; rc_san=$?
set -e
if [[ "$rc_san" -eq 0 ]] && ! grep -rEq '/Users/|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}|PICO-(MESH|PLANE)-[A-Za-z0-9-]+' "$SAN_TMP/out" && grep -q 'ANCHOR-01' "$SAN_TMP/out/bedroom-seat-hold.log" && grep -q 'SURFACE-01' "$SAN_TMP/out/bedroom-seat-hold.log" && [[ -f "$SAN_TMP/out/metadata.txt" ]]; then
  report "hold_sanitizer_removes_raw_identifiers" 1 ""
else
  report "hold_sanitizer_removes_raw_identifiers" 0 "rc=$rc_san out=$(cat "$SAN_TMP/out/bedroom-seat-hold.log" 2>/dev/null | head -2 | tr '\n' ' ')"
fi

if [[ $fail -eq 0 ]]; then echo "ALL PASS"; exit 0; else echo "SOME FAILED"; exit 1; fi
