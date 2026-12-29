#!/usr/bin/env bash
if [ -z "${BASH_VERSION:-}" ]; then echo "ERROR: run with bash" >&2; exit 2; fi
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
# shellcheck source=lib/emulator-guards.sh
source "${ROOT}/scripts/lib/emulator-guards.sh"
PKG="com.yannabadie.spatialspeccopilot"
PICO_CLI="${PICO_CLI_BIN:-${PICO_CLI:-pico-cli}}"
ADB_BIN="${ADB_BIN:-adb}"
ADB_SERIAL="${ADB_SERIAL:-emulator-5554}"
APK="$ROOT/app/build/outputs/apk/debug/app-debug.apk"
OUT_DIR="$ROOT/docs/evidence/stability-90s"

sanitize_publish() {
  local raw_log="$1" raw_meta="$2" out_dir="$3"
  python3 - "$raw_log" "$raw_meta" "$out_dir" <<'PY'
import pathlib
import re
import sys

raw_path = pathlib.Path(sys.argv[1])
meta_path = pathlib.Path(sys.argv[2])
out_dir = pathlib.Path(sys.argv[3])
if not raw_path.is_file():
    print("raw log input missing", file=sys.stderr)
    raise SystemExit(1)
if not meta_path.is_file():
    print("raw metadata input missing", file=sys.stderr)
    raise SystemExit(1)
raw = raw_path.read_text(encoding="utf-8", errors="replace")
raw_presence = [line for line in raw.splitlines() if "ANCHOR_PRESENCE " in line]
if not raw_presence:
    print("empty ANCHOR_PRESENCE excerpt; refusing to sanitize or publish", file=sys.stderr)
    raise SystemExit(1)
meta = meta_path.read_text(encoding="utf-8", errors="replace")
published_scope = "\n".join(raw_presence) + "\n" + meta
surfaces = []
anchors = []
for m in re.finditer(r"PICO-(?:MESH|PLANE)-[A-Za-z0-9-]+", published_scope):
    if m.group(0) not in surfaces:
        surfaces.append(m.group(0))
for m in re.finditer(r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b", published_scope):
    if m.group(0) not in anchors:
        anchors.append(m.group(0))
alias_map = {}
for i, raw_id in enumerate(surfaces):
    alias_map[raw_id] = f"SURFACE-{i + 1:02d}"
for i, raw_id in enumerate(anchors):
    alias_map[raw_id] = f"ANCHOR-{i + 1:02d}"
if alias_map:
    token_re = re.compile(
        r"(?<![A-Za-z0-9-])(?:" +
        "|".join(re.escape(k) for k in sorted(alias_map, key=len, reverse=True)) +
        r")(?![A-Za-z0-9-])"
    )
else:
    token_re = None

def sanitize(text: str) -> str:
    if token_re is not None:
        text = token_re.sub(lambda m: alias_map[m.group(0)], text)
    text = re.sub(r"/Users/[^/\s]+", "<home>", text)
    return text

presence = [sanitize(line) for line in raw_presence]
excerpt = "--------- beginning of main\n" + ("\n".join(presence) + "\n" if presence else "")
(out_dir / "bedroom-seat-hold.log").write_text(excerpt, encoding="utf-8")
(out_dir / "metadata.txt").write_text(sanitize(meta), encoding="utf-8")
leak = re.compile(
    r"/(?:Users|Volumes|home|private|tmp|var/folders)/|"
    r"\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}\b|"
    r"\b(?:[A-Za-z0-9-]+\.)+(?:example\.org|org|com|net|io|dev|local)\b|"
    r"\b[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}\b|"
    r"\bPICO-(?:MESH|PLANE)-[A-Za-z0-9-]+\b"
)
for name in ("bedroom-seat-hold.log", "metadata.txt"):
    text = (out_dir / name).read_text(encoding="utf-8", errors="replace")
    m = leak.search(text)
    if m:
        print(f"raw identifier leak in {name}: {m.group(0)}", file=sys.stderr)
        raise SystemExit(1)
PY
  python3 "${ROOT}/scripts/tests/validate-journal.py" "$out_dir/bedroom-seat-hold.log" "$HOME" "$ROOT" || return 1
  python3 "${ROOT}/scripts/tests/validate-journal.py" "$out_dir/metadata.txt" "$HOME" "$ROOT" || return 1
}

if [ "${1:-}" = "--sanitize-only" ]; then
  [ $# -eq 4 ] || { echo "usage: $0 --sanitize-only RAW_LOG RAW_METADATA OUT_DIR" >&2; exit 2; }
  mkdir -p "$4"
  chmod 700 "$4" 2>/dev/null || true
  sanitize_publish "$2" "$3" "$4"
  exit 0
fi

while [ $# -gt 0 ]; do
  case "$1" in
    --out-dir) OUT_DIR="$2"; shift 2 ;;
    --apk) APK="$2"; shift 2 ;;
    --serial) ADB_SERIAL="$2"; shift 2 ;;
    *) echo "unknown option: $1" >&2; exit 2 ;;
  esac
