#!/usr/bin/env python3
"""Renders the v4 edit from the takes: pictures, overlays, subtitles, trial voice. 1920 x 1080, H.264, AAC.

    . scripts/film_v4/env.sh && python3 scripts/film_v4/voice_v4.py && python3 scripts/film_v4/audio_v4.py && python3 scripts/film_v4/render_v4.py
    … render_v4.py --overlays            # same pictures, new texts only

Adapted from render_room_spec_film_v31.py: same layout, same subtitle band, same pipeline.
"""
import argparse, concurrent.futures, json, os, re, subprocess
from pathlib import Path
import drawn, takes as T, timing, v4_plan as P

FF = T.FF
DARK, AMBER = "0B141E", "FFB547"


def run(cmd): subprocess.run(cmd, check=True)


# --- pictures ---------------------------------------------------------------------------------------------------------

def moving(keys, i, start):
    """ffmpeg expression of coordinate `i` of the view, for a piece that starts at film second `start`. `on` counts frames from 1."""
    t = f"((on-1)/{P.FPS})"; out = f"{keys[0][1][i]:.3f}"
    for (_, a, _), (at, b, seconds) in zip(keys, keys[1:]):
        u = f"clip(({t}-({at - start:.4f}))/{max(seconds, 0.01):.3f},0,1)"
        if abs(b[i] - a[i]) > 1e-6: out += f"+({b[i] - a[i]:.3f})*{u}*{u}*(3-2*{u})"
    return out


def view_filter(piece, w, h):
    keys = piece["views"]; a, b = piece["at"], piece["at"] + piece["dur"]
    active = [k for k in keys[1:] if k[0] < b and k[0] + k[2] > a]
    if not active:
        x, y, vw, vh = [k for k in keys if k[0] + k[2] <= a + 1e-6 or k is keys[0]][-1][1]
        return f"crop={round(vw)}:{round(vh)}:{round(x)}:{round(y)}:exact=1,scale={w}:{h}:flags=lanczos"
    x, y, vw, vh = (moving(keys, i, a) for i in range(4))
    corners = f"x0='{x}':y0='{y}':x1='{x}+{vw}':y1='{y}':x2='{x}':y2='{y}+{vh}':x3='{x}+{vw}':y3='{y}+{vh}'"
    return f"perspective={corners}:interpolation=cubic:sense=source:eval=frame,scale={w}:{h}:flags=lanczos"


def source(piece, extra=0.0):
    """Input options: starts a little early, so that the picture shown at time 0 is the one that was on screen then."""
    lead = min(0.3, piece["src"]); piece["lead"] = lead
    return ["-ss", f"{piece['src'] - lead:.4f}", "-t", f"{lead + (piece['dur'] + extra) * piece['speed'] + 0.5:.4f}", "-i", str(T.ROOT / piece["take"] / f"{piece['file']}.mp4")]


def chain(piece, w, h):
    return f"setpts=(PTS-{piece['lead']:.4f}/TB)/{piece['speed']},fps={P.FPS}:start_time=0,{view_filter(piece, w, h)},setsar=1,tpad=stop_mode=clone:stop_duration=2"


