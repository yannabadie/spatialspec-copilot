#!/usr/bin/env python3
"""Take 9 · shot 9 · the approved plan, its parts pulled apart by a hand until the table stops them. The network is off, as in the shot before. No call.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take9_apart.py

The plan comes from the recorded answer, off camera: it is the move that Gemini gave live. Two files:
- `apart`: a hand pulls `Separation Stroke`, the parts go away from each other, the sign counts, then the table stops them: the app keeps the last view
  that fits, the sign turns amber, « Stopped at the edge of the table », and the line around the table turns red. The edit shows the slider from close, then
  the module: nobody could read the slider and see the module in one picture;
- `edge`: the same refused view from the left and without the panels, so that the whole line and the part that touches it are seen. The slider answers only while
  the panels are there: they are put away just before. A head that moves by more than a few centimetres ends the refusal: here it moves by two.
Off camera, a hand first slides the module a little to the left, until the table stops the parts at about a half: further, the radiator would come over the bowl.
Gemini stays on, as in the shot before: its panel is almost twice as large then, and the slider can be read.
"""
import argparse, re, subprocess, time
from filmlib import FF, SIDE, Hand, Take, say
from scenes import LOW, MODULE, READ, approved, at, gemini, network, panels, stand, verdict, workbench

SPOT = (-0.30, -0.02, -0.18)          # from the left, above the table: a part that floats is seen inside the edge, not over the carpet
AIM = (42, 56)                        # where the table should stop the parts, in hundredths of the slider
LABEL = (498, 682)                    # from the title of the sign to « Separation Stroke », in the picture: Gemini is on, the request field is empty
KNOB = (-28, 36)                      # from these words to the knob of the slider at its start
TRAVEL = (410, -10)                   # the way of the knob from 0 to 100 %, about: `pull` measures it
TRY = 0.4                             # a value that the table always lets through, to measure it


def widest(t, node):
    """How far the parts can go where the module is: the app says it when it refuses."""
    here = t.log.here(); t.slider(1.0, node); hit = t.log.wait(r"explode <= \d+%", 8, here); t.slider(0.0, node); time.sleep(0.4); return int(re.search(r"explode <= (\d+)%", hit[1])[1])


def nudge(t, way):
    """The hand takes the table in front of the module and slides it to the left by `way` metres, about."""
    panels(t, False); t.cam.cut(**LOW); time.sleep(1.2); hand = Hand(t, gaze=(1110 / SIDE[0], 1434 / SIDE[1])); hand.grab("nudge"); steps = round((way / 2.4 + 0.004) / 0.001)
    for _ in range(steps): hand.x -= 0.001; time.sleep(0.03)
    time.sleep(0.4); hand.gesture = "open"; time.sleep(0.5); hand.leave(wait=False); time.sleep(0.4); panels(t, True); t.cam.cut(**READ); time.sleep(1.6)


def knob_near(picture, guess, reach=(60, 34)):
    """The middle of the white knob: the only white thing on its grey track."""
    w, h = 2 * reach[0], 2 * reach[1]; raw = subprocess.run([FF, "-hide_banner", "-loglevel", "error", "-i", str(picture), "-vf", f"crop={w}:{h}:{guess[0] - reach[0]}:{guess[1] - reach[1]}:exact=1,format=gray", "-f", "rawvideo", "-"], capture_output=True, check=True).stdout
    white = [(i % w, i // w) for i, v in enumerate(raw) if v > 243]
    if not 40 < len(white) < 2400: raise RuntimeError(f"no knob near {guess}: {len(white)} white points")
    return tuple(round(sum(p[i] for p in white) / len(white)) + guess[i] - reach[i] for i in (0, 1))


def pull(t, node):
    """The hand pulls the knob of the slider to the right, past the place where the table stops the parts."""
    title = t.where("FITS THE TABLE · true size"); words = t.small("Separation Stroke", (title[0] + LABEL[0], title[1] + LABEL[1])); knob = knob_near(t.dir / "look.png", (words[0] + KNOB[0], words[1] + KNOB[1]))
    t.slider(TRY, node); time.sleep(0.6); t.look(); there = knob_near(t.dir / "look.png", (round(knob[0] + TRAVEL[0] * TRY), round(knob[1] + TRAVEL[1] * TRY))); way = [(b - a) / TRY for a, b in zip(knob, there)]
    t.slider(0.0, node); time.sleep(0.8); say("title", title, "words", words, "knob", knob, "way", [round(v) for v in way]); t.fact(slider=dict(words=list(words), knob=list(knob), way=[round(v, 1) for v in way]))
    t.rec("apart"); t.mark("apart"); here = t.log.here(); hand = Hand(t, gaze=(knob[0] / SIDE[0], knob[1] / SIDE[1])); hand.grab("apart_pull")
    for _ in range(150):          # slowly, until the app says that the table stops the parts, then a little further
        hand.x += 0.0011; time.sleep(0.033)
        if t.log.find(r"tone=AMBER .*action=SET_EXPLODE", here): break
    for _ in range(8): hand.x += 0.0011; time.sleep(0.033)
    hit = t.log.wait(r"tone=AMBER .*action=SET_EXPLODE", 3, here); t.mark_log("apart_edge", hit, line=hit[1][-150:]); time.sleep(0.9); hand.gesture = "open"; time.sleep(0.5); hand.leave(wait=False)
    seen = [(a - t.offset, float(m[1])) for a, line in t.log.find(r"LEVER action=SET_EXPLODE", here) for m in [re.search(r" explode=([\d.]+)", line)] if m]
    t.trace("apart_pull", [(host, knob[0] + way[0] * v, knob[1] + way[1] * v) for host, v in seen]); t.until("apart_edge", 2.4); t.stop()          # the ring goes with the knob, as the app wrote it
    say("the parts went to", max(v for _, v in seen), "in", round(seen[-1][0] - seen[0][0], 1), "s,", len(seen), "steps"); return max(v for _, v in seen)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); p.add_argument("--name", default="apart"); a = p.parse_args()
    with Take(a.name) as t:
        try:
            network(t, True); workbench(t, steps=66); gemini(t, True); approved(t); network(t, False); time.sleep(1.0); node = t.slider(0.0)
            for _ in range(3):
                most = widest(t, node); say("the table stops the parts at", most, "%")
                if most <= AIM[1]: break
                nudge(t, min(0.03, (most - sum(AIM) / 2) * 0.00135))
            most = pull(t, node); verdict(t)
            t.cam.cut(**at(*SPOT)); time.sleep(2.0); t.slider(most, node); time.sleep(0.4); t.slider(1.0, node); time.sleep(0.5); panels(t, False); time.sleep(0.6); here = t.log.here()
            t.rec("edge"); t.mark("edge"); t.cam.move(5.0, "soft", z=SPOT[2] - 0.02); time.sleep(0.4); t.stop(); say(t.texts(r"^Stopped at the edge") or "!! the refusal has gone")
        finally: network(t, True)


if __name__ == "__main__":
    main()
