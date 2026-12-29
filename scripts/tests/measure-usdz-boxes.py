#!/usr/bin/env python3
"""Measure the five authored USDZ meshes after the root -90 deg X mount rotation.

The catalog boxes in GeometryBaseCatalog/SpatialSpecCatalog must match these full extents.
For THM the -38 mm mount shift is folded into the calibrated centre (0.127 m).
"""
import glob
import os
import re
import subprocess
import sys

EXPECTED_MM = {
    "m4_avn_210_avionics.usdz": (141.0, 120.0, 113.0),
    "m4_fld_104_core.usdz": (140.0, 226.4, 140.0),
    "m4_opt_402_lidar.usdz": (130.0, 170.0, 130.0),
    "m4_str_010_collar.usdz": (242.0, 59.8, 242.0),
    "m4_thm_305_radiator.usdz": (49.5, 186.0, 159.0),
}

def measure(path):
    out = subprocess.run(
        ["usdcat", "--usdFormat", "usda", "--flatten", path],
        check=True,
        capture_output=True,
        text=True,
    ).stdout
    points = []
    for match in re.finditer(r"point3f\[\] points = \[(.*?)\]", out, re.S):
        for x, y, z in re.findall(r"\(([-0-9.eE]+),\s*([-0-9.eE]+),\s*([-0-9.eE]+)\)", match.group(1)):
            # Root -90 deg X rotation: (x, y, z) -> (x, z, -y)
            points.append((float(x), float(z), -float(y)))
    if not points:
        raise RuntimeError(f"no mesh points parsed from {path}")
    for axis in range(3):
        values = [p[axis] for p in points]
        extents = (max(values) - min(values)) * 1000.0
    xs, ys, zs = zip(*points)
    return (
        (max(xs) - min(xs)) * 1000.0,
        (max(ys) - min(ys)) * 1000.0,
        (max(zs) - min(zs)) * 1000.0,
    )

def main():
    root = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
    paths = sorted(glob.glob(os.path.join(root, "app/src/main/assets/models/*.usdz")))
    if not paths:
        print("no USDZ assets found", file=sys.stderr)
        return 2
    failed = False
    for path in paths:
        name = os.path.basename(path)
        measured = tuple(round(v, 1) for v in measure(path))
        expected = EXPECTED_MM.get(name)
        status = "OK" if expected == measured else "MISMATCH"
        if expected != measured:
            failed = True
        print(f"{name}: {measured[0]:.1f} x {measured[1]:.1f} x {measured[2]:.1f} mm expected={expected} [{status}]")
    return 1 if failed else 0

if __name__ == "__main__":
    raise SystemExit(main())
