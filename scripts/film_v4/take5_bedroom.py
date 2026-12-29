#!/usr/bin/env python3
"""Take 5 · shot 11 · bedroom, 32 cm round table: the plan as first drawn is too wide for it, and `Apply plan` keeps two parts.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take5_bedroom.py

The table is four metres from the place where the head starts: the simulated hand finds nothing here, so the buttons are pressed by their
label, and the ring of the edit is drawn where the button is in the picture.
"""
import re, time
from filmlib import Take
from scenes import drawer, forget, panels, verdict

SPOT = dict(yaw=-25.0, pitch=-29.0, x=-4.0, y=0.0, z=0.5)          # visible-table pose of scripts/judge-walkthrough.sh
CLOSER = dict(yaw=-25.0, pitch=-31.0, x=-3.94, y=-0.06, z=0.40)    # the red sign: a slow step towards the table
PAIR = dict(yaw=-25.0, pitch=-40.0, x=-3.62, y=-0.42, z=-0.32)     # about twice as close, for the two parts that stay
KEPT = r"SCENE_VERDICT .*isolation=(?=\S*AVIONICS_BAY)(?=\S*LIDAR_DOME)\S+ .*scale=0\.65"          # the pair in worst conflict on the untouched plan


def main():
    with Take("take5") as t:
        t.cam.cut(yaw=0, pitch=0, x=0, y=0, z=0); t.scene("bedroom_day"); t.cam.cut(**SPOT); time.sleep(1.0); forget(); t.launch(); verdict(t); drawer(t, True); panels(t, False)
        t.rec("s11"); t.mark("s11"); t.cam.move(4.6, "ease", **CLOSER)
        # Not in the film: `This layout` measures the plan that is on the table, and the app proposes what fits.
        t.mark("s11_ask"); panels(t, True); t.click("This layout"); t.wait_ui(r"^Apply plan$", 12); time.sleep(0.6); t.learn(); t.look(); plan = t.small("Apply plan", (1780, 1100))
        t.mark("s11_plan"); t.until("s11_plan", 1.5); here = t.log.here(); t.click("Apply plan", mark="s11_apply", at=plan); hit = t.log.wait(KEPT, 10, here); t.mark_log("s11_isolated", hit, line=hit[1][-150:]); time.sleep(1.0)
        # Not in the film: the panels, too small to read from here, go away, and the head comes nearer.
        t.mark("s11_near"); panels(t, False); t.cam.cut(**dict(PAIR, x=-3.68, y=-0.34, z=-0.24)); time.sleep(1.2)
        t.mark("s11_clean"); t.cam.move(6.0, "soft", **PAIR); time.sleep(0.4); t.stop(); print("kept on the table:", re.search(r"isolation=(\S+)", hit[1])[1]); verdict(t)


if __name__ == "__main__":
    main()