def render_shot(shot, folder):
    """One shot: its pieces one after the other. A wipe needs a little more of the piece before it."""
    out = folder / f"shot-{shot['n']:02d}.mp4"; pieces = shot["pieces"]; total = sum(p["frames"] for p in pieces); inputs = []; graph = []; left = shot.get("left", 0)
    wipe = next((p["wipe"] for p in pieces if p.get("wipe")), None)
    for i, p in enumerate(pieces):
        inputs += source(p, extra=wipe or 0.0); length = p["frames"] + (round(wipe * P.FPS) if wipe and i == 0 else 0)
        graph.append(f"[{i}:v]{chain(p, P.W - left, P.H)}{f',pad={P.W}:{P.H}:{left}:0:0x{DARK}' if left else ''},trim=end_frame={length},setpts=N/{P.FPS}/TB,settb=1/{P.FPS}[p{i}]")
    if wipe: graph.append(f"[p0][p1]xfade=transition=wiperight:duration={wipe}:offset={pieces[0]['dur']:.4f}[all]")
    else: graph.append("".join(f"[p{i}]" for i in range(len(pieces))) + f"concat=n={len(pieces)}:v=1[all]")
    fades = [f"fade=t=in:st=0:d={shot['fade_in']}"] if shot.get("fade_in") else []
    if shot.get("fade_out"): fades.append(f"fade=t=out:st={shot['dur'] - shot['fade_out']:.3f}:d={shot['fade_out']}")
    graph.append("[all]" + ",".join([*fades, "format=yuv420p"]) + "[v]")
    enc = ["-an", "-c:v", "libx264", "-preset", "veryfast", "-crf", "13", "-pix_fmt", "yuv420p", "-r", str(P.FPS), "-g", str(P.FPS), "-video_track_timescale", "60000"]
    run([FF, "-hide_banner", "-loglevel", "error", "-y", *inputs, "-filter_complex", ";".join(graph), "-map", "[v]", *enc, "-frames:v", str(total), str(out)])
    made = int(re.findall(r"frame=\s*(\d+)", subprocess.run([FF, "-hide_banner", "-i", str(out), "-map", "0:v", "-c", "copy", "-f", "null", "-"], capture_output=True, text=True).stderr)[-1])
    if made != total: raise RuntimeError(f"shot {shot['n']}: {made} pictures instead of {total}: a take ends too early")
    return shot["n"], out


# --- texts ------------------------------------------------------------------------------------------------------------

def colour(rgb, alpha="00"): return f"&H{alpha}{rgb[4:6]}{rgb[2:4]}{rgb[0:2]}"


def stamp(t):
    c = round(max(0.0, t) * 100); return f"{c // 360000}:{c // 6000 % 60:02d}:{c // 100 % 60:02d}.{c % 100:02d}"


def circle(r):
    """A circle of radius `r` as an ASS drawing."""
    k = 0.5523 * r; n = lambda v: f"{v + r:.1f}"
    arcs = [((k, -r), (r, -k), (r, 0)), ((r, k), (k, r), (0, r)), ((-k, r), (-r, k), (-r, 0)), ((-r, -k), (-k, -r), (0, -r))]
    return f"m {n(0)} {n(-r)} " + " ".join("b " + " ".join(f"{n(x)} {n(y)}" for x, y in a) for a in arcs)


def write_rings(shots, add):
    """A light ring where a finger presses or a pinch holds, as screen recorders draw it. It closes on the place, fills while the
    fingers are closed, and opens when they let go. The simulated hand itself is not drawn by the emulator."""
    fps = P.FPS; count = 0
    for ring in timing.rings(shots):
        s = next(x for x in shots if x["n"] == ring["shot"]); a, b, lead = ring["press"], ring["release"], ring["lead"]; path = ring["path"]; count += 1
        for i in range(round((max(a - lead, ring["since"]) - s["start"]) * fps), round((min(b + 0.40, s.end, ring["until"]) - s["start"]) * fps)):
            t = s["start"] + i / fps
            j = max((n for n, k in enumerate(path) if k[0] <= t), default=0); k = path[min(j + 1, len(path) - 1)]; h = path[j]
            u = min(1.0, max(0.0, (t - h[0]) / (k[0] - h[0]))) if k[0] > h[0] else 0.0; x, y = h[1] + (k[1] - h[1]) * u, h[2] + (k[2] - h[2]) * u
            piece = next((p for p in s["pieces"] if p["at"] - 1e-6 <= t < p["at"] + p["dur"] - 1e-6), s["pieces"][-1]); vx, vy, vw, vh = timing.view_at(piece["views"], t)
            left = s.get("left", 0); fx, fy = left + (x - vx) / vw * (P.W - left), (y - vy) / vh * P.H
            if not (left + 20 < fx < P.W - 20 and 20 < fy < P.H - 20): continue
            if t < a: q = (t - a + lead) / lead; r, alpha, inside = 74 - 38 * q * q, 1 - min(1.0, (t - a + lead) * 4.9), 1.0
            elif t <= b: r, alpha, inside = 34, 0.0, 0.42
            else: q = (t - b) / 0.40; r, alpha, inside = 34 + 34 * q, q, 1.0
            hexa = lambda v: f"&H{round(255 * min(1.0, max(0.0, v))):02X}&"; pos = rf"\an5\pos({fx:.1f},{fy:.1f})\shad0\p1"
            add(6, "Ring", t, t + 1 / fps, rf"{{{pos}\bord11\1a&HFF&\3c&H20140A&\3a{hexa(0.45 + 0.55 * alpha)}}}{circle(r)}")
            add(7, "Ring", t, t + 1 / fps, rf"{{{pos}\bord5.5\1c&HFFFFFF&\1a{hexa(inside)}\3c&HFFFFFF&\3a{hexa(alpha)}}}{circle(r)}")
    return count


