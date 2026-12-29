#!/usr/bin/env bash
# G5 E10-E16 contract suite: 15 negative cases, positive controls, year-2027 and
# Dec 31 -> Jan 1 crossing. Bash 3.2 compatible; no emulator or device involved.
set -u
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
REPO="$ROOT"
WALK="$REPO/scripts/judge-walkthrough.sh"
HOLD="$REPO/scripts/hold-bedroom-stability.sh"
VALIDATOR="$REPO/scripts/tests/validate-capture-manifest.py"
JOURNAL_VALIDATOR="$REPO/scripts/tests/validate-journal.py"
CWORK="$(mktemp -d "${TMPDIR:-/tmp}/pico-contracts.XXXXXX")"
trap 'rm -rf "$WORK" "$CWORK"' EXIT
FAILS=0

check() {
  local name="$1" ok="$2" detail="$3"
  if [[ "$ok" == "1" ]]; then echo "PASS $name"; else echo "FAIL $name: $detail"; FAILS=$((FAILS + 1)); fi
}

# ------------------------------------------------------------------ W contracts
MOCKGEN="$CWORK/walkthrough-mocks.sh"
python3 - "$REPO/scripts/tests/test-judge-walkthrough.sh" "$MOCKGEN" "$REPO" <<'PYGEN'
import sys
src, dst, repo = sys.argv[1], sys.argv[2], sys.argv[3]
text = open(src, encoding="utf-8").read().split("# 1) C8")[0]
text = text.replace('ROOT="$(cd "$(dirname "$0")/../.." && pwd)"', 'ROOT="' + repo + '"')
open(dst, "w", encoding="utf-8").write(text)
PYGEN
# shellcheck disable=SC1090
source "$MOCKGEN"
trap 'rm -rf "$WORK" "$CWORK"' EXIT

reset_w() {
  : > "$MOCK_CALLS"; : > "$MOCK_UNINSTALL"; : > "$MOCK_LOGCAT_FILE"
  rm -f "$MOCK_DIR/capture-count" "$MOCK_DIR/audio-muted" "$MOCK_DIR/hold-slept" "$MOCK_DIR/left-seat"
}

# W positive witness: the full simulated route still publishes.
OUTW="$CWORK/w-ok"; mkdir -p "$OUTW"
write_seed; reset_w
set +e
"$WALK" --apk "$APK" --out-dir "$OUTW" > "$CWORK/wok.out" 2>&1
rc=$?
set -e
if [[ $rc -eq 0 && -f "$OUTW/judge-walkthrough.log" ]] \
  && grep -q 'ANCHOR_PRESENCE_TRACKING stopped managers=mesh' "$OUTW/judge-walkthrough.log" \
  && grep -q 'presence tracking session check: OK started=mesh stopped=mesh' "$OUTW/judge-walkthrough.log" \
  && grep -q 'isolation=AVIONICS_BAY+CORE_MANIFOLD' "$OUTW/judge-walkthrough.log"; then
  check "W positive simulated route publishes fresh ALPHA verdict and stopped mesh" 1 ""
else
  check "W positive simulated route publishes fresh ALPHA verdict and stopped mesh" 0 "rc=$rc out=$(tail -4 "$CWORK/wok.out" | tr '\n' ' ')"
fi

# W stale stop only after Float Stage must fail.
OUTS="$CWORK/w-stop"; mkdir -p "$OUTS"
write_seed
printf '12-18 20:00:00.001  31415  31415 I SpatialSpecStage: ANCHOR_PRESENCE_TRACKING stopped managers=\n' >> "$MOCK_LOGCAT_SEED"
reset_w
set +e
MOCK_NO_TRACKING_STOPPED=1 "$WALK" --apk "$APK" --out-dir "$OUTS" > "$CWORK/wstop.out" 2>&1
rc=$?
set -e
if [[ $rc -ne 0 && ! -f "$OUTS/judge-walkthrough.log" ]]; then
  check "W stale stop only rejected" 1 ""
else
  check "W stale stop only rejected" 0 "rc=$rc pub=$(ls "$OUTS" 2>/dev/null | tr '\n' ' ')"
fi

# W scale drift during hold must fail.
OUTD="$CWORK/w-drift"; mkdir -p "$OUTD"
write_seed; reset_w
set +e
REVIEW_DRIFT=1 "$WALK" --apk "$APK" --out-dir "$OUTD" > "$CWORK/wdrift.out" 2>&1
rc=$?
set -e
if [[ $rc -ne 0 && ! -f "$OUTD/judge-walkthrough.log" ]] && grep -q 'verdict scale drifted\|hold verification failed' "$CWORK/wdrift.out"; then
  check "W scale drift rejected" 1 ""
