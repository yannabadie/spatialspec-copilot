#!/usr/bin/env python3
"""Capture the real PICO Emulator framebuffer while replaying the judge film shots."""

import argparse
import os
import subprocess
import time
from pathlib import Path


PACKAGE = "com.yannabadie.spatialspeccopilot"

# Times are relative to Android's screenrecord launch. The cut may trim these clips.
CLIPS = {
    "spatial": (40, [
        (2, "SHOW_ONBOARDING"),
        (6, "DISMISS_ONBOARDING"),
        (8, "HOVER_PART", "--es", "part", "M4-OPT-402"),
        (10, "SCALE_BY", "--ef", "value", "1.10"),
        (12, "SNAP_SURFACE"),
        (15, "ORBIT", "--ef", "value", "24", "--ef", "pitch", "-3"),
        (18, "SLIDE_SURFACE", "--ef", "value", "0.03"),
        (20, "CLEAR_HOVER"),
        (21, "SELECT_PART", "--es", "part", "M4-AVN-210"),
        (22, "SET_EXPLODE", "--ef", "value", "0.75"),
        (24, "SET_CLEARANCE", "--ef", "value", "1"),
        (25, "SET_PINS", "--ef", "value", "1"),
        (27, "SET_YAW", "--ef", "value", "-15"),
        (31, "SET_EXPLODE", "--ef", "value", "0.22"),
        (32, "SET_SECTION", "--es", "axis", "X", "--ef", "value", "0.50"),
        (34, "SET_SECTION_DEPTH", "--ef", "value", "0.60"),
        (36, "SET_SECTION_DEPTH", "--ef", "value", "0.50"),
    ]),
    "live": (30, [
        (2, "SCENARIO", "--es", "scenario", "SIMULATE_REV_B_MITIGATION"),
        (15, "SET_YAW", "--ef", "value", "-20"),
        (19, "SET_YAW", "--ef", "value", "5"),
        (22, "EXPORT_SIGNOFF"),
    ]),
    "offline": (31, [
        (2, "SCENARIO", "--es", "scenario", "FULL_CLEARANCE_AUDIT"),
        (7, "ORBIT", "--ef", "value", "28", "--ef", "pitch", "-4"),
        (10, "SET_SECTION", "--es", "axis", "Y", "--ef", "value", "0.54"),
        (14, "SCENARIO", "--es", "scenario", "SIMULATE_REV_B_MITIGATION"),
        (19, "SET_YAW", "--ef", "value", "-25"),
        (23, "SET_YAW", "--ef", "value", "0"),
        (27, "EXPORT_SIGNOFF"),
    ]),
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="PICO Emulator ADB serial")
    parser.add_argument("--clip", choices=CLIPS, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    if args.output.exists():
        parser.error("The output file already exists")

    adb = [os.environ.get("ADB_BIN", "adb"), "-s", args.serial]

    def device(*command):
        return subprocess.check_output([*adb, *command], text=True, timeout=8)

    def action(command, *extras):
        device("shell", "am", "broadcast", "-a", f"{PACKAGE}.ACTION_SPATIAL_COMMAND", "-p", PACKAGE,
               "--es", "cmd", command, *extras)

    pid = device("shell", "pidof", PACKAGE).strip()
    if args.clip != "live":
        action("RESET")
    if args.clip == "offline":
        action("SNAP_SURFACE")
    duration, actions = CLIPS[args.clip]
    remote = f"/data/local/tmp/spatialspec-{args.clip}-{os.getpid()}.mp4"
    raw_log = device("logcat", "--pid", pid, "-d", "-s", "SpatialSpecStage:I", "*:S")
    command = [*adb, "shell", "screenrecord", "--size", "1440x1440", "--bit-rate", "10M", "--time-limit",
               str(duration), remote]
    try:
        with subprocess.Popen(command) as recording:
            start = time.monotonic()
            for offset, *spatial_command in actions:
                time.sleep(max(0, start + offset - time.monotonic()))
                if recording.poll() is not None:
                    raise SystemExit("The emulator recording stopped before the last shot")
                action(*spatial_command)
            if recording.wait(timeout=duration + 8):
                raise SystemExit("PICO Emulator capture failed")
        log = device("logcat", "--pid", pid, "-d", "-s", "SpatialSpecStage:I", "*:S")
        new_log = log.removeprefix(raw_log)
        modes = {"live": "LIVE_GEMINI", "offline": "OFFLINE_DETERMINISTIC"}
        if args.clip in modes:
            outcome = f"Copilot outcome SIMULATE_REV_B_MITIGATION {modes[args.clip]}"
            signoff = "REV B, 5/5 PASS"
            if not (outcome in new_log and signoff in new_log):
                raise SystemExit(f"The clip has no verified {modes[args.clip]} Rev B result")
            for line in new_log.splitlines():
                if outcome in line or signoff in line:
                    print(line)
        subprocess.run([*adb, "pull", remote, str(args.output)], check=True, timeout=25)
    finally:
        device("shell", "rm", "-f", remote)


if __name__ == "__main__":
    main()