done

if [[ ! -f "${APK}" ]]; then
  echo "ERROR: APK not found at '${APK}'" >&2
  exit 20
fi
if [[ -n "${PICO_CLI_BIN:-}" ]]; then
  PICO_CLI="${PICO_CLI_BIN}"
else
  PICO_CLI="$(resolve_pico_cli_shared)" || exit 20
fi
validate_pico_cli_version_shared "${PICO_CLI}" || exit 20
if [[ -z "${ADB_BIN:-}" || ! -x "${ADB_BIN:-}" ]]; then
  ADB_BIN="$(resolve_adb_shared)" || exit 20
fi
if ! target_error="$(validate_pico_emulator_target_shared "${ADB_BIN}" "${ADB_SERIAL}")"; then
  echo "${target_error}" >&2
  exit 20
fi
AAPT2="$(resolve_aapt2_shared || true)"
if ! badging_out="$(validate_apk_badging_shared "${AAPT2}" "${APK}" "${PKG}")"; then
  echo "${badging_out}" >&2
  exit 21
fi
if ! audio_out="$(mute_and_verify_audio_shared "${ADB_BIN}" "${ADB_SERIAL}")"; then
  echo "${audio_out}" >&2
  exit 22
fi
AUDIO_REPORT="${audio_out}"

adb_cmd() { "$ADB_BIN" -s "$ADB_SERIAL" "$@"; }
# By name and role. Without a role: the first one that can be clicked.
find_node() {
  local pkg="$1" text="$2" role="$3"
  "$PICO_CLI" interact query --package "$pkg" -d "$ADB_SERIAL" --format json --compact 2>/dev/null | python3 -c '
import json,sys
raw=sys.stdin.read()
try: data=json.loads(raw)
except Exception: raise SystemExit
want=sys.argv[1]; role=sys.argv[2]
def walk(n):
    if isinstance(n,dict):
        yield n
        for v in n.values(): yield from walk(v)
    elif isinstance(n,list):
        for i in n: yield from walk(i)
for n in walk(data):
    name=n.get("name") or n.get("label") or n.get("text")
    acts=n.get("actions"); clicks=isinstance(acts,list) and any(isinstance(a,dict) and a.get("key") in ("click","tap") for a in acts)
    if name==want and (n.get("role")==role if role else clicks):
        nid=n.get("id") or n.get("node") or n.get("publicId") or n.get("nodeId")
        aid=n.get("actionId")
        if aid is None and isinstance(acts,list):
            for a in acts:
                if isinstance(a,dict) and a.get("key") in ("click","tap"): aid=a.get("id"); break
            if aid is None:
                for a in acts:
                    if isinstance(a,dict) and a.get("id") is not None: aid=a.get("id"); break
        if nid: print("%s\t%s"%(nid, aid if aid is not None else "")); break
' "$text" "$role"
}
click_node() {
  local pkg="$1" text="$2" role="${3:-}"
  local sel nid aid
  sel="$(find_node "$pkg" "$text" "$role" || true)"
  [ -n "$sel" ] || return 1
  nid="${sel%%$'\t'*}"; aid="${sel#*$'\t'}"
  if [ -n "$aid" ] && [ "$aid" != "$sel" ]; then
    "$PICO_CLI" interact act --package "$pkg" -d "$ADB_SERIAL" --node "$nid" --action-id "$aid" --text "$text" --action click --format json
  else
    "$PICO_CLI" interact act --package "$pkg" -d "$ADB_SERIAL" --node "$nid" --text "$text" --action click --format json
  fi
}
wait_log() {
  local pattern="$1" desc="$2" timeout="${3:-45}"
  local deadline=$(( $(date +%s) + timeout ))
  local out=""
  while [ "$(date +%s)" -le "$deadline" ]; do
    out="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I 2>/dev/null || true)"
    if grep -Eq "$pattern" <<< "$out"; then return 0; fi
    sleep 0.5
  done
  echo "TIMEOUT waiting for $desc" >&2; return 1
}