else
  check "W scale drift rejected" 0 "rc=$rc out=$(tail -3 "$CWORK/wdrift.out" | tr '\n' ' ')"
fi

# W missing tracked archive log on destination must fail before replacement.
DUMMY="$CWORK/w-dummy"
mkdir -p "$DUMMY/evidence/runs/old"
printf 'untracked log fixture' > "$DUMMY/evidence/runs/old/01.jpg"
( cd "$DUMMY" && git init -q && git add evidence >/dev/null 2>&1 )
write_seed; reset_w
set +e
"$WALK" --apk "$APK" --out-dir "$DUMMY/evidence" > "$CWORK/wgit.out" 2>&1
rc=$?
set -e
if [[ $rc -ne 0 && ! -f "$DUMMY/evidence/judge-walkthrough.log" ]]; then
  check "W missing tracked archive log rejected" 1 ""
else
  check "W missing tracked archive log rejected" 0 "rc=$rc"
fi
set +e
python3 "$VALIDATOR" --stage-dir "$DUMMY/evidence" --repo-dir "$DUMMY/evidence" "$DUMMY/evidence/judge-walkthrough.log" 01-livingroom-onboarding > "$CWORK/vgit1.out" 2> "$CWORK/vgit1.err"
rc=$?
set -e
if [[ $rc -ne 0 ]] && grep -q 'archived run runs/old/ has no tracked judge-walkthrough.log' "$CWORK/vgit1.err"; then
  check "validator destination index reports missing tracked archive journal" 1 ""
else
  check "validator destination index reports missing tracked archive journal" 0 "rc=$rc err=$(cat "$CWORK/vgit1.err")"
fi
printf 'journal' > "$DUMMY/evidence/runs/old/judge-walkthrough.log"
( cd "$DUMMY" && git add -f evidence/runs/old/judge-walkthrough.log >/dev/null 2>&1 )
set +e
python3 "$VALIDATOR" --stage-dir "$DUMMY/evidence" --repo-dir "$DUMMY/evidence" "$DUMMY/evidence/judge-walkthrough.log" 01-livingroom-onboarding > "$CWORK/vgit2.out" 2> "$CWORK/vgit2.err"
set -e
if ! grep -q 'has no tracked judge-walkthrough.log' "$CWORK/vgit2.err"; then
  check "validator tracked archive journal witness clears the Git error" 1 ""
else
  check "validator tracked archive journal witness clears the Git error" 0 "err=$(cat "$CWORK/vgit2.err")"
fi

# W clear_logcat failure with stale PID 11111 far token only must fail.
cp "$BIN/adb" "$CWORK/adb.bak"
python3 - "$BIN/adb" <<'PYADB'
import sys
p = sys.argv[1]
s = open(p, encoding="utf-8").read()
needle = '      : > "$MOCK_LOGCAT_FILE"\n      : > "$MOCK_DIR/current.log"'
assert needle in s
s = s.replace(needle, needle + '\n      exit 1', 1)
open(p, "w", encoding="utf-8").write(s)
PYADB
write_seed
echo '12-18 19:59:59.000  11111  11111 I SpatialSpecSurface: SpatialSpecSurface DECISION source=REFERENCE_FALLBACK discovery=TABLE_TOO_FAR' >> "$MOCK_LOGCAT_SEED"
reset_w
set +e
"$WALK" --apk "$APK" --out-dir "$CWORK/w-stale" > "$CWORK/wstale.out" 2>&1
rc=$?
set -e
cp "$CWORK/adb.bak" "$BIN/adb"; chmod +x "$BIN/adb"
if [[ $rc -ne 0 && ! -f "$CWORK/w-stale/judge-walkthrough.log" ]]; then
  check "W clear error, stale far token PID 11111 only rejected" 1 ""
else
  check "W clear error, stale far token PID 11111 only rejected" 0 "rc=$rc"
fi

