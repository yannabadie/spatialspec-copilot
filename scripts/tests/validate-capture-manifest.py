#!/usr/bin/env python3
"""Validate capture files, SHA256SUMS and journal capture lines before publication."""
import hashlib
import pathlib
import re
import subprocess
import sys

def parse_args(argv):
    stage_arg = None
    repo_arg = None
    positional = []
    i = 0
    while i < len(argv):
        arg = argv[i]
        if arg == "--stage-dir":
            if i + 1 >= len(argv):
                raise SystemExit(2)
            stage_arg = argv[i + 1]
            i += 2
        elif arg == "--repo-dir":
            if i + 1 >= len(argv):
                raise SystemExit(2)
            repo_arg = argv[i + 1]
            i += 2
        else:
            positional.append(arg)
            i += 1
    if stage_arg is None:
        if len(positional) < 3:
            print("usage: validate-capture-manifest.py [--stage-dir DIR] [--repo-dir DIR] JOURNAL EXPECTED_BASE...", file=sys.stderr)
            raise SystemExit(2)
        stage_arg = positional[0]
        if repo_arg is None:
            repo_arg = stage_arg
        journal_arg = positional[1]
        expected = positional[2:]
    else:
        if repo_arg is None:
            repo_arg = stage_arg
        if len(positional) < 2:
            print("usage: validate-capture-manifest.py --stage-dir DIR --repo-dir DIR JOURNAL EXPECTED_BASE...", file=sys.stderr)
            raise SystemExit(2)
        journal_arg = positional[0]
        expected = positional[1:]
    return pathlib.Path(stage_arg), pathlib.Path(repo_arg), pathlib.Path(journal_arg), expected


def main():
    stage, repo_dir, journal, expected = parse_args(sys.argv[1:])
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
    # Journal capture lines must name exactly the same files, once each.
    journal_names = []
    if journal.is_file():
        for line in journal.read_text(encoding="utf-8").splitlines():
            m = re.match(r"^capture (\S+) bytes=(\d+) sha256=([0-9a-f]{64})\b", line)
            if m:
                name = m.group(1)
                journal_names.append(name)
                if not (stage / name).is_file():
                    errors.append(f"journal references missing capture {name}")
                elif (stage / name).stat().st_size != int(m.group(2)):
                    errors.append(f"journal byte count differs for {name}")
                elif hashlib.sha256((stage / name).read_bytes()).hexdigest() != m.group(3):
                    errors.append(f"journal hash differs for {name}")
    else:
        errors.append("journal missing")
    if sorted(journal_names) != sorted(expected_names):
        errors.append(f"journal capture names {sorted(journal_names)} != expected {sorted(expected_names)}")
    if len(journal_names) != len(set(journal_names)):
        errors.append("duplicate capture journal line")
    manifest_path = stage / "SHA256SUMS"
    seen_names = []
    seen_hashes = []
    if not manifest_path.is_file():
        errors.append("manifest missing")
    else:
        for line in manifest_path.read_text(encoding="utf-8").splitlines():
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
        if len(seen_names) != len(expected_names):
            errors.append(f"manifest has {len(seen_names)} entries, expected {len(expected_names)}")
        if len(set(seen_hashes)) != len(seen_names):
            errors.append("capture hashes are not pairwise distinct")
        for name in seen_names:
            if pathlib.Path(name).suffix.lower() not in (".jpg", ".png"):
                errors.append(f"manifest entry has invalid extension: {name}")
    # D2/E12: archive journal tracking is checked against the publication destination
    # (--repo-dir), never against the temporary preparation directory (--stage-dir).
    git_root = ""
    git_state = "outside"
    try:
        probe = subprocess.run(
            ["git", "-C", str(repo_dir), "rev-parse", "--show-toplevel"],
            capture_output=True,
            text=True,
        )
        if probe.returncode == 0:
            git_root = probe.stdout.strip()
            git_state = "repo"
        elif "not a git repository" in (probe.stderr or "").lower():
            git_state = "outside"
        else:
            errors.append("git inspection failed for destination: " + (probe.stderr.strip() or f"rc={probe.returncode}"))
            git_state = "error"
    except OSError as exc:
        errors.append(f"git executable unavailable: {exc}")
        git_state = "error"
    if git_state == "outside":
        print("notice: destination is outside a Git repository; archive journal tracking check skipped", file=sys.stderr)
    elif git_state == "repo":
        try:
            rel_repo = repo_dir.resolve().relative_to(pathlib.Path(git_root).resolve()).as_posix()
        except ValueError:
            errors.append("destination --repo-dir is not inside the detected Git worktree")
            rel_repo = ""
        if rel_repo == ".":
            rel_repo = ""
        prefix = (rel_repo + "/") if rel_repo else ""
        try:
            tracked = subprocess.check_output(
                ["git", "-C", git_root, "ls-files", "--", (rel_repo or ".")],
                stderr=subprocess.PIPE,
                text=True,
            ).splitlines()
        except (OSError, subprocess.CalledProcessError) as exc:
            detail = ""
            if isinstance(exc, subprocess.CalledProcessError) and exc.stderr:
                detail = exc.stderr.strip() if isinstance(exc.stderr, str) else exc.stderr.decode("utf-8", "replace").strip()
            errors.append(f"git ls-files failed inside repository {git_root}: {detail or exc}")
            tracked = []
        if tracked:
            run_dirs = set()
            for tracked_path in tracked:
                if not tracked_path.startswith(prefix):
                    continue
                suffix = tracked_path[len(prefix):]
                m = re.match(r"^runs/([^/]+)/", suffix)
                if m:
                    run_dirs.add(m.group(1))
            if run_dirs:
                tracked_set = set(tracked)
                for run_id in sorted(run_dirs):
                    journal_rel = prefix + f"runs/{run_id}/judge-walkthrough.log"
                    if journal_rel not in tracked_set:
                        errors.append(f"archived run runs/{run_id}/ has no tracked judge-walkthrough.log")
    if errors:
        print("; ".join(errors), file=sys.stderr)
        return 1
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
