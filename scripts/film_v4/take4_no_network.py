#!/usr/bin/env python3
"""Take 4 · shots 16 and 9 · after the refusal: the network is off, the same request is asked again, then the parts are pulled apart.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take4_no_network.py

The film goes on from take 3, so the state is the same: Gemini on, the approved plan on the table, the refused sentence in the field. The plan
comes from the recorded answer, off camera. The request of the film never leaves the device: no Gemini call. The network stays off
until the last picture, and comes back at the end, whatever happens.
"""
import argparse, time
from filmlib import REC3, Take
from scenes import KEPT, MODULE, approved, bring, gemini, network, verdict, workbench


def refused_again(t):
    """Shot 16: `Ask Gemini`, and the panel says that there is no network."""
    t.sentence(REC3); t.click("Allow redesign (L2)"); time.sleep(0.8); button = t.where("Ask Gemini"); t.look("before")
    t.rec("s16"); t.mark("s16"); time.sleep(0.5); network(t, False); time.sleep(2.4); here = t.log.here()
    t.press("Ask Gemini", button, mark="s16_ask", log=r"AI_RELAY .*outcome="); t.mark_log("s16_message", t.log.wait(r"AI_RELAY .*outcome=", 12, here)); t.until("s16_message", 5.0); t.mark("s16_end"); t.stop(); t.look("message")


def apart(t):
    """Shot 9: the parts pulled apart with the slider of the panel, in sixteen small steps, then the panels go away. The network is still off."""
    bring(t, "Separation Stroke"); node = t.slider(0.0); verdict(t)
    t.rec("s09"); t.mark("s09"); turn = t.cam.go(9.0, "soft", look=MODULE, off=KEPT, x=0.10, y=-0.06, z=-0.04); time.sleep(0.4)
    for i in range(1, 17): t.slider(0.62 * i / 16, node)
    t.mark("s09_open"); turn.join(); t.click("Hide panels", mark="s09_clean"); time.sleep(3.5); t.stop(); verdict(t)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); p.add_argument("--name", default="take4"); a = p.parse_args()
    with Take(a.name) as t:
        try: network(t, True); workbench(t); gemini(t, True); approved(t); refused_again(t); apart(t)
        finally: network(t, True)


if __name__ == "__main__":
    main()
