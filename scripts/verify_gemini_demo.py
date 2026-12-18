#!/usr/bin/env python3
"""Run the Copilot scenarios on the emulator and save the applied plans and spatial state."""

import argparse
import json
import os
import re
import subprocess
import time
from pathlib import Path


PACKAGE = "com.yannabadie.spatialspeccopilot"
SIGNOFF = "files/signoff_orbital_dock_m4.json"
SCENARIOS = (
    "FULL_CLEARANCE_AUDIT",
    "ISOLATE_CRITICAL_GAPS",
    "AVIONICS_THERMAL_SECTION",
    "SIMULATE_REV_B_MITIGATION",
    "NOMINAL_STAGE_RESET",
)
OUTCOME = re.compile(r"Copilot outcome (\w+) (\w+) (\d+)ms (\d+) actions")


def wait_for(read, description, timeout=24):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        value = read()
        if value:
            return value
        time.sleep(0.25)
    raise SystemExit(f"Timed out waiting for {description}")


def verify_state(scenario, brief):
    state = brief["spatialState"]
    section = state["sectionCut"]
    pins = state["measurementPinsVisible"]
    zones = state["clearanceZonesVisible"]
    explode = state["explodePercent"]
    pin_margins = [pin["marginMm"] for pin in state["measurementPins"]]
    if scenario == "FULL_CLEARANCE_AUDIT":
        return explode == 45 and zones and pins and pin_margins == [-10.5, -20.0]
    if scenario == "ISOLATE_CRITICAL_GAPS":
        return (explode == 75 and state["turntableYawDeg"] == -28.0 and pins and
                state["selectedPart"]["code"] == "M4-AVN-210")
    if scenario == "AVIONICS_THERMAL_SECTION":
        return section["enabled"] and section["axis"] == "X_LATERAL" and section["planeMeters"] == 0.0 and pins
    if scenario == "SIMULATE_REV_B_MITIGATION":
        return brief["activeRevision"]["id"] == "REV_B_MITIGATED" and brief["compliance"]["passingParts"] == 5 and zones
    return (brief["activeRevision"]["id"] == "REV_A_BASELINE" and explode == 0 and not pins and
            not zones and not section["enabled"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--scenario", choices=SCENARIOS, help="Run only the named scenario")
    parser.add_argument("--offline", action="store_true", help="Require the deterministic fallback")
    args = parser.parse_args()
    args.output.mkdir(parents=True, exist_ok=False)
    adb = [os.environ.get("ADB_BIN", "adb"), "-s", args.serial]

    def device(*command, check=True):
        return subprocess.run([*adb, *command], capture_output=True, text=True, check=check, timeout=8).stdout.strip()

    def broadcast(*extras):
        device("shell", "am", "broadcast", "-a", f"{PACKAGE}.ACTION_SPATIAL_COMMAND", "-p", PACKAGE, *extras)

    pid = device("shell", "pidof", PACKAGE, check=False)
    if not pid:
        raise SystemExit("Launch SpatialSpec Copilot and wait for the assembly to load before verifying")

    def stage_log():
        return device("logcat", "--pid", pid, "-d", "-s", "SpatialSpecStage:I", "*:S")

    expected_mode = "OFFLINE_DETERMINISTIC" if args.offline else "LIVE_GEMINI"
    scenarios = [args.scenario] if args.scenario else SCENARIOS
    for scenario in scenarios:
        previous_count = len(OUTCOME.findall(stage_log()))
        broadcast("--es", "cmd", "SCENARIO", "--es", "scenario", scenario)

        def latest_outcome():
            matches = OUTCOME.findall(stage_log())
            return matches[-1] if len(matches) > previous_count else None

        result = wait_for(latest_outcome, f"{scenario} Copilot outcome")
        device("shell", "run-as", PACKAGE, "rm", "-f", SIGNOFF)
        broadcast("--es", "cmd", "export_signoff")
        exported = wait_for(lambda: device("exec-out", "run-as", PACKAGE, "cat", SIGNOFF, check=False), "sign-off brief")
        brief = json.loads(exported)
        broadcast("--es", "signoff", "dismiss")
        actual_scenario, mode, latency_ms, count = result
        applied = brief["dslLog"]["copilotPlans"][-1]
        case_ok = (actual_scenario == scenario and mode == expected_mode and
                   applied["scenarioId"] == scenario and applied["executionMode"] == expected_mode and
                   brief["copilot"]["executionMode"] == expected_mode and verify_state(scenario, brief))
        evidence = {"scenario": scenario, "mode": mode, "latencyMs": int(latency_ms), "actionCount": int(count),
                    "verified": case_ok, "signOffBrief": brief}
        (args.output / f"{scenario.lower()}.json").write_text(json.dumps(evidence, indent=2) + "\n")
        print(f"{scenario} {mode} {latency_ms} ms {count} actions {'PASS' if case_ok else 'FAIL'}", flush=True)
        if not case_ok:
            raise SystemExit(1)


if __name__ == "__main__":
    main()