# Fail-closed device preconditions before any install or content change.
if ! adb_cmd uninstall "$PKG" >/dev/null 2>&1; then
  echo "ERROR: failed to uninstall ${PKG} before cold install" >&2
  exit 23
fi
if ! install_out="$(install_apk_checked_shared "$PICO_CLI" "$APK" "$ADB_SERIAL" "$PKG" "$ADB_BIN" 2>&1)"; then
  echo "${install_out}" >&2
  exit 24
fi
if ! adb_cmd shell pm revoke "$PKG" com.picovr.permission.SPATIAL_DATA >/dev/null 2>&1; then
  echo "ERROR: failed to revoke spatial permission for ${PKG}" >&2
  exit 25
fi

OUT_PARENT="${OUT_DIR%/*}"
[ "$OUT_PARENT" = "$OUT_DIR" ] && OUT_PARENT="."
mkdir -p "$OUT_PARENT"
TMP_DIR="$(mktemp -d "${TMPDIR:-/tmp}/hold-bedroom.XXXXXX")"
STAGE_DIR="$(mktemp -d "${TMPDIR:-/tmp}/hold-stage.XXXXXX")"
chmod 700 "$STAGE_DIR"
cleanup() { rm -rf "$TMP_DIR" "$STAGE_DIR"; }
trap cleanup EXIT

capture() {
  local base="$1"
  local png="$STAGE_DIR/${base}.png"
  local jpg="$STAGE_DIR/${base}.jpg"
  rm -f "$png" "$jpg"
  "$PICO_CLI" capture screenshot -d "$ADB_SERIAL" --out "$png" --format plain >/dev/null 2>&1 || true
  if [ ! -s "$png" ]; then adb_cmd exec-out screencap -p > "$png"; fi
  [ -s "$png" ] || { echo "capture failed $base" >&2; return 1; }
  if ! sips -s format jpeg -s formatOptions 82 --resampleHeightWidthMax 1440 "$png" --out "$jpg" >/dev/null 2>&1; then
    echo "capture JPEG conversion failed $base" >&2
    return 1
  fi
  [ -s "$jpg" ] || { echo "capture JPEG missing $base" >&2; return 1; }
  echo "capture ${base}.jpg bytes=$(wc -c < "$jpg" | tr -d ' ') sha256=$(shasum -a 256 "$jpg" | awk '{print $1}')"
}

sanitize_camera_result() {
  python3 - "$1" <<'PYCAM'
import json
import re
import sys

raw = sys.argv[1].strip()
try:
    data = json.loads(raw)
except Exception:
    data = None
safe = {}
if isinstance(data, dict):
    for key in ("status", "tool_status", "performed", "moved", "success"):
        if key in data:
            value = data[key]
            if isinstance(value, bool):
                safe[key] = value
            elif isinstance(value, (int, float)):
                safe[key] = value
            elif isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9_-]+", value):
                safe[key] = value
if not safe:
    m = re.search(r'"(?:status|tool_status)"\s*:\s*"([A-Za-z0-9_-]+)"', raw)
    safe = {"status": m.group(1) if m else "UNKNOWN"}
print(json.dumps(safe, sort_keys=True, separators=(",", ":")))
PYCAM
}

