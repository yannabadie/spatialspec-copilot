#!/usr/bin/env python3
"""Take 1 · shot 3 · cold installation, permission not granted yet. Erases the app's data on the emulator.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take1_first_launch.py

One tap, one permission, then the module on the real table. A hand slides it clear of the bowl. The passage between `Allow` and the
table (the app reads the room, the head goes down) is cut in the edit, and its length is written on the picture.
"""
import argparse, time
from filmlib import APK, Take
from scenes import LOW, allow, go, granted, slide_clear, verdict

TABLE_FOUND = r"SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE"


def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--name", default="take1"); a = p.parse_args()
    with Take(a.name) as t:
        t.cam.cut(yaw=0, pitch=0, x=0, y=0, z=0); t.scene("livingroom_day"); t.install(APK, fresh=True); t.launch(seated=False); t.wait_ui(r"^Place it on my table$", 40); time.sleep(1.0)
        first = t.where("Place it on my table"); t.rec("s03"); here = t.log.here()
        t.mark("s03"); time.sleep(0.7); yes = t.press("Place it on my table", first, mark="s03_window", shows="Allow")
        t.until("s03_window", 1.7); t.press("Allow", yes, mark="allow", seen=lambda: granted(2.5), otherwise=lambda: allow(t))
        t.mark_log("s03_seated", t.log.wait(TABLE_FOUND, 60, here)); time.sleep(1.0)
        # Not in the film: the head goes down, the side panels are put away. They are too small to read from here.
        t.cam.cut(**LOW); time.sleep(0.8); t.click("Hide panels"); time.sleep(1.2)
        t.mark("s03_table"); host = {m["name"]: m["host"] for m in t.marks}; t.fact(cut_3=round(host["s03_table"] - host["allow"])); time.sleep(1.8)
        slide_clear(t, mark="s03_slide"); t.mark("s03_free"); time.sleep(0.5); go(t, 5.0, 0.09, -0.08, -0.06, "ease"); time.sleep(0.5); t.stop(); verdict(t)


if __name__ == "__main__":
    main()
