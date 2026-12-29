#!/usr/bin/env python3
"""Take 8 · the consent of shot 5 · living room, the plan as drawn, the request in its field: what Gemini gets is read, then `Turn on`. No call to Gemini.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take8_consent.py

The card stays open long enough to be read: in the live take of 27 December it was there for three seconds, and eight readers of eight found it too
short. The film goes on with that live take, from the same plan, the same place and the same view. `Turn on` only asks the relay if it is there.
"""
import argparse, time
from filmlib import REC1, Take
from scenes import wake_relay, workbench

READING = 6.3          # seconds between the card and the press


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); p.add_argument("--name", default="consent"); a = p.parse_args()
    with Take(a.name) as t:
        workbench(t); t.sentence(REC1); time.sleep(0.6); sign = t.where("cable gap 19.5 mm · needs 30"); first = t.small("Turn on Gemini", (sign[0] + 592, sign[1] + 271)); wake_relay()
        t.rec("consent"); t.mark("s05"); time.sleep(0.8); yes = t.press("Turn on Gemini", first, mark="s05_on", shows="Turn on")
        t.until("s05_on", READING); t.press("Turn on", yes, mark="s05_agree", shows="Allow redesign (L2)"); t.until("s05_agree", 4.4); t.mark("s05_seen"); t.stop(); t.look("after")


if __name__ == "__main__":
    main()