echo "=== setup ==="
"$PICO_CLI" camera reset -d "$ADB_SERIAL" --format json >/dev/null
"$PICO_CLI" emulator config set background bedroom_day >/dev/null
adb_cmd shell am force-stop "$PKG" >/dev/null 2>&1 || true
adb_cmd logcat -c >/dev/null 2>&1 || true
"$PICO_CLI" app launch "$PKG" -d "$ADB_SERIAL" --format plain >/dev/null
wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "bedroom startup" 45
wait_log "DECISION source=REFERENCE_FALLBACK" "permission required" 20
# Grant the spatial permission up front, then require the far-table state.
click_node "$PKG" "Place it on my table" Button >/dev/null
sleep 1
click_node "com.picoxr.systemui" "Allow" Button >/dev/null
wait_log "discovery=TABLE_TOO_FAR" "bedroom far state" 25
click_node "$PKG" "Dismiss" Button >/dev/null 2>&1 || true
sleep 0.5
adb_cmd shell am force-stop "$PKG" >/dev/null 2>&1 || true
"$PICO_CLI" camera move -d "$ADB_SERIAL" --text "move left 4 meters then move backward 0.5 meters then turn right 25 degrees then look down 29 degrees" --format json >/dev/null
sleep 1
echo "=== launch at visible-table pose ==="
adb_cmd logcat -c >/dev/null 2>&1 || true
"$PICO_CLI" app launch "$PKG" -d "$ADB_SERIAL" --format plain >/dev/null
wait_log "ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5" "bedroom startup at pose" 45
wait_log "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE" "native round table seat" 35
SEAT_LINE="$(adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I | grep -E 'SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE' | tail -1)"
echo "seated: $SEAT_LINE"
sleep 1
echo "=== apply ALPHA isolation before hold ==="
# Since v1.2 the panels wait behind the switch of the card. A switch is no button for a tool that reads the screen: its role is not asked.
click_node "$PKG" "Engineer’s tools" >/dev/null
wait_log "action=SET_ENGINEER_TOOLS\(true\)" "engineer's tools shown" 10
sleep 1
click_node "$PKG" "Advanced" Button >/dev/null
sleep 0.5
click_node "$PKG" "ALPHA" Button >/dev/null
sleep 1
wait_log "DIAGNOSIS action=PROPOSE_DIAGNOSIS\(ALPHA" "bedroom ALPHA proposal" 20
sleep 0.5
click_node "$PKG" "Apply plan" Button >/dev/null
wait_log "DIAGNOSIS action=CONFIRM_DIAGNOSIS\(\) decision=APPLIED.*caseId=ALPHA" "bedroom ALPHA isolation applied" 20
wait_log "SCENE_VERDICT .*isolation=AVIONICS_BAY\+CORE_MANIFOLD" "isolated pair active" 10
sleep 1
START_EPOCH="$(date +%s)"
START_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
START_CET="$(date '+%Y-%m-%d %H:%M:%S %Z')"
PID_START="$(adb_cmd shell pidof "$PKG" | tr -d '\r' | tr -d '\n')"
ACTIVITY_START="$(adb_cmd shell dumpsys activity activities | grep -m1 -E 'topResumedActivity' | tr -d '\r' | sed -E 's/^[[:space:]]+//')"
echo "hold_start_utc=$START_UTC cet=$START_CET epoch=$START_EPOCH pid=$PID_START"
capture "bedroom-seat-hold-start"
echo "=== holding untouched for 100 s ==="
sleep 100
END_EPOCH="$(date +%s)"
END_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
END_CET="$(date '+%Y-%m-%d %H:%M:%S %Z')"
PID_END="$(adb_cmd shell pidof "$PKG" | tr -d '\r' | tr -d '\n')"
PID_ELAPSED="$(adb_cmd shell ps -o ETIME= -p "$PID_END" 2>/dev/null | tr -d '\r' | tr -d '\n' | sed -E 's/^[[:space:]]+//; s/[[:space:]]+$//')"
ACTIVITY_END="$(adb_cmd shell dumpsys activity activities | grep -m1 -E 'topResumedActivity' | tr -d '\r' | sed -E 's/^[[:space:]]+//')"
capture "bedroom-seat-hold-end"
echo "hold_end_utc=$END_UTC cet=$END_CET epoch=$END_EPOCH elapsed=$((END_EPOCH-START_EPOCH))s pid=$PID_END etime=$PID_ELAPSED"
echo "=== small camera move at end of window, then third capture ==="
MOVE_EPOCH="$(date +%s)"
MOVE_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
MOVE_PLAN='{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":-5,"verticalDegrees":0,"durationMs":400}]}'
MOVE_OUT="$("$PICO_CLI" camera move -d "$ADB_SERIAL" --intent-json "$MOVE_PLAN" --format json 2>&1)"
echo "camera_move: $MOVE_OUT"
MOVE_SAFE="$(sanitize_camera_result "$MOVE_OUT")"
sleep 1.5
THIRD_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
capture "bedroom-seat-hold-after-move"
sleep 6
POST_EPOCH="$(date +%s)"
POST_UTC="$(date -u +%Y-%m-%dT%H:%M:%SZ)"
PID_POST="$(adb_cmd shell pidof "$PKG" | tr -d '\r' | tr -d '\n')"
PID_POST_ELAPSED="$(adb_cmd shell ps -o ETIME= -p "$PID_POST" 2>/dev/null | tr -d '\r' | tr -d '\n' | sed -E 's/^[[:space:]]+//; s/[[:space:]]+$//')"
ACTIVITY_POST="$(adb_cmd shell dumpsys activity activities | grep -m1 -E 'topResumedActivity' | tr -d '\r' | sed -E 's/^[[:space:]]+//')"
echo "post_move_utc=$POST_UTC epoch=$POST_EPOCH pid=$PID_POST etime=$PID_POST_ELAPSED"
echo "=== read logcat (exit code checked) ==="
set +e
adb_cmd logcat -d -s SpatialSpecStage:I SpatialSpecSurface:I > "$TMP_DIR/app-raw.log" 2> "$TMP_DIR/app-logcat.err"
LOGCAT_APP_RC=$?
adb_cmd logcat -d > "$TMP_DIR/full-device.log" 2> "$TMP_DIR/full-logcat.err"
LOGCAT_FULL_RC=$?
set -e
echo "logcat_app_rc=$LOGCAT_APP_RC logcat_full_rc=$LOGCAT_FULL_RC"
[ "$LOGCAT_APP_RC" -eq 0 ] || { echo "app logcat read failed"; exit 4; }
[ "$LOGCAT_FULL_RC" -eq 0 ] || { echo "full logcat read failed"; exit 5; }
[ -s "$TMP_DIR/app-raw.log" ] || { echo "app logcat empty"; exit 6; }
grep -F 'ANCHOR_PRESENCE ' "$TMP_DIR/app-raw.log" > "$TMP_DIR/raw-presence.log" || true