def command(shot, rows):
    """The command of this shot, in the rows of the plan. They must be the words that its take ran, all of them, or the render stops."""
    ran = next(P.facts(p["take"])["command"] for p in shot["pieces"]); shown = " ".join(r.strip() for r in rows)
    if shown != ran: raise RuntimeError(f"shot {shot['n']} shows {shown!r}, its take ran {ran!r}")
    return "% " + r"\N".join(r.replace(" ", r"\h") for r in rows)


def one_of(spec):
    """« 1 of 17 »: the public list is read in the frozen version, and the render stops when it has another number of rows or another first one."""
    text = subprocess.run(["git", "-C", str(P.HERE), "show", f"{P.FROZEN}:{spec['source']}"], capture_output=True, text=True, check=True).stdout
    rows = {int(m[1]): re.sub(r"[*`]", "", m[2]) for m in re.finditer(r"^\| (\d+) \| (.+?) \|", text, re.M)}
    if len(rows) != spec["count"] or not rows[spec["row"]].startswith(spec["starts"]): raise RuntimeError(f"{spec['source']}: {len(rows)} rows, row {spec['row']}: {rows.get(spec['row'], '')[:90]}")


def traced(spec):
    """Words shown on the picture as something the agents found: they must be in the public logs of the frozen version."""
    text = subprocess.run(["git", "-C", str(P.HERE), "show", f"{P.FROZEN}:{spec['source']}"], capture_output=True, text=True, check=True).stdout
    if spec["has"] not in re.sub(r"[*`]", "", text): raise RuntimeError(f"{spec['source']} does not say {spec['has']!r}")


def write_drawn(shots, add):
    """The measures and the names drawn on the pictures, once per picture of the film: they follow the head."""
    amber = colour(AMBER); fps = P.FPS
    for s in shots:
        if not (s["gauges"] or s["names"]): continue
        for i in range(round(s["dur"] * fps)):
            t = s["start"] + i / fps; on = lambda x: x["at"][0] - 1e-6 <= t < x["at"][1] - 1e-6; paths = []
            for g in filter(on, s["gauges"]):
                at = lambda point: drawn.seen(s, t, point, g.get("frame", "module"))
                more, (x, y) = getattr(drawn, g["draw"])(at, *g.get("points", ())); paths += more; corner, dx, dy = g["put"]          # the label stands beside its measure, and follows it
                add(6, "Label", t, t + 1 / fps, rf"{{\an{corner}\pos({x + dx:.1f},{y + dy:.1f})\fs{g.get('size', 44)}}}{g['label']}")
            if paths: add(5, "Ring", t, t + 1 / fps, rf"{{\an7\pos(0,0)\p1\1c{amber}\bord2.5\3c&H20140A&\3a&H20&\shad0}}" + " ".join(paths))
            for n in filter(on, s["names"]): x, y = drawn.seen(s, t, n["on"], "module"); add(6, "Name", t, t + 1 / fps, rf"{{\pos({x:.1f},{y:.1f})}}{n['text']}")


def write_agents(shot, add):
    """The column on the left: one word for each job, lit when the voice says it, what an agent found under it, and the command."""
    x, y = 58, 124; jobs = shot["jobs"]
    for i, (at, word, *found) in enumerate(jobs):
        until = jobs[i + 1][0] if i + 1 < len(jobs) else shot.end; put = rf"{{\an7\pos({x},{y})"
        if at > shot["start"]: add(5, "Job", shot["start"], at, put + rf"\1c{colour('4A5B6B')}}}{word}")
        add(5, "Job", at, until, put + rf"\1c{colour(AMBER)}}}{word}")
        if until < shot.end: add(5, "Job", until, shot.end, put + "}" + word)
        if found: add(5, "Found", at, shot.end, rf"{{\an7\pos({x + 3},{y + 96})}}" + r"\N".join(found))
        y += 104 + 58 * len(found)


