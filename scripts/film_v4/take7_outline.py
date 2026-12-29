#!/usr/bin/env python3
"""Take 7 · shots 13 and 20 · the same camera path in front of the table, on the build of 17 December before the fix, then on this one.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take7_outline.py --build old
    . scripts/film_v4/env.sh && python3 scripts/film_v4/take7_outline.py --build new

The old build is commit c124756, rebuilt from the repository history. It is a real app, not an altered picture. In both, `Float Stage` puts the
module and its panels up at eye level: the outline stays around the table, and the table is bare. The 25.6 cm are then the only thing to see.
Put the film build back afterwards: the second command does it.
"""
import argparse, os, time
from filmlib import APK, PKG, Take, adb
from scenes import panels

# The whole table from the front, with its near and far edges: the outline of the old build hangs 25.6 cm in front of it. Both builds
# are filmed on this one path, so that the edit can wipe from one to the other without a jump.
FROM = dict(yaw=0.0, pitch=-50.0, x=0.0, y=0.0, z=0.68)
TO = dict(yaw=0.0, pitch=-50.5, x=0.0, y=-0.01, z=0.60)
SECONDS = 12.0


def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--build", choices=("old", "new"), required=True); a = p.parse_args()
    with Take(f"take7-{a.build}") as t:
        t.cam.cut(yaw=0, pitch=0, x=0, y=0, z=0); t.scene("livingroom_day"); t.install(os.environ["FILM_OLD_APK"] if a.build == "old" else APK, fresh=True)
        adb("shell", "pm", "grant", PKG, "com.picovr.permission.SPATIAL_DATA")            # the old build has no first screen that asks
        t.launch(seated=False); time.sleep(3.0); t.ui(save="start")
        time.sleep(6.0); t.ui(save="seated"); t.click("Float Stage"); time.sleep(1.0); panels(t, False); t.cam.cut(**FROM); time.sleep(1.2); t.still(t.dir / "start.png")
        t.rec("s13"); t.mark("s13"); time.sleep(0.4); t.cam.move(SECONDS, "soft", **TO); time.sleep(0.6); t.stop()


if __name__ == "__main__":
    main()