START_SHA="$(shasum -a 256 "$STAGE_DIR/bedroom-seat-hold-start.jpg" | awk '{print $1}')"
END_SHA="$(shasum -a 256 "$STAGE_DIR/bedroom-seat-hold-end.jpg" | awk '{print $1}')"
THIRD_SHA="$(shasum -a 256 "$STAGE_DIR/bedroom-seat-hold-after-move.jpg" | awk '{print $1}')"
START_BYTES="$(wc -c < "$STAGE_DIR/bedroom-seat-hold-start.jpg" | tr -d ' ')"
END_BYTES="$(wc -c < "$STAGE_DIR/bedroom-seat-hold-end.jpg" | tr -d ' ')"
THIRD_BYTES="$(wc -c < "$STAGE_DIR/bedroom-seat-hold-after-move.jpg" | tr -d ' ')"
APK_SHA="$(shasum -a 256 "$APK" | awk '{print $1}')"
PID_OK=false; [ -n "$PID_START" ] && [ "$PID_START" = "$PID_END" ] && [ "$PID_START" = "$PID_POST" ] && PID_OK=true
THIRD_DIFFERS=false; [ "$THIRD_SHA" != "$START_SHA" ] && [ "$THIRD_SHA" != "$END_SHA" ] && THIRD_DIFFERS=true
RAW_PRESENCE_COUNT="$(grep -c 'ANCHOR_PRESENCE ' "$TMP_DIR/app-raw.log" || true)"
APP_LOG_LINES=$((RAW_PRESENCE_COUNT + 1))
LOSS_APP="$(grep -cE 'SURFACE_LOST|TABLE_LOST' "$TMP_DIR/app-raw.log" || true)"
LOSS_FULL="$(grep -cE 'SURFACE_LOST|TABLE_LOST' "$TMP_DIR/full-device.log" || true)"
LOOKDOWN="$(grep -c 'LOOK_DOWN_GUIDE visible=true' "$TMP_DIR/app-raw.log" || true)"
IDENTICAL=false; [ "$START_SHA" = "$END_SHA" ] && IDENTICAL=true
cat > "$STAGE_DIR/metadata.base" <<METAEOF
date_start_utc=$START_UTC
date_start_cet=$START_CET
date_end_utc=$END_UTC
date_end_cet=$END_CET
hold_seconds=$((END_EPOCH-START_EPOCH))
start_epoch=$START_EPOCH
end_epoch=$END_EPOCH
scene=bedroom_day
pose=visible-table (move left 4 m, backward 0.5 m, turn right 25 deg, look down 29 deg)
apk_sha256=$APK_SHA
audio_mute_command=adb shell cmd audio adj-mute 3
audio_verification=$AUDIO_REPORT
pid_start=$PID_START
pid_end=$PID_END
pid_post_move=$PID_POST
pid_unchanged=$PID_OK
pid_end_elapsed=$PID_ELAPSED
pid_post_move_elapsed=$PID_POST_ELAPSED
activity_start=$ACTIVITY_START
activity_end=$ACTIVITY_END
activity_post_move=$ACTIVITY_POST
camera_move_epoch=$MOVE_EPOCH
camera_move_utc=$MOVE_UTC
camera_move_plan=$MOVE_PLAN
camera_move_result=$MOVE_SAFE
third_capture_utc=$THIRD_UTC
post_move_utc=$POST_UTC
logcat_app_rc=$LOGCAT_APP_RC
logcat_full_rc=$LOGCAT_FULL_RC
app_log_lines=$APP_LOG_LINES
surface_or_table_lost_app_log=$LOSS_APP
surface_or_table_lost_full_device_log=$LOSS_FULL
look_down_guide_visible_lines=$LOOKDOWN
seat_state=$SEAT_LINE
capture_start_sha256=$START_SHA
capture_end_sha256=$END_SHA
capture_after_move_sha256=$THIRD_SHA
capture_start_bytes=$START_BYTES
capture_end_bytes=$END_BYTES
capture_after_move_bytes=$THIRD_BYTES
third_capture_differs_from_start_and_end=$THIRD_DIFFERS
identical_start_end_capture_bytes=$IDENTICAL
METAEOF