def write_ass(shots, cues, path):
    """Text sizes are chosen for a window 960 pixels wide: nothing under 13 pixels there."""
    box = colour(DARK, "1C")
    styles = [("Big", 58, 1, "FFFFFF", 4, 0, 18, 1), ("Tag", 34, 1, AMBER, 4, 0, 14, 7), ("Where", 26, 0, "E7EFF6", 4, 0, 10, 9), ("Sub", 40, 1, "FFFFFF", 1, 3, 1, 5),
              ("Card", 40, 1, "FFFFFF", 4, 0, 26, 1), ("Ring", 20, 0, "FFFFFF", 1, 0, 0, 5), ("Command", 46, 0, "FFFFFF", 1, 0, 0, 7),
              ("Label", 44, 1, AMBER, 4, 0, 14, 7), ("Name", 32, 1, "FFFFFF", 1, 3, 0, 5), ("Job", 84, 1, "FFFFFF", 1, 0, 0, 7), ("Found", 44, 1, "FFFFFF", 1, 0, 0, 7)]
    head = ["[Script Info]", "ScriptType: v4.00+", f"PlayResX: {P.W}", f"PlayResY: {P.H + P.BAND}", "WrapStyle: 0", "ScaledBorderAndShadow: yes", "YCbCr Matrix: TV.709", "", "[V4+ Styles]",
            "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding"]
    head += [f"Style: {n},{'Menlo' if n == 'Command' else 'Arial'},{size},{colour(c)},&H000000FF,{colour('101820')},{box},{-bold},0,0,0,100,100,0,0,{border},{outline},{shadow},{align},40,40,0,1" for n, size, bold, c, border, outline, shadow, align in styles]
    ev = []; add = lambda layer, style, a, b, text, margins="0,0,0": ev.append(f"Dialogue: {layer},{stamp(a)},{stamp(b)},{style},,{margins},,{text}")
    end = shots[-1].end
    add(3, "Where", 0, end - 0.85, rf"{{\an3\pos({P.W - 34},{P.H + P.BAND - 14})}}PICO Emulator · no headset")          # always there, in the subtitle band: it hides nothing
    for s in shots:
        edge = lambda margin, side=(): (3, P.W - margin) if "right" in side else (1, margin)          # texts at the foot of the picture, left unless the subject is there
        for a, b, text, *low in s["tags"]:          # top left, or just above the text at the foot of the picture when the app has something there ("low", and "right" for the other side)
            rows = max((x[2].count(r"\N") + 1 for x in s["texts"] if x[0] < b and x[1] > a and "top" not in x), default=0) if "low" in low else 0
            add(4, "Tag", a, b, (r"{\an%d\pos(%d,%d)}" % (*edge(54, low), P.H - 52 - 58 * rows - (36 if rows else 0)) if "low" in low else r"{\an7\pos(46,40)}") + text)
        for a, b, text, *side in s["texts"]:
            corner, x = edge(58, side); add(5, "Big", a, b, r"{\an%d\pos(%d,%d)}" % ((corner + 6, x, 48) if "top" in side else (corner, x, P.H - 48)) + text)
        if s.get("jobs"): write_agents(s, add)
        if s.get("command"): a, b, rows = s["command"]; add(5, "Command", a, b, rf"{{\an7\pos(58,{P.H - 60 * len(rows) - 130})}}" + command(s, rows))
        if s.get("one_of"): one_of(s["one_of"])
        for spec in s.get("traced", ()): traced(spec)
        for p in s["photo"]:          # the picture has just been taken: a white edge, and the name of the file
            a, b = p["at"]; x, w, h, e = s.get("left", 0), P.W, P.H, 14; sides = [drawn.line((x, e / 2), (w, e / 2), e), drawn.line((x, h - e / 2), (w, h - e / 2), e), drawn.line((x + e / 2, 0), (x + e / 2, h), e), drawn.line((w - e / 2, 0), (w - e / 2, h), e)]
            add(6, "Ring", a, b, r"{\an7\pos(0,0)\p1\bord0\shad0}" + " ".join(sides)); add(6, "Command", a, b, rf"{{\an7\pos(58,{h - 96})\1c{colour(AMBER)}}}{p['text']}")
        if s.get("card"): add(5, "Card", s["start"] + 0.4, s.end, rf"{{\an1\pos(66,{P.H - 56})\fs62}}{s['card'][0]}\N{{\fs42\b0}}" + r"\N".join(s["card"][1:]))
    write_drawn(shots, add); print(write_rings(shots, add), "rings")
    for a, b, text in cues: add(2, "Sub", a, b, rf"{{\an5\pos({P.W // 2},{P.H + 48})}}{text}")
    path.write_text("\n".join(head + ["", "[Events]", "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text"] + ev) + "\n")


