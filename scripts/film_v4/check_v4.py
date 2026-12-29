#!/usr/bin/env python3
"""Pictures to read before showing the edit: every overlay at its start, middle and end, 960 pixels wide, with the film time.

    python3 scripts/film_v4/check_v4.py <film.mp4> [shot,shot…]

Each overlay must be true in the three pictures, and every text of the app must be readable at this size. Without a list of shots,
also says where the picture stays still for more than four seconds.
"""
import concurrent.futures, json, subprocess, sys
from pathlib import Path
import takes as T, v4_plan as P


def stills(film, longest=4.0, every=0.25):
    """Passages where the picture does not change for more than `longest` seconds: [(from, to)]. Texts count as a change."""
    raw = subprocess.run([T.FF, "-hide_banner", "-loglevel", "error", "-i", str(film), "-vf", f"fps={1 / every},crop={P.W}:{P.H}:0:0,scale=96:48:flags=area,format=gray", "-f", "rawvideo", "-"], capture_output=True, check=True).stdout
    n = 96 * 48; pics = [raw[i:i + n] for i in range(0, len(raw) - n + 1, n)]; out = []; since = 0
    for i in range(1, len(pics) + 1):
        if i == len(pics) or sum(abs(a - b) for a, b in zip(pics[i - 1], pics[i])) / n > 0.25:          # a key frame alone changes the grey levels by 0.2
            if (i - 1 - since) * every > longest: out.append((since * every, (i - 1) * every))
            since = i
    return out


def main():
    film = Path(sys.argv[1]).resolve(); only = {int(x) for x in sys.argv[2].split(",")} if len(sys.argv) > 2 else None
    plan = json.loads(film.with_name(film.name.replace("-1080p.mp4", "-timeline.json")).read_text()); out = P.BUILD / "check"; out.mkdir(exist_ok=True); jobs = []
    for s in plan["shots"]:
        if only and s["n"] not in only: continue
        spans = [(a, b) for a, b, *_ in s["texts"] + s["tags"] + ([s["command"]] if s.get("command") else [])] or [(s["start"], s["start"] + s["dur"])]
        times = sorted({round(t, 1) for a, b in spans for t in (a + 0.15, (a + b) / 2, b - 0.15)}); kept = []
        for t in times:
            if not kept or t - kept[-1] >= 0.4: kept.append(t)
        jobs.append((s["n"], kept))
    def sheet(job):
        n, times = job; inputs = []; graph = []
        for i, t in enumerate(times):
            inputs += ["-ss", str(t), "-i", str(film)]
            graph.append(f"[{i}:v]trim=end_frame=1,scale=960:-2,drawtext=fontfile=/System/Library/Fonts/Supplemental/Arial.ttf:text='shot {n}  {t} s':x=8:y=h-22:fontsize=16:fontcolor=yellow:box=1:boxcolor=black[f{i}]")
        cols = 2; pad = len(times) % cols
        if pad: graph.append(f"color=black:s=960x540:d=0.1,trim=end_frame=1[f{len(times)}]")
        k = len(times) + (1 if pad else 0); layout = "|".join(f"{(i % cols) * 960}_{(i // cols) * 540}" for i in range(k))
        graph.append("".join(f"[f{i}]" for i in range(k)) + f"xstack=inputs={k}:layout={layout}[v]"); f = out / f"shot-{n:02d}.png"
        subprocess.run([T.FF, "-hide_banner", "-loglevel", "error", "-y", *inputs, "-filter_complex", ";".join(graph), "-map", "[v]", "-frames:v", "1", str(f)], check=True); return f, times
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        for f, times in pool.map(sheet, jobs): print(f.name, times)
    if not only: print("still for more than 4 s:", stills(film) or "nowhere")


if __name__ == "__main__":
    main()
