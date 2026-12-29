#!/usr/bin/env python3
"""Take 6 · shot 12 · an agent at work, in one take: one command moves the head along the table and saves a picture of it.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/take6_agents.py

Nothing is acted: it is a command of PICO CLI, as the agents drive the emulator with it, and the one this script runs. It goes into the marks
word for word, and the edit shows these words. The module is in the picture from the first second, on its right side; it waits there while the voice names
the agents who write and check, then the command brings it to the middle. The head is PICO CLI's alone from the mark `s12` to the picture: PICO CLI reads
the pose that our own stream leaves, and starts from it (`originalPose` in `answer.json` says so). The approved plan is on the table, put there off camera
from the recorded answer: its two gaps are the ones of the story told before.
"""
import argparse, json, shlex, subprocess, time
from filmlib import CLI, Camera, Take, say
from scenes import MODULE, approved, gemini, panels, verdict, workbench

WAY = "slowly move right 0.3 meters"


class Away:
    """The head is moved by somebody else: this take does not touch it."""
    now = dict(pitch=0.0)
    def cut(self, **pose): pass
    def close(self): pass


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter); p.add_argument("--name", default="take6"); p.add_argument("--way", default=WAY, help="the sentence given to PICO CLI"); a = p.parse_args()
    line = f'pico-cli camera move --text "{a.way}" --screenshot table.png'
    with Take(a.name) as t:
        workbench(t); gemini(t, True); approved(t); panels(t, False); t.fact(command=line); picture = t.dir / "table.png"; picture.unlink(missing_ok=True)
        t.cam.cut(yaw=0, pitch=-48, x=MODULE[0] - 0.25, y=0, z=MODULE[2] + 1.005); time.sleep(3.0); t.look("before"); t.rec("s12"); start = t.cam.numbers(); t.cam.leave(); t.cam = Away()
        t.mark("s12"); time.sleep(5.4); t.mark("s12_enter"); agent = subprocess.Popen([CLI, *shlex.split(line)[1:]], cwd=t.dir, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True)
        while agent.poll() is None and not picture.exists(): time.sleep(0.02)
        if not picture.exists(): raise RuntimeError(f"no picture: {agent.communicate()[0][-600:]}")
        t.marks.append(dict(name="s12_shot", host=round(picture.stat().st_mtime, 4), file="s12")); t.mark("s12_seen"); answer = agent.communicate(timeout=30)[0]; time.sleep(2.6); t.stop()
        (t.dir / "answer.json").write_text(answer); say("PICO CLI:", " ".join(answer.split())[:300]); t.cli("camera", "reset"); t.cam = Camera.again(t.dir); time.sleep(0.6); verdict(t)
        try: first = json.loads(answer)["data"]["originalPose"]; off = max(abs(float(v) - w) for v, w in zip(start, [*first["rotation"], *first["position"]]))
        except (ValueError, KeyError) as e: first, off = repr(e), 9
        say("PICO CLI started where the head was" if off < 0.002 else f"!! PICO CLI started from another pose: {first} instead of {start}")


if __name__ == "__main__":
    main()