def write_srt(cues, path):
    s = lambda t: "{:02d}:{:02d}:{:02d},{:03d}".format(*(lambda ms: (ms // 3600000, ms // 60000 % 60, ms // 1000 % 60, ms % 1000))(round(t * 1000)))
    path.write_text("\n".join(f"{i}\n{s(a)} --> {s(b)}\n{text}\n" for i, (a, b, text) in enumerate(cues, 1)))


# --- film -------------------------------------------------------------------------------------------------------------

def main():
    p = argparse.ArgumentParser(description=__doc__); p.add_argument("--overlays", action="store_true", help="keep the pictures already rendered"); p.add_argument("--shots", help="render only these shots again, for example 5,6")
    p.add_argument("--silent", action="store_true", help="no sound track"); a = p.parse_args(); out = P.BUILD; (out / "shots").mkdir(parents=True, exist_ok=True)
    shots = timing.build(); seconds = timing.spoken(); cues = timing.subtitles(shots, seconds); total = shots[-1].end
    for line in timing.check(shots, seconds): print("!!", line)
    name = "spatialspec-copilot-film-v4"; ass = out / f"{name}.ass"; write_ass(shots, cues, ass); write_srt(cues, out / f"{name}-en.srt")
    (out / f"{name}-timeline.json").write_text(json.dumps(dict(seconds=total, fps=P.FPS, app=P.FROZEN, shots=shots, subtitles=cues), indent=1, ensure_ascii=False) + "\n")
    if not a.overlays:
        todo = [s for s in shots if not a.shots or str(s["n"]) in a.shots.split(",")]
        with concurrent.futures.ThreadPoolExecutor(int(os.environ.get("FILM_JOBS", "4"))) as pool:
            for n, f in pool.map(lambda s: render_shot(s, out / "shots"), todo): print("shot", n, f.name, flush=True)
        (out / "concat.txt").write_text("".join(f"file 'shots/shot-{s['n']:02d}.mp4'\n" for s in shots))
        run([FF, "-hide_banner", "-loglevel", "error", "-y", "-f", "concat", "-safe", "0", "-i", str(out / "concat.txt"), "-c", "copy", str(out / "pictures.mp4")])
    graph = (f"[0:v]split=2[base][ext];[ext]crop={P.W}:{P.BAND}:0:{P.H - P.BAND},gblur=sigma=18,eq=brightness=-0.30[extb];[base]pad={P.W}:{P.H + P.BAND}:0:0:0x{DARK}[pad];[pad][extb]overlay=0:{P.H},"
             f"drawbox=x=0:y={P.H}:w={P.W}:h={P.BAND}:color=0x{DARK}@0.72:t=fill,ass={ass.name},fade=t=out:st={total - 0.85:.2f}:d=0.85[v]")
    film = out / f"{name}-1080p.mp4"; sound = [] if a.silent else ["-i", str(out / "final-mix.wav")]
    subprocess.run([FF, "-hide_banner", "-loglevel", "error", "-y", "-i", str(out / "pictures.mp4"), *sound, "-filter_complex", graph, "-map", "[v]", *([] if a.silent else ["-map", "1:a:0", "-c:a", "aac", "-b:a", "192k", "-ar", "48000"]),
                    "-c:v", "libx264", "-preset", "medium", "-crf", "17", "-profile:v", "high", "-pix_fmt", "yuv420p", "-r", str(P.FPS), "-g", str(2 * P.FPS), "-t", f"{total:.3f}", "-movflags", "+faststart",
                    "-metadata", f"title={P.TITLE}", "-metadata", f"comment={P.COMMENT}", str(film)], check=True, cwd=out)
    print(f"{film}  {total:.2f} s  {film.stat().st_size / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
