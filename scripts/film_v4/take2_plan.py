#!/usr/bin/env python3
"""Take 2 · shots 1, 2, 4 and the start of 5 · living room, the plan as first drawn: the first pictures of the film, the hand that pulls the
bay, then the button that puts the plan back. No call.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take2_plan.py            # --only opening (with --name opening) or --only pull for a second try

The pull is one file of its own: when the hand misses the bay, or when the bay jumps as the fingers open, the app is started again
(the plan comes back as drawn) and the pull with it. The way back follows the pull at once: the sign goes on from the same number.
"""
import argparse, time
from filmlib import REC1, SIDE, Hand, Take, say
from scenes import ALONG, PULL, READ, at, bay, go, panels, workbench
from viewfinder import project


def opening(t):
    """Shot 1 comes nearer to the two gaps, shot 2 turns around the module. Each move stays short: the sign does not glide."""
    t.cam.cut(**at(-0.199, -0.164, -0.127)); time.sleep(2.2); t.rec("s01"); t.mark("s01"); go(t, 10.0, -0.17, -0.28, -0.20); time.sleep(0.6); t.stop()          # from the front of the bay: the two gaps are open to the eye
    t.cam.cut(**at(-0.02, -0.24, -0.12)); time.sleep(1.2); t.rec("s02"); t.mark("s02"); go(t, 6.0, 0.11, -0.25, -0.10); time.sleep(0.4); t.stop()


def pull(t):
    """Shot 4: the hand pulls the bay, the number follows on the sign. Returns False, without a file, when the hand misses or the bay jumps."""
    t.cam.cut(**PULL); time.sleep(1.2); middle = project(bay(), **PULL, app_frame=True)[:2]; t.rec("s04"); here = t.log.here(); t.mark("s04"); time.sleep(0.3)
    hand = Hand(t, gaze=(middle[0] / SIDE[0], middle[1] / SIDE[1])); got = hand.pull_bay(here); time.sleep(0.4); t.mark("pull_end", error=hand.error); jump = hand.let_go()
    if not got or not 30.0 <= got[0] <= 40.0 or jump > 5: say("!! the cable gap reads", got, "after the pull, jump", jump, "mm"); t.drop(); return False
    place = lambda mm: project([b + a * mm / 1000 for a, b in zip(ALONG, bay())], **PULL, app_frame=True)[:2]          # the ring goes with the bay, as the app wrote it
    start = next(m["host"] for m in t.marks if m["name"] == "pinch"); t.trace("pinch", [(start, *middle)] + [(max(start, host), *place(-(gap - 19.5))) for host, gap in t.cable_gaps(here)])
    t.mark("s04_result", gaps=got); t.fact(cable=f"{got[0]:.1f}"); t.until("s04_result", 4.0); t.mark("s04_end"); time.sleep(0.4); t.stop(); return True


def back(t):
    """Start of shot 5: the request waits in its field, Gemini is still off, and « Rev A, moved » puts the plan back as drawn. The bay returns to its
    place and the sign reads 19.5 again. The state is then the one where take 3 starts."""
    t.cam.cut(**READ); panels(t, True); t.sentence(REC1); time.sleep(1.0); sign = t.where("LiDAR gap 5.0 mm · needs 25"); button = t.small("Rev A, moved", (sign[0] + 540, sign[1] + 331)); t.rec("back"); here = t.log.here()
    t.mark("back"); t.until("back", 3.2); t.press("Rev A, moved", button, mark="back_press", log=r"action=SET_VARIANT\(REV_A"); got = t.gaps(here); t.until("back_press", 3.4); t.mark("back_end", gaps=got); time.sleep(0.4); t.stop(); t.look("back")
    if not got or abs(got[0] - 19.5) > 0.1: raise RuntimeError(f"the plan did not come back: {got}")


def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--name", default="take2"); p.add_argument("--only", choices=("opening", "pull")); p.add_argument("--tries", type=int, default=6); a = p.parse_args()
    with Take(a.name) as t:
        workbench(t, shown=False)
        if a.only != "pull": opening(t)
        if a.only == "opening": return
        for n in range(a.tries):
            if n: workbench(t, shown=False)
            if pull(t): return back(t)
        raise RuntimeError(f"no good pull in {a.tries} tries")


if __name__ == "__main__":
    main()