# Validator must treat git ls-files errors inside a repository as fatal.
STG="$CWORK/vstage"; mkdir -p "$STG"
printf 'fake-jpeg\n' > "$STG/01-test.jpg"
h="$(shasum -a 256 "$STG/01-test.jpg" | awk '{print $1}')"; b="$(wc -c < "$STG/01-test.jpg" | tr -d ' ')"
printf 'capture 01-test.jpg bytes=%s sha256=%s\n' "$b" "$h" > "$STG/judge-walkthrough.log"
printf '%s  01-test.jpg\n' "$h" > "$STG/SHA256SUMS"
FAKEG="$CWORK/fakegit"; mkdir -p "$FAKEG"
cat > "$FAKEG/git" <<'GITW'
#!/usr/bin/env bash
root=""
if [[ "${1:-}" == "-C" ]]; then root="$2"; shift 2; fi
case "${1:-}" in
  rev-parse) exec /usr/bin/git -C "$root" rev-parse --show-toplevel ;;
  ls-files) echo "fatal: simulated ls-files failure" >&2; exit 128 ;;
  *) exec /usr/bin/git "$@" ;;
esac
GITW
chmod +x "$FAKEG/git"
set +e
PATH="$FAKEG:$PATH" python3 "$VALIDATOR" --stage-dir "$STG" --repo-dir "$DUMMY" "$STG/judge-walkthrough.log" 01-test > "$CWORK/vfatal.out" 2> "$CWORK/vfatal.err"
rc=$?
set -e
if [[ $rc -ne 0 && ! -s "$CWORK/vfatal.err" ]] || { [[ $rc -ne 0 ]] && ! grep -qi 'skipped' "$CWORK/vfatal.err"; }; then
  if [[ $rc -ne 0 ]] && grep -qi 'git ls-files failed' "$CWORK/vfatal.err"; then
    check "validator treats git ls-files failure as fatal inside repo" 1 ""
  else
    check "validator treats git ls-files failure as fatal inside repo" 0 "rc=$rc err=$(cat "$CWORK/vfatal.err")"
  fi
else
  check "validator treats git ls-files failure as fatal inside repo" 0 "rc=$rc err=$(cat "$CWORK/vfatal.err")"
fi

# W with a relative --out-dir from a disposable Git repository root must index the new archive journal.
WREL="$CWORK/w-rel-repo"
mkdir -p "$WREL/scripts/lib" "$WREL/scripts/tests"
cp "$WALK" "$WREL/scripts/judge-walkthrough.sh"
cp "$REPO/scripts/lib/emulator-guards.sh" "$WREL/scripts/lib/emulator-guards.sh"
cp "$REPO/scripts/tests/validate-capture-manifest.py" "$WREL/scripts/tests/validate-capture-manifest.py"
cp "$REPO/scripts/tests/validate-journal.py" "$WREL/scripts/tests/validate-journal.py"
chmod +x "$WREL/scripts/judge-walkthrough.sh"
printf '*.log\n' > "$WREL/.gitignore"
git -C "$WREL" init -q
write_seed; reset_w
set +e
( cd "$WREL" && "$WREL/scripts/judge-walkthrough.sh" --apk "$APK" --out-dir docs/evidence/judge-walkthrough ) > "$CWORK/wrel.out" 2> "$CWORK/wrel.err"
rc=$?
set -e
tracked_rel_log="$(git -C "$WREL" ls-files | grep -E '^docs/evidence/judge-walkthrough/runs/[^/]+/judge-walkthrough\.log$' | head -1 || true)"
skipped_rel="$(cat "$CWORK/wrel.out" "$CWORK/wrel.err" | grep -c 'archive journal tracking check skipped' || true)"
if [[ $rc -eq 0 && -n "$tracked_rel_log" && "$skipped_rel" -eq 0 ]]; then
  check "W relative out-dir from disposable Git root indexes archive journal" 1 ""
else
  check "W relative out-dir from disposable Git root indexes archive journal" 0 "rc=$rc tracked=${tracked_rel_log:-none} skipped=$skipped_rel out=$(tail -4 "$CWORK/wrel.out" | tr '\n' ' ') err=$(tail -4 "$CWORK/wrel.err" | tr '\n' ' ')"
fi

