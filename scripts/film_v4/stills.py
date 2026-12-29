#!/usr/bin/env python3
"""Pictures of the edit without rendering it: the real source, the view, the texts, the rings and the subtitle of each moment.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/stills.py out.png s6 s8x10 s6@s06_applied+0.4 12.5

s6: six moments of shot 6 · s8x10: ten moments of shot 8 · s6@mark+0.4: around a mark of the take · 12.5: that second of the film.
Three seconds for a dozen pictures: tune the views and the texts here, render when they are right.
"""
import re, subprocess, sys, tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import render_v4 as R, takes as T, timing, v4_plan as P

WIDTH, COLUMNS = 960, 3
QUIET = [T.FF, "-hide_banner", "-loglevel", "error", "-y"]
FONT = "/System/Library/Fonts/Supplemental/Arial.ttf"


def moments(shots, what):
    """Film seconds of one word of the command line."""
    m = re.fullmatch(r"s(\d+)(?:x(\d+))?(?:@(\w+?)([+-][\d.]+)?)?", what)
    if not m: return [float(what)]
    shot = next(s for s in shots if s["n"] == int(m[1]))
    if m[3]: return [shot.when((m[3], float(m[4] or 0)))]
    n = int(m[2] or 6); return [shot["start"] + shot["dur"] * (i + 0.5) / n for i in range(n)]


def picture(shots, texts, t, out):
    """One moment as the film shows it. A wipe is not drawn: the piece that starts there is shown alone."""
    shot = next(s for s in shots if s["start"] - 1e-6 <= t < s.end + 1e-3); piece = next(p for p in shot["pieces"] if t < p["at"] + p["dur"] + 1e-3)
    x, y, w, h = map(round, timing.view_at(piece["views"], t)); inputs = ["-ss", f"{piece['src'] + (t - piece['at']) * piece['speed']:.3f}", "-i", str(T.ROOT / piece["take"] / f"{piece['file']}.mp4")]
    left = shot.get("left", 0); graph = f"[0:v]trim=end_frame=1,crop={w}:{h}:{x}:{y}:exact=1,scale={P.W - left}:{P.H}:flags=lanczos,setsar=1,pad={P.W}:{P.H}:{left}:0:0x{R.DARK}[a];"
    label = f"drawtext=fontfile={FONT}:text='{shot['n']} | {t:.2f}':x=w-tw-6:y=h-th-4:fontsize=16:fontcolor=yellow:box=1:boxcolor=black"
    graph += f"[a]pad={P.W}:{P.H + P.BAND}:0:0:0x{R.DARK},setpts={t:.4f}/TB,ass={texts},setpts=0,scale={WIDTH}:-2,{label}[v]"
    subprocess.run([*QUIET, *inputs, "-filter_complex", graph, "-map", "[v]", "-frames:v", "1", str(out)], check=True)
    if not out.exists(): raise SystemExit(f"nothing at {t:.2f} s: the take {piece['take']}/{piece['file']} ends before")
    return out


def main():
    out, *words = sys.argv[1:]; shots = timing.build(); times = [t for w in words for t in moments(shots, w)]
    with tempfile.TemporaryDirectory() as tmp:
        texts = Path(tmp) / "texts.ass"; R.write_ass(shots, timing.subtitles(shots, timing.spoken()), texts)
        with ThreadPoolExecutor(4) as pool: files = list(pool.map(lambda a: picture(shots, texts, a[1], Path(tmp) / f"{a[0]:03d}.png"), enumerate(times)))
        high = round(WIDTH * (P.H + P.BAND) / P.W / 2) * 2; places = "|".join(f"{i % COLUMNS * WIDTH}_{i // COLUMNS * high}" for i in range(len(files)))
        sheet = "".join(f"[{i}:v]" for i in range(len(files))) + f"xstack=inputs={len(files)}:layout={places}:fill=black" if len(files) > 1 else "null"
        subprocess.run([*QUIET, *(x for f in files for x in ("-i", str(f))), "-filter_complex", sheet, "-frames:v", "1", out], check=True)
    print(out, ", ".join(f"{t:.2f}" for t in times))


if __name__ == "__main__":
    main()
