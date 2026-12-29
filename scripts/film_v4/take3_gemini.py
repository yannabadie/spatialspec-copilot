#!/usr/bin/env python3
"""Take 3 · shots 5 to 8 and 18 · living room, from the request to the sign-off, then the refusal and the last picture.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take3_gemini.py                        # recorded answers, no call: run it first
    . scripts/film_v4/env.sh && python3 scripts/film_v4/take3_gemini.py --live --name take3-live1    # two real calls to Gemini

The app is started again before the request: Gemini starts from the plan as drawn, and so does the picture. Each real call comes after a
check of the exact request in the app (`scenes.sure`), and has a file of its own: a second try costs one call (`--only refusal`).
Give every live try its own `--name`: a take empties its folder when it starts.

Where the script says « not in the film », the edit cuts: a panel is read or scrolled, the head goes back to its start.
Never presses `Same sentence offline`: it would put the original layout back. The button beside the field asks Gemini once it is on.
"""
import argparse, json, time
from filmlib import REC1, REC3, Take, say
from scenes import READ, WHERE, ask, at, bring, dismiss, go, panels, stand, sure, verdict, wake_relay, workbench

START = (0.08, 0.09, 0.06)            # shot 6 goes from here to READ, then on to the other side: 13 cm each, the panels stay where they are


def request(t, live):
    """Shot 5: consent, request, answer. The head is still when a button is pressed."""
    # While Gemini is off the panel is small, too small for the reader of pictures: its button is always at about the same distance from the sign.
    t.sentence(REC1); time.sleep(0.6); sign = t.where("cable gap 19.5 mm · needs 30"); first = t.small("Turn on Gemini", (sign[0] + 592, sign[1] + 271)); wake_relay() if live else None; t.rec("s05")
    # Shot 5: back to the plan, the request, the consent.
    t.mark("s05"); t.until("s05", 4.0); yes = t.press("Turn on Gemini", first, mark="s05_on", shows="Turn on")
    t.until("s05_on", 2.7); level = t.press("Turn on", yes, mark="s05_agree", shows="Allow redesign (L2)")
    t.until("s05_agree", 1.1); t.press("Allow redesign (L2)", level, mark="s05_level", shows="Lets Gemini propose a new bracket design."); t.until("s05_level", 1.0)
    # Not in the film: is it the right request?
    t.mark("s05_checked"); sure(t, REC1); button = t.where("Ask Gemini"); time.sleep(0.3)
    t.mark("s05_ready"); time.sleep(0.2); ask(t, 1, live, "REC-1", "VERIFIED", button); t.until("answer_1", 1.3); t.mark("s05_end"); t.stop()


def approval(t):
    """Shots 6 and 7: the proposal in the room, the approval, the sign-off. The field is emptied first, so that the code « What will be sent »
    does not come back after the approval."""
    t.sentence("", check=False); time.sleep(0.7); apply = t.where("Apply"); t.cam.cut(**at(*START)); time.sleep(0.6); t.rec("s06")
    # Shot 6: the green frame of the proposal, `Apply`, and the part that goes there, in one picture.
    t.mark("s06"); go(t, 7.8, 0, 0, 0); time.sleep(0.1); t.press("Apply", apply, mark="s06_applied", log=r"decision=APPLIED"); t.until("s06_applied", 0.9)
    t.mark("s06_turn"); go(t, 4.5, -0.08, -0.09, -0.06, "ease"); time.sleep(0.4); t.mark("s06_end")
    # Not in the film: the panel is scrolled down to the sign-off.
    t.cam.cut(**READ); time.sleep(0.6); export = bring(t, "Export Sign-Off")
    t.mark("s07"); t.until("s07", 1.9); t.press("Export Sign-Off", export, mark="s07_open", log=r"Exported Engineering Sign-Off"); t.until("s07_open", 4.4); t.mark("s07_end"); time.sleep(0.4); t.stop()


def refusal(t, live):
    """Shot 8: a request that the design cannot meet. The approved plan is on the table."""
    if t.where("Close", timeout=0.0, must=False): t.click("Close"); time.sleep(0.5)          # left open by an earlier try
    t.sentence(REC3); time.sleep(0.6); sure(t, REC3); button = t.where("Ask Gemini"); wake_relay() if live else None; t.rec("s08")
    t.mark("s08"); t.until("s08", 3.0); ask(t, 2, live, "REC-3", "REJECTED", button); t.until("answer_2", 2.6)
    t.mark("s08_wide"); go(t, 6.0, 0.08, 0.09, 0.06); time.sleep(0.4); t.mark("s08_end"); t.stop(); t.ui(save="refusal")
    t.cam.cut(**READ); time.sleep(0.6); t.press("Close", log=r"SCENE_VERDICT"); time.sleep(0.4)


def closing(t):
    """Shot 18, the last picture."""
    panels(t, False); t.cam.cut(**at(0.03, -0.04, -0.03)); time.sleep(1.2); verdict(t); t.rec("s18"); t.mark("s18"); go(t, 7.0, -0.02, 0.07, 0.04); time.sleep(0.4); t.stop()


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); p.add_argument("--live", action="store_true"); p.add_argument("--name", default="take3")
    p.add_argument("--only", choices=("request", "approval", "refusal", "closing"), help="this part only; all but `request` go on from the app as it is"); a = p.parse_args()
    with Take(a.name) as t:
        if a.only in (None, "request"): workbench(t); request(t, a.live)
        else: stand(*json.loads(WHERE.read_text())); t.cam.cut(**READ); time.sleep(1.0); t.learn()
        if a.only in (None, "approval"): approval(t); dismiss(t)
        if a.only in (None, "refusal"): refusal(t, a.live)
        if a.only in (None, "closing"): closing(t)


if __name__ == "__main__":
    main()