# ------------------------------------------------------------------ H contracts
HMOCK="$CWORK/hold-bin"; mkdir -p "$HMOCK"
cat > "$HMOCK/aapt2" <<'AAPT'
#!/usr/bin/env bash
if [[ "$*" == *"invalid.apk"* ]]; then echo "bad apk" >&2; exit 1; fi
printf '%s\n' "package: name='com.yannabadie.spatialspeccopilot' versionCode='3' versionName='1.2'" "application-debuggable"
AAPT
cat > "$HMOCK/adb" <<'ADBH'
#!/usr/bin/env bash
echo "$*" >> "$FX/calls"
if [[ "${1:-}" == "-s" ]]; then shift 2; fi
cmd="${1:-}"; shift || true
case "$cmd" in
  shell)
    sub="${1:-}"; shift || true
    case "$sub" in
      getprop)
        key="${1:-}"
        if [[ "$key" == "ro.kernel.qemu" || "$key" == "ro.boot.qemu" ]]; then echo 1; else echo PICO; fi ;;
      pidof) echo 10361 ;;
      dumpsys)
        if [[ "${1:-}" == "package" ]]; then
          printf '%s\n' "Packages:" "  Package [com.yannabadie.spatialspeccopilot] (abc):" "    versionCode=3 minSdk=35 targetSdk=35" "    versionName=1.2" "    pkgFlags=[ DEBUGGABLE HAS_CODE ALLOW_CLEAR_USER_DATA ]"
        elif [[ "${1:-}" == "audio" ]]; then
          if [[ "${CASE:-control}" == "audio" ]]; then
            printf '%s\n' "- STREAM_MUSIC:" "   Muted: false" "- STREAM_OTHER:" "   Muted: true"
          else
            printf '%s\n' "- STREAM_MUSIC:" "   Muted: true" "   Muted Internally: false" "   streamVolume:0"
          fi
        elif [[ "${1:-}" == "activity" ]]; then echo "topResumedActivity=SpatialSpec"; fi ;;
      pm)
        if [[ "${1:-}" == "path" ]]; then echo "package:/data/app/com.yannabadie.spatialspeccopilot/base.apk"; exit 0; fi
        if [[ "${1:-}" == "revoke" ]]; then if [[ "${CASE:-}" == "install" ]]; then exit 1; fi; exit 0; fi ;;
      cmd)
        if [[ "${1:-}" == "audio" ]]; then
          if [[ "${2:-}" == "adj-mute" ]]; then exit 0; fi
          if [[ "${2:-}" == "get-stream-volume" ]]; then echo "AudioManager.getStreamVolume(3) -> 0"; exit 0; fi
        fi ;;
      ps) echo "02:11" ;;
    esac ;;
  uninstall) if [[ "${CASE:-}" == "install" ]]; then exit 1; fi ;;
  logcat)
    if [[ "$*" == *"-c"* ]]; then exit 0; fi
    cat "$FX/seed" ;;
  exec-out) exit 0 ;;
esac
exit 0
ADBH
cat > "$HMOCK/date" <<'DATEH'
#!/usr/bin/env bash
v="$(cat "$FX/time")"
if [[ "${1:-}" == "+%s" ]]; then echo "$v"; else exec /bin/date -r "$v" "$@"; fi
DATEH
cat > "$HMOCK/sleep" <<'SLEEPH'
#!/usr/bin/env bash
case "${1:-}" in
  100) echo "${FX_END_EPOCH:-0}" > "$FX/time" ;;
  0.5) if [[ "${CASE:-}" == "far" && ! -f "$FX/jumped" ]]; then touch "$FX/jumped"; echo $(( $(cat "$FX/time") + 30 )) > "$FX/time"; fi ;;
esac
exit 0
SLEEPH
cat > "$HMOCK/sips" <<'SIPSH'
#!/usr/bin/env bash
if [[ "${CASE:-control}" == "stale" ]]; then exit 1; fi
prev=""; inp=""; out=""
for arg in "$@"; do
  if [[ "$prev" == "--out" ]]; then out="$arg"; fi
  if [[ "$arg" == "--out" ]]; then inp="$prev"; fi
  prev="$arg"
