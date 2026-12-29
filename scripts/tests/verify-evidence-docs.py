#!/usr/bin/env python3
"""E17 verifier: relative Markdown links and numeric hold chronology in docs/evidence READMEs."""
import datetime
import hashlib
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
E = ROOT / "docs" / "evidence"
W = E / "judge-walkthrough"
H = E / "stability-90s"
errors = []

# 1. Relative links and SHA-256 tables in the three evidence READMEs.
for folder in (E, W, H):
    readme = folder / "README.md"
    if not readme.is_file():
        errors.append(f"missing README: {readme}")
        continue
    md = readme.read_text(encoding="utf-8")
    for target in re.findall(r"\]\(([^)]+)\)", md):
        if target.startswith(("http://", "https://", "#", "mailto:")):
            continue
        clean = target.split("#", 1)[0]
        if not clean:
            continue
        if not (folder / clean).exists():
            errors.append(f"broken relative link in {readme.relative_to(ROOT)}: {target}")
    for name, digest in re.findall(r"^\| `([^`]+)` \| `([0-9a-f]{64})`", md, re.M):
        path = folder / name
        if not path.is_file():
            errors.append(f"SHA row references missing file {name} in {readme.relative_to(ROOT)}")
        elif hashlib.sha256(path.read_bytes()).hexdigest() != digest:
            errors.append(f"SHA row mismatch for {name} in {readme.relative_to(ROOT)}")

# 2. Numeric chronology of the hold README against metadata.txt and the published log.
meta = {}
for line in (H / "metadata.txt").read_text(encoding="utf-8").splitlines():
    if "=" in line:
        key, value = line.split("=", 1)
        meta[key.strip()] = value.strip()
start = float(meta["start_epoch"])
end = float(meta["end_epoch"])
move = float(meta["camera_move_epoch"])
rows = [l for l in (H / "bedroom-seat-hold.log").read_text(encoding="utf-8").splitlines() if "ANCHOR_PRESENCE " in l]
base_year = datetime.datetime.fromtimestamp(start).year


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


times = sorted(t for t in (parse_ts(l) for l in rows) if t is not None)
pre = sum(1 for t in times if t < start)
hold = sum(1 for t in times if start <= t <= end)
between = sum(1 for t in times if end < t < move)
post = sum(1 for t in times if t >= move)
last_gap = times[-1] - end if times else 0.0
readme_h = (H / "README.md").read_text(encoding="utf-8")
if f"**{pre} before**" not in readme_h:
    errors.append(f"hold README must report {pre} checks before the hold start")
if f"**{hold} during**" not in readme_h:
    errors.append(f"hold README must report {hold} checks during the hold window")
if f"**{between} between**" not in readme_h:
    errors.append(f"hold README must report {between} check between hold end and camera move")
if f"**{post} after**" not in readme_h:
    errors.append(f"hold README must report {post} checks after the camera move")
if "21 during" in readme_h:
    errors.append("hold README still contains the stale '21 during' count")
if "10.0 s after" in readme_h:
    errors.append("hold README still contains the stale '10.0 s' gap")
expected_gap = f"{last_gap:.3f}"
if expected_gap not in readme_h or f"{last_gap:.1f} s" not in readme_h:
    errors.append(f"hold README must report last check gap {expected_gap} s ({last_gap:.1f} s)")
try:
    if abs(abs(float(meta.get("log_last_gap_to_end_epoch_s", "nan"))) - last_gap) > 0.002:
        errors.append("metadata log_last_gap_to_end_epoch_s does not match the published log")
except ValueError:
    errors.append("metadata log_last_gap_to_end_epoch_s is not numeric")