PY_OUT="$(python3 - "$TMP_DIR/app-raw.log" "$STAGE_DIR/metadata.base" \
  "$START_EPOCH" "$END_EPOCH" "$MOVE_EPOCH" "$POST_EPOCH" "$PID_START" \
  "$TMP_DIR/full-device.log" <<'PY'
import datetime
import re
import sys

log_path, meta_path = sys.argv[1], sys.argv[2]
start, end, move, post = map(float, sys.argv[3:7])
pid = sys.argv[7]
full_path = sys.argv[8]
CADENCE = 5.0
TOLERANCE = 2.5
base_year = datetime.datetime.fromtimestamp(start).year
seat = ""
for line in open(meta_path, encoding="utf-8", errors="replace"):
    if line.startswith("seat_state="):
        seat = line
        break

def field(line, key):
    m = re.search(r"(?:^|\s)" + re.escape(key) + r"=([^\s]+)", line)
    return m.group(1) if m else ""

surface_id = field(seat, "surfaceId")
source = field(seat, "source") or "MESH_ANCHOR"
anchor = field(seat, "anchorUuid")
if not anchor or anchor == "none":
    for line in open(log_path, encoding="utf-8", errors="replace"):
        if "ANCHOR_PRESENCE " in line:
            anchor = field(line, "anchorUuid")
            if anchor:
                break

def parse_ts(line):
    m = re.match(r"^(\d\d)-(\d\d)\s+(\d\d):(\d\d):(\d\d)\.(\d{3})", line)
    if not m:
        return None
    mo, d, h, mi, s, ms = map(int, m.groups())
    target = (start + end) / 2.0
    best = None
    for year in (base_year - 1, base_year, base_year + 1):
        try:
            t = datetime.datetime(year, mo, d, h, mi, s, ms * 1000).timestamp()
        except ValueError:
            continue
        if best is None or abs(t - target) < abs(best - target):
            best = t
    return best

def line_pid(line):
    m = re.match(r"^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d{3}\s+(\d+)\s+\d+\s+[IWE]\s+", line)
    return m.group(1) if m else ""

lines = open(log_path, encoding="utf-8", errors="replace").read().splitlines()
stamped = [t for t in (parse_ts(l) for l in lines) if t is not None]
presence = [l for l in lines if "ANCHOR_PRESENCE " in l]
matching = []
bad_presence = 0
for line in presence:
    if line_pid(line) != pid:
        continue
    ts = parse_ts(line)
    ok = (
        "present=true" in line and "verificationOk=true" in line and "state=PRESENT" in line
        and field(line, "surfaceId") == surface_id
        and field(line, "source") == source
        and field(line, "anchorUuid") == anchor
    )
    if ok and ts is not None:
        matching.append((ts, line))
    else:
        bad_presence += 1
matching.sort()
times = [t for t, _ in matching]
pre = sum(1 for t in times if t < start)
hold_times = [t for t in times if start <= t <= end]
end_move = sum(1 for t in times if end < t < move)
post_times = [t for t in times if t >= move]
points = [start] + hold_times + [end]
gaps = [points[i + 1] - points[i] for i in range(len(points) - 1)]
max_gap = max(gaps) if gaps else None
coverage_ok = bool(hold_times) and max_gap is not None and max_gap <= CADENCE + TOLERANCE
deltas = [round(times[i + 1] - times[i], 3) for i in range(len(times) - 1)]
hold_deltas = [round(hold_times[i + 1] - hold_times[i], 3) for i in range(len(hold_times) - 1)]