done
cp "$inp" "$out"
SIPSH
cat > "$HMOCK/pico-cli" <<'PICOH'
#!/usr/bin/env bash
echo "$*" >> "$FX/pico-calls"
case "${1:-}" in
  --version) echo "pico-cli/1.0.0" ;;
  app) if [[ "${2:-}" == "launch" ]]; then rm -f "$FX/tools"; fi ;;
  emulator) exit 0 ;;
  camera)
    if [[ "${2:-}" == "move" ]]; then
      if [[ "${CASE:-control}" == "metadata" ]]; then
        echo '{"status":"SUCCESS","path":"/Volumes/Fixtures/demo.png","host":"qa.example.org"}'
      else
        echo '{"status":"SUCCESS"}'
      fi
    fi ;;
  capture)
    out=""; prev=""
    for arg in "$@"; do if [[ "$prev" == "--out" ]]; then out="$arg"; fi; prev="$arg"; done
    case "$out" in *after-move.png) cp "$FX/after" "$out" ;; *) cp "$FX/before" "$out" ;; esac ;;
  interact)
    # The panels are not there before the switch is on. The switch is no button, and its name is also a text beside it.
    panels=""
    if [[ -f "$FX/tools" ]]; then panels=',{"name":"Dismiss","node":"a","role":"Button","actionId":"a0"},{"name":"Advanced","node":"d","role":"Button","actionId":"d0"},{"name":"ALPHA","node":"e","role":"Button","actionId":"e0"},{"name":"Apply plan","node":"f","role":"Button","actionId":"f0"}'; fi
    if [[ "${2:-}" == "query" ]]; then
      echo '{"data":{"controls":[{"name":"Place it on my table","node":"b","role":"Button","actionId":"b0"},{"name":"Allow","node":"c","role":"Button","actionId":"c0"},{"name":"Engineer’s tools","node":"t","role":"Text","actions":[]},{"name":"Engineer’s tools","node":"s","role":"Switch","actions":[{"key":"click","id":16}]}'"$panels"']}}'
    else
      case "$*" in
        *"--node s --action-id 16"*) touch "$FX/tools" ;;
        *"--node t "*) exit 1 ;;
      esac
    fi ;;