w_readme = (W / "README.md").read_text(encoding="utf-8")
e_readme = (E / "README.md").read_text(encoding="utf-8")
h_readme = (H / "README.md").read_text(encoding="utf-8")
journal_path = W / "judge-walkthrough.log"
journal_lines = journal_path.read_text(encoding="utf-8").splitlines()
export_lines = [
    (index + 1, line)
    for index, line in enumerate(journal_lines)
    if "Exported Engineering Sign-Off Brief" in line
]
if len(export_lines) != 1 or "12 DSL ops" not in export_lines[0][1]:
    errors.append("W journal must contain exactly one Exported Engineering Sign-Off Brief line with 12 DSL ops")
else:
    export_ref = f"W:{export_lines[0][0]}"
    if export_ref not in w_readme:
        errors.append(f"walkthrough README must attest capture 10 export with journal {export_ref}")
if "12 DSL ops" not in w_readme:
    errors.append("walkthrough README missing 12 DSL ops citation")
if "12 DSL ops" not in e_readme:
    errors.append("evidence README missing 12 DSL ops citation")

def journal_field(lines, key):
    values = [line.split("=", 1)[1].strip() for line in lines if line.startswith(key + "=")]
    return values[0] if len(values) == 1 else None

run_id = journal_field(journal_lines, "run_id")
apk_sha = journal_field(journal_lines, "apk_sha256")
date_utc = journal_field(journal_lines, "date_utc")
journal_sha = hashlib.sha256(journal_path.read_bytes()).hexdigest()
w_sums_sha = hashlib.sha256((W / "SHA256SUMS").read_bytes()).hexdigest()
h_log_sha = hashlib.sha256((H / "bedroom-seat-hold.log").read_bytes()).hexdigest()
h_meta_sha = hashlib.sha256((H / "metadata.txt").read_bytes()).hexdigest()

# 3. G5 passage complete: dynamic evidence identity and no stale pending-G5 marker.
for folder, md in ((E, e_readme), (W, w_readme), (H, h_readme)):
    if "G5" not in md:
        errors.append(f"{folder.relative_to(ROOT)}/README.md must cite the G5 passage")
    if "phase 2" in md:
        errors.append(f"{folder.relative_to(ROOT)}/README.md still mentions the removed phase 2 placeholder")
if not run_id or run_id not in w_readme or run_id not in e_readme:
    errors.append("W run_id from the journal is missing from the W/evidence READMEs")
if not run_id or not (W / "runs" / run_id).is_dir():
    errors.append("W journal run_id has no matching runs/<run_id>/ archive")
if not apk_sha or apk_sha not in w_readme or apk_sha not in e_readme:
    errors.append("APK SHA-256 from the W journal is missing from the W/evidence READMEs")
# The 102 s hold was made with the build of the run of 19 December, which is archived.
hold_journal = W / "runs" / "20261219T133030Z" / "judge-walkthrough.log"
hold_apk = journal_field(hold_journal.read_text(encoding="utf-8").splitlines(), "apk_sha256")
if not hold_apk or hold_apk not in h_readme or hold_apk not in e_readme:
    errors.append("APK SHA-256 of the hold's build is missing from the H/evidence READMEs")
if not date_utc or date_utc not in w_readme or date_utc not in e_readme:
    errors.append("W journal date_utc is missing from the W/evidence READMEs")
if journal_sha not in w_readme or journal_sha not in e_readme:
    errors.append("W journal SHA-256 is missing from the W/evidence READMEs")
if w_sums_sha not in w_readme or w_sums_sha not in e_readme:
    errors.append("W SHA256SUMS SHA-256 is missing from the W/evidence READMEs")
if h_log_sha not in h_readme or h_log_sha not in e_readme:
    errors.append("H journal SHA-256 is missing from the H/evidence READMEs")
if h_meta_sha not in h_readme or h_meta_sha not in e_readme:
    errors.append("H metadata SHA-256 is missing from the H/evidence READMEs")

if errors:
    for e in errors:
        print("ERROR:", e, file=sys.stderr)
    raise SystemExit(1)
print(f"evidence docs OK: windows pre={pre} hold={hold} between={between} post={post} last_gap={last_gap:.3f}s")