def fatal_for_pid(path):
    count = 0
    source_lines = open(path, encoding="utf-8", errors="replace").read().splitlines()
    for line in source_lines:
        if "FATAL EXCEPTION" not in line:
            continue
        m = re.match(r"^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d{3}\s+(\d+)\s+", line)
        if m:
            if m.group(1) == pid:
                count += 1
        else:
            count += 1
    return count

fatal_full = fatal_for_pid(full_path)
fatal_app = fatal_for_pid(log_path)
all_ok = bad_presence == 0 and bool(matching)
post_ok = len(post_times) >= 1 and bad_presence == 0

print("log_first_ts=%.3f" % min(stamped) if stamped else "log_first_ts=NaN")
print("log_last_ts=%.3f" % max(stamped) if stamped else "log_last_ts=NaN")
print("log_first_epoch=%d" % int(min(stamped)) if stamped else "log_first_epoch=-1")
print("log_last_epoch=%d" % int(max(stamped)) if stamped else "log_last_epoch=-1")
print("watchdog_checks=%d" % len(matching))
print("watchdog_expected_window=%s" % surface_id)
print("watchdog_expected_source=%s" % source)
print("watchdog_expected_anchor=%s" % anchor)
print("watchdog_window_pre=%d" % pre)
print("watchdog_window_hold=%d" % len(hold_times))
print("watchdog_window_end_move=%d" % end_move)
print("watchdog_window_post=%d" % len(post_times))
print("watchdog_post_move_checks=%d" % len(post_times))
print("watchdog_bad_presence=%d" % bad_presence)
print("watchdog_cadence_s=%.1f" % CADENCE)
print("watchdog_gap_tolerance_s=%.1f" % TOLERANCE)
print("watchdog_max_window_gap_s=%s" % ("NaN" if max_gap is None else "%.2f" % max_gap))
print("watchdog_min_gap_s=%s" % ("NaN" if not deltas else "%.2f" % min(deltas)))
print("watchdog_max_gap_s=%s" % ("NaN" if not deltas else "%.2f" % max(deltas)))
print("watchdog_avg_gap_s=%s" % ("NaN" if not deltas else "%.3f" % ((times[-1] - times[0]) / (len(times) - 1) if len(times) > 1 else 0)))
print("watchdog_hold_max_gap_s=%s" % ("NaN" if not hold_deltas else "%.2f" % max(hold_deltas)))
print("watchdog_all_positive_same_anchor_source=%s" % ("true" if all_ok else "false"))
print("watchdog_post_move_positive_same_anchor_source=%s" % ("true" if post_ok else "false"))
print("watchdog_coverage_continuous=%s" % ("true" if coverage_ok else "false"))
print("log_timestamps_cover_window=%s" % ("true" if coverage_ok else "false"))
print("log_last_gap_to_end_epoch_s=%.3f" % ((max(times) - end) if times else 0))
print("log_span_seconds=%.3f" % ((max(times) - min(times)) if len(times) > 1 else 0))
print("fatal_exception_pid_app_log=%d" % fatal_app)
print("fatal_exception_pid_full_device_log=%d" % fatal_full)
PY
)"
printf '%s\n' "$PY_OUT" > "$STAGE_DIR/analysis.env"
cat "$STAGE_DIR/metadata.base" > "$STAGE_DIR/metadata.raw.txt"
printf '%s\n' "$PY_OUT" >> "$STAGE_DIR/metadata.raw.txt"
# shellcheck disable=SC1090
source "$STAGE_DIR/analysis.env"

sanitize_publish "$TMP_DIR/raw-presence.log" "$STAGE_DIR/metadata.raw.txt" "$STAGE_DIR"

[ "$LOSS_APP" = "0" ] || { echo "LOSS APP"; exit 7; }
[ "$LOSS_FULL" = "0" ] || { echo "LOSS FULL"; exit 8; }
[ "$PID_OK" = "true" ] || { echo "PID CHANGED"; exit 9; }
[ "$fatal_exception_pid_app_log" = "0" ] && [ "$fatal_exception_pid_full_device_log" = "0" ] || { echo "FATAL EXCEPTION OF PID"; exit 15; }
[ "$watchdog_checks" -ge 18 ] || { echo "TOO FEW WATCHDOG CHECKS"; exit 10; }
[ "$watchdog_all_positive_same_anchor_source" = "true" ] || { echo "WATCHDOG NOT ALL POSITIVE"; exit 11; }
[ "$watchdog_coverage_continuous" = "true" ] && [ "$log_timestamps_cover_window" = "true" ] || { echo "LOG DOES NOT COVER WINDOW"; exit 12; }
[ "$THIRD_DIFFERS" = "true" ] || { echo "THIRD CAPTURE NOT DIFFERENT"; exit 13; }
[ "$watchdog_post_move_positive_same_anchor_source" = "true" ] || { echo "POST MOVE WATCHDOG MISSING"; exit 14; }