esac
exit 0
PICOH
chmod +x "$HMOCK"/*
printf 'test-screen-before' > "$CWORK/hold-before.bin"
printf 'test-screen-after' > "$CWORK/hold-after.bin"
printf 'Not a valid APK' > "$CWORK/invalid.apk"

python3 - "$REPO" "$CWORK/cases.tsv" <<'PYCASES'
import datetime
import os
import sys
repo, out_tsv = sys.argv[1], sys.argv[2]
os.environ["TZ"] = "Europe/Paris"
try:
    import time as _t
    _t.tzset()
except Exception:
    pass
pub_log = os.path.join(repo, "docs/evidence/stability-90s/bedroom-seat-hold.log")
rows = [l for l in open(pub_log, encoding="utf-8").read().splitlines() if "ANCHOR_PRESENCE " in l]

def fmt(t):
    dt = datetime.datetime.fromtimestamp(t)
    return dt.strftime("%m-%d %H:%M:%S.") + ("%03d" % (dt.microsecond // 1000))

def make_rows_from_epochs(start_epoch):
    times = [start_epoch - 3.0, start_epoch - 1.0]
    t = start_epoch + 2.0
    while t <= start_epoch + 99.0:
        times.append(t)
        t += 5.0
    times.append(start_epoch + 102.52)
    times.append(start_epoch + 105.5)
    times.append(start_epoch + 110.5)
    out = []
    for ts in times:
        out.append(f"{fmt(ts)}  10361  10361 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=SURFACE-01 source=MESH_ANCHOR anchorUuid=ANCHOR-01 present=true verificationOk=true state=PRESENT origin=loaded-anchor")
    return out

start_2026 = 1797687356  # 2026-12-19 14:35:56 CET
start_2027 = 1829223356  # 2027-12-19 14:35:56 CET
# 2026-12-31 23:57:30 CET -> crosses Jan 1 2027
jan1_start = int(datetime.datetime(2026, 12, 31, 23, 57, 30).timestamp())
seat = "SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE source=MESH_ANCHOR surfaceId=SURFACE-01 anchorUuid=ANCHOR-01 tableY=0.743 center=(0.106,-1.629) size=(0.318,0.318) pivotY=0.933 assemblyScale=1.0 discovery=TABLE_READY candidates=1 viewer=(0.0,-0.25599998) poseAvailable=true contourPoints=32 permission=GRANTED fallbackReason=NONE"
prefix = [
    "12-19 14:35:50.000  10361  10361 I SpatialSpecStage: ORBITAL-DOCK-M4 mesh pipeline ready: USDZ PBR 5/5",
    "12-19 14:35:50.100  10361  10361 I SpatialSpecStage: DECISION source=REFERENCE_FALLBACK",
    "12-19 14:35:50.200  10361  10361 I SpatialSpecSurface: SpatialSpecSurface DECISION source=REFERENCE_FALLBACK discovery=TABLE_TOO_FAR nearestTable=3.4 m",
    "12-19 14:35:50.300  10361  10361 I SpatialSpecStage: " + seat,
    "12-19 14:35:50.350  10361  10361 I SpatialSpecStage: SCENE_VERDICT tone=RED visible=true isolation=none section=false scale=1.0 action=SET_ENGINEER_TOOLS(true) pending=false activeCase=none",
    "12-19 14:35:50.400  10361  10361 I SpatialSpecStage: DIAGNOSIS action=PROPOSE_DIAGNOSIS(ALPHA, status=CANDIDATE, rules=2) decision=PROPOSED caseId=ALPHA",
    "12-19 14:35:50.500  10361  10361 I SpatialSpecStage: DIAGNOSIS action=CONFIRM_DIAGNOSIS() decision=APPLIED caseId=ALPHA",
    "12-19 14:35:50.600  10361  10361 I SpatialSpecStage: SCENE_VERDICT tone=RED visible=true isolation=AVIONICS_BAY+CORE_MANIFOLD section=false scale=0.65 action=CONFIRM_DIAGNOSIS()",
]
cases = []
def add(name, seed_rows, start_epoch, prefix_override=None):
    cases.append((name, seed_rows, start_epoch, prefix if prefix_override is None else prefix_override))

add("control", rows, start_2026)
add("year-2027", rows, start_2027)
add("jan1", make_rows_from_epochs(jan1_start), jan1_start)
empty_rows = [rows[0].replace("14:35:53.371", "14:34:%02d.371" % i) for i in range(40, 58)] + rows[-2:]
add("empty-window", empty_rows, start_2026)
add("wrong-pid", [r.replace("10361", "9001").replace("ANCHOR-01", "ANCHOR-99") for r in rows], start_2026)
add("fatal", rows + ["FATAL EXCEPTION"], start_2026)
add("loss", rows + ["SURFACE_LOST"], start_2026)
add("metadata", rows, start_2026)
add("audio", rows, start_2026)
add("install", rows, start_2026)
add("invalid-apk", rows, start_2026)
far_prefix = [p for p in prefix if "discovery=TABLE_TOO_FAR" not in p]
add("far", rows, start_2026, far_prefix)
add("stale", rows, start_2026)

with open(out_tsv, "w", encoding="utf-8") as fh:
    for name, seed_rows, start_epoch, pre in cases:
        fh.write("\t".join([name, str(start_epoch), str(start_epoch + 102), "|".join(pre) + "@@" + "@@".join(seed_rows)]) + "\n")
PYCASES

run_hold_case() {
  local name="$1" start_epoch="$2" end_epoch="$3" seed_spec="$4" apk_override="${5:-}" keep_out="${6:-}"
  local cdir="$CWORK/h-$name"
  if [[ "$keep_out" != "keep" ]]; then rm -rf "$cdir"; fi
  mkdir -p "$cdir/fx" "$cdir/out" "$cdir/home" "$cdir/tmp"
  local fx="$cdir/fx"
  cp "$CWORK/hold-before.bin" "$fx/before"
  cp "$CWORK/hold-after.bin" "$fx/after"
  python3 - "$seed_spec" "$fx/seed" <<'PYSEED'
import sys
pre, rows = sys.argv[1].split("@@", 1)
lines = pre.split("|") + [r for r in rows.split("@@") if r]
open(sys.argv[2], "w", encoding="utf-8").write("\n".join(lines) + "\n")
PYSEED
  echo "$start_epoch" > "$fx/time"
  : > "$fx/calls"; : > "$fx/pico-calls"
  local apk="$APK"
  if [[ -n "$apk_override" ]]; then apk="$apk_override"; fi
  local rc=0
  env PATH="$HMOCK:/usr/bin:/bin" HOME="$cdir/home" FX="$fx" CASE="$name" TZ="Europe/Paris" \
    TMPDIR="$cdir/tmp" PICO_CLI_BIN="$HMOCK/pico-cli" ADB_BIN="$HMOCK/adb" \
    AAPT2_BIN="$HMOCK/aapt2" FX_END_EPOCH="$end_epoch" \
    "$HOLD" --apk "$apk" --out-dir "$cdir/out" > "$cdir/stdout" 2> "$cdir/stderr" || rc=$?
  echo "$rc" > "$cdir/rc"
  cp -R "$cdir" "$CWORK/last-$name"
}

while IFS=$'\t' read -r cname cstart cend cseed; do
  if [[ "$cname" == "stale" ]]; then
    cdir="$CWORK/h-stale"; mkdir -p "$cdir/out"
    printf 'old-start' > "$cdir/out/bedroom-seat-hold-start.jpg"
    printf 'old-end' > "$cdir/out/bedroom-seat-hold-end.jpg"
    printf 'old-after' > "$cdir/out/bedroom-seat-hold-after-move.jpg"
    h_before="$(cd "$cdir/out" && shasum -a 256 *.jpg | shasum -a 256 | awk '{print $1}')"
    run_hold_case "$cname" "$cstart" "$cend" "$cseed" "" keep
    h_after="$(cd "$cdir/out" && shasum -a 256 *.jpg | shasum -a 256 | awk '{print $1}')"
    rc="$(cat "$cdir/rc")"
    if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" && "$h_before" == "$h_after" ]]; then
      check "H stale conversion fails while preserving previous output" 1 ""
    else
      check "H stale conversion fails while preserving previous output" 0 "rc=$rc manifest=$(ls "$cdir/out" | tr '\n' ' ')"
    fi
  elif [[ "$cname" == "invalid-apk" ]]; then
    run_hold_case "$cname" "$cstart" "$cend" "$cseed" "$CWORK/invalid.apk" ""
    cdir="$CWORK/h-$cname"; rc="$(cat "$cdir/rc")"
    if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" ]] && ! grep -q 'uninstall' "$cdir/fx/calls" && ! grep -q 'ALL CRITERIA PASSED' "$cdir/stdout"; then
      check "H invalid-apk" 1 ""
    else
      check "H invalid-apk" 0 "rc=$rc uninstall=$(grep -c uninstall "$cdir/fx/calls")"
    fi
  else
    run_hold_case "$cname" "$cstart" "$cend" "$cseed"
    cdir="$CWORK/h-$cname"; rc="$(cat "$cdir/rc")"
    case "$cname" in
      control|year-2027|jan1)
        ok=0
        if [[ "$rc" -eq 0 && -f "$cdir/out/SHA256SUMS" ]] && grep -q 'ALL CRITERIA PASSED' "$cdir/stdout"; then ok=1; fi
        check "H $cname" "$ok" "rc=$rc tail=$(tail -1 "$cdir/stdout")" ;;
      metadata)
        ok=0
        if [[ "$rc" -eq 0 && -f "$cdir/out/SHA256SUMS" ]] && grep -q 'ALL CRITERIA PASSED' "$cdir/stdout" \
          && ! grep -q 'qa.example.org' "$cdir/out/metadata.txt" && ! grep -q '/Volumes/' "$cdir/out/metadata.txt" \
          && python3 "$JOURNAL_VALIDATOR" "$cdir/out/metadata.txt" "$cdir/home" "$REPO" >/dev/null 2>&1 \
          && python3 "$JOURNAL_VALIDATOR" "$cdir/out/bedroom-seat-hold.log" "$cdir/home" "$REPO" >/dev/null 2>&1; then ok=1; fi
        check "H metadata" "$ok" "rc=$rc meta=$(grep -c 'qa.example.org\|/Volumes/' "$cdir/out/metadata.txt" 2>/dev/null || echo 0)" ;;
      audio)
        ok=0
        if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" ]] && ! grep -q 'uninstall' "$cdir/fx/calls"; then ok=1; fi
        check "H audio" "$ok" "rc=$rc uninstall=$(grep -c uninstall "$cdir/fx/calls")" ;;
      install)
        ok=0
        if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" ]] && grep -q 'uninstall' "$cdir/fx/calls" && ! grep -q 'ALL CRITERIA PASSED' "$cdir/stdout"; then ok=1; fi
        check "H install" "$ok" "rc=$rc calls=$(tr '\n' ' ' < "$cdir/fx/calls" | cut -c1-120)" ;;
      far)
        ok=0
        if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" ]] && ! grep -q 'ALL CRITERIA PASSED' "$cdir/stdout"; then ok=1; fi
        check "H far" "$ok" "rc=$rc";;
      empty-window|wrong-pid|fatal|loss)
        ok=0
        if [[ "$rc" -ne 0 && ! -f "$cdir/out/SHA256SUMS" ]] && ! grep -q 'ALL CRITERIA PASSED' "$cdir/stdout"; then ok=1; fi
        check "H $cname" "$ok" "rc=$rc out=$(tail -1 "$cdir/stdout")";;
    esac
  fi
done < "$CWORK/cases.tsv"

# E16 sanitize-only replay from the retained minimal raw inputs is byte-identical.
CTRL="$CWORK/h-control"
RAW_DIR="$CTRL/home/.local/share/spatialspec/hold-raw"
if [[ -f "$RAW_DIR/bedroom-seat-hold.raw.log" && -f "$RAW_DIR/metadata.raw.txt" ]]; then
  replay="$CWORK/replay-out"; mkdir -p "$replay"
  rc=0
  bash "$HOLD" --sanitize-only "$RAW_DIR/bedroom-seat-hold.raw.log" "$RAW_DIR/metadata.raw.txt" "$replay" > "$CWORK/replay.out" 2>&1 || rc=$?
  dir_mode="$(stat -f '%Lp' "$RAW_DIR" 2>/dev/null || echo '?')"
  if [[ "$rc" -eq 0 ]] && cmp -s "$replay/bedroom-seat-hold.log" "$CTRL/out/bedroom-seat-hold.log" \
    && cmp -s "$replay/metadata.txt" "$CTRL/out/metadata.txt" && [[ "$dir_mode" == "700" ]]; then
    check "H sanitize-only consumes both documented raw inputs and reproduces both files" 1 ""
  else
    check "H sanitize-only consumes both documented raw inputs and reproduces both files" 0 "rc=$rc dir_mode=$dir_mode"
  fi
else
  check "H sanitize-only consumes both documented raw inputs and reproduces both files" 0 "missing retained raw inputs in $RAW_DIR"
fi

# E16 empty excerpt, prefix alias collision, and metadata leak rejection.
EMPTY="$CWORK/empty-raw.log"; printf '12-19 10:00:00.000  1  1 I SpatialSpecStage: other line\n' > "$EMPTY"
printf 'date_start_utc=x\n' > "$CWORK/meta-raw.txt"
set +e
bash "$HOLD" --sanitize-only "$EMPTY" "$CWORK/meta-raw.txt" "$CWORK/empty-out" > "$CWORK/empty.out" 2>&1
rc=$?
set -e
if [[ $rc -ne 0 ]]; then check "H sanitize-only refuses an empty presence excerpt" 1 ""; else check "H sanitize-only refuses an empty presence excerpt" 0 "rc=0"; fi

cat > "$CWORK/prefix-raw.log" <<'RAW'
12-19 10:00:00.000  1234  1234 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABC source=MESH_ANCHOR anchorUuid=11111111-2222-3333-4444-555555555555 present=true verificationOk=true state=PRESENT origin=loaded-anchor
12-19 10:00:05.000  1234  1234 I SpatialSpecStage: ANCHOR_PRESENCE surfaceId=PICO-MESH-ABCDEF source=MESH_ANCHOR anchorUuid=11111111-2222-3333-4444-555555555555 present=true verificationOk=true state=PRESENT origin=loaded-anchor
RAW
printf 'seat_state=SURFACE_STATE surfaceId=PICO-MESH-ABCDEF anchorUuid=11111111-2222-3333-4444-555555555555\n' > "$CWORK/prefix-meta.txt"
rc=0
bash "$HOLD" --sanitize-only "$CWORK/prefix-raw.log" "$CWORK/prefix-meta.txt" "$CWORK/prefix-out" > "$CWORK/prefix.out" 2>&1 || rc=$?
if [[ "$rc" -eq 0 ]] && grep -q 'SURFACE-01' "$CWORK/prefix-out/bedroom-seat-hold.log" \
  && grep -q 'SURFACE-02' "$CWORK/prefix-out/bedroom-seat-hold.log" \
  && ! grep -q 'SURFACE-01DEF' "$CWORK/prefix-out/bedroom-seat-hold.log" "$CWORK/prefix-out/metadata.txt" \
  && grep -q 'ANCHOR-01' "$CWORK/prefix-out/metadata.txt"; then
  check "H whole-token aliases avoid prefix collisions" 1 ""
else
  check "H whole-token aliases avoid prefix collisions" 0 "rc=$rc log=$(tr '\n' ' ' < "$CWORK/prefix-out/bedroom-seat-hold.log" 2>/dev/null)"
fi
printf 'seat_state=x host=qa.example.org path=/Volumes/Fixtures/demo.png\n' > "$CWORK/leak-meta.txt"
set +e
bash "$HOLD" --sanitize-only "$CWORK/prefix-raw.log" "$CWORK/leak-meta.txt" "$CWORK/leak-out" > "$CWORK/leak.out" 2>&1
rc=$?
set -e
if [[ $rc -ne 0 ]]; then check "H sanitize-only rejects path/domain leak in metadata" 1 ""; else check "H sanitize-only rejects path/domain leak in metadata" 0 "rc=0"; fi

if [[ $FAILS -eq 0 ]]; then echo "ALL PASS"; exit 0; else echo "SOME FAILED ($FAILS)"; exit 1; fi