(cd "$STAGE_DIR" && shasum -a 256 bedroom-seat-hold-start.jpg bedroom-seat-hold-end.jpg bedroom-seat-hold-after-move.jpg bedroom-seat-hold.log metadata.txt | sort -k2 > SHA256SUMS)
(cd "$STAGE_DIR" && shasum -a 256 -c SHA256SUMS >/dev/null) || { echo "STAGE MANIFEST INVALID"; exit 16; }

# Single atomic publication of the validated set; previous output stays intact on any failure.
publish_set() {
  local parent tmp_new old name entry
  parent="$(cd "$(dirname "$OUT_DIR")" && pwd)"
  tmp_new="$(mktemp -d "${parent}/.hold-publish.XXXXXX")" || return 1
  chmod 700 "$tmp_new"
  if [ -d "$OUT_DIR" ]; then
    shopt -s nullglob dotglob
    for entry in "$OUT_DIR"/*; do
      name="${entry##*/}"
      case "$name" in
        bedroom-seat-hold-start.jpg|bedroom-seat-hold-end.jpg|bedroom-seat-hold-after-move.jpg|bedroom-seat-hold.log|metadata.txt|SHA256SUMS) ;;
        *) cp -p "$entry" "$tmp_new/" || { rm -rf "$tmp_new"; return 1; } ;;
      esac
    done
    shopt -u nullglob dotglob
  fi
  cp "$STAGE_DIR/bedroom-seat-hold-start.jpg" "$STAGE_DIR/bedroom-seat-hold-end.jpg" \
     "$STAGE_DIR/bedroom-seat-hold-after-move.jpg" "$STAGE_DIR/bedroom-seat-hold.log" \
     "$STAGE_DIR/metadata.txt" "$STAGE_DIR/SHA256SUMS" "$tmp_new/" || { rm -rf "$tmp_new"; return 1; }
  old="${parent}/.hold-old-$$"
  rm -rf "$old"
  if [ -d "$OUT_DIR" ]; then mv "$OUT_DIR" "$old" || { rm -rf "$tmp_new"; return 1; }; fi
  if ! mv "$tmp_new" "$OUT_DIR"; then
    if [ -d "$old" ]; then mv "$old" "$OUT_DIR"; fi
    rm -rf "$tmp_new"
    return 1
  fi
  rm -rf "$old"
  return 0
}
publish_set || { echo "PUBLICATION FAILED"; exit 17; }

# Local restricted retention of the minimal raw inputs for both transformations (outside repo).
RAW_RETENTION_DIR="${SPATIALSPEC_RAW_RETENTION_DIR:-${HOME:-/tmp}/.local/share/spatialspec/hold-raw}"
case "$RAW_RETENTION_DIR" in
  "$ROOT"|"$ROOT"/*) echo "ERROR: raw retention directory must stay outside the repository" >&2; exit 26 ;;
esac
(umask 077; mkdir -p "$RAW_RETENTION_DIR"; chmod 700 "$RAW_RETENTION_DIR")
RAW_DIR_ABS="$(cd "$RAW_RETENTION_DIR" && pwd)"
case "$RAW_DIR_ABS" in
  "$ROOT"|"$ROOT"/*) echo "ERROR: raw retention directory must stay outside the repository" >&2; exit 26 ;;
esac
cp "$TMP_DIR/raw-presence.log" "$RAW_DIR_ABS/bedroom-seat-hold.raw.log"
chmod 600 "$RAW_DIR_ABS/bedroom-seat-hold.raw.log"
cp "$STAGE_DIR/metadata.raw.txt" "$RAW_DIR_ABS/metadata.raw.txt"
chmod 600 "$RAW_DIR_ABS/metadata.raw.txt"
echo "raw_retention_dir=$RAW_DIR_ABS"

cat "$OUT_DIR/metadata.txt"
echo "--- SHA256SUMS ---"; cat "$OUT_DIR/SHA256SUMS"
echo "ALL CRITERIA PASSED"
