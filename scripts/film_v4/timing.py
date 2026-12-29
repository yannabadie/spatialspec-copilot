"""Turns the edit plan and the marks of the takes into exact film times.

A piece is a run of one file at one speed.
"""
import json, re
import takes as T
import v4_plan as P


def frames(seconds):
    return round(seconds * P.FPS)


class Shot(dict):
    """A shot of the plan with `start`, `dur`, `pieces`, and `when()` to place an event in film seconds."""

    def when(self, x):
        """Film second of a number (seconds from the start of the shot) or of an event of its takes, ("mark", offset). An event that falls in
        a part left out is where the next piece starts."""
        if not isinstance(x, tuple): return self["start"] + min(max(x, 0), self["dur"])
        mark, offset = x
        for take, file in dict.fromkeys((p["take"], p["file"]) for p in self["pieces"]):
            try: s = T.position(take, file, mark, offset)
            except KeyError: continue
            same = [p for p in self["pieces"] if (p["take"], p["file"]) == (take, file)]
            for p in same:
                if s < p["src"]: return p["at"]
                if s <= p["src"] + p["dur"] * p["speed"] + 1e-6: return p["at"] + (s - p["src"]) / p["speed"]
            return same[-1]["at"] + same[-1]["dur"]
        raise KeyError(f"shot {self['n']}: no mark {mark!r} in its takes")

    @property
    def end(self): return self["start"] + self["dur"]


def fill(text, plan):
    """The values written on the picture come from the takes of this shot: gap after the pull, real wait, length of a cut."""
    values = {k: v for c in plan["clips"] for k, v in P.facts(c["take"]).items()}; return re.sub(r"\{(\w+)\}", lambda m: str(values[m[1]]), text)          # {\fs44} is a size, not a value


def label(speed):
    """How a speed is written on the picture."""
    return "×½ speed" if speed == 0.5 else f"×{speed} speed"


def ease_views(keys, when, aspect):
    """[(film second where the move starts, (x, y, width, height), seconds of the move)]. A move of 0 second is a cut: it falls
    between two pictures, so that no picture is half way."""
    out = []
    for at, view, seconds in keys:
        x, y, w = view; h = w / aspect; t = when(at)
        assert 0 <= x and x + w <= 2160 and 0 <= y and y + h <= 2158, f"view {view} leaves the picture"
        out.append((t if seconds or not out else (frames(t) - 0.5) / P.FPS, (x, y, w, h), seconds))
    assert all(a[0] <= b[0] + 1e-6 for a, b in zip(out, out[1:])), f"the views are not in order: {[round(k[0], 2) for k in out]}"
    return out


def build():
    """The whole film: a list of Shot, in order, with absolute film times on whole frames."""
    shots = []; now = 0                 # `now` counts frames
    for plan in P.SHOTS:
        s = Shot(plan, start=now / P.FPS, pieces=[]); at = now; before = None
        for c in plan["clips"]:
            speed = c.get("speed", 1); src = T.position(c["take"], c["file"], *c["at"])
            if before and (before["take"], before["file"]) == (c["take"], c["file"]) and abs(src - before["src"] - before["dur"] * before["speed"]) < 0.5 * speed / P.FPS + 0.5 * before["speed"] / P.FPS + 0.02:
                src = before["src"] + before["dur"] * before["speed"]          # the next picture of the same run, not one picture more or less
            n = frames((T.position(c["take"], c["file"], *c["to"]) - src) / speed if "to" in c else c.get("len", plan.get("dur")))
            assert n > 0, f"shot {plan['n']}: a clip ends before it starts ({c['at']} to {c.get('to')})"
            p = dict(take=c["take"], file=c["file"], src=src, dur=n / P.FPS, speed=speed, at=at / P.FPS, frames=n, wipe=c.get("wipe")); s["pieces"].append(p); before = p; at += n
        s["dur"] = (at - now) / P.FPS; now = at; shots.append(s)
        assert "dur" not in plan or frames(plan["dur"]) == frames(s["dur"]), f"shot {plan['n']}: clips and length differ"
        views = ease_views(plan["views"], s.when, (P.W - plan.get("left", 0)) / P.H)          # `left`: a column without a picture
        for p in s["pieces"]: p["views"] = views
        for key in ("texts", "tags"): s[key] = [(round(s.when(a), 3), round(s.when(b), 3), *(fill(w, plan) for w in more)) for a, b, *more in plan.get(key, [])]
        if "command" in plan: s["command"] = [round(s.when(x), 3) for x in plan["command"][:2]] + list(plan["command"][2:])
        if "jobs" in plan: s["jobs"] = [(round(s.when(at), 3), *words) for at, *words in plan["jobs"]]
        for key in ("gauges", "names", "photo"): s[key] = [dict(x, at=[round(s.when(at), 3) for at in x["at"]]) for x in plan.get(key, [])]
    return shots


def view_at(keys, t):
    """The part of the source on screen at film second `t`: the same sum of eased moves as in render_v4.moving."""
    out = list(keys[0][1])
    for (_, a, _), (at, b, seconds) in zip(keys, keys[1:]):
        u = min(1.0, max(0.0, (t - at) / max(seconds, 0.01))); u = u * u * (3 - 2 * u); out = [o + (q - p) * u for o, p, q in zip(out, a, b)]
    return out


def rings(shots):
    """Presses and pinches that fall in the film, read in the marks: [dict(shot, press, release, lead, path=[(film second, source x, source y)])].
    `lead` is how long before the press its ring starts to close; no ring goes on after `until`, the end of its piece or the next cut. A hand
    that pulls leaves its way in the mark (`path`). A press by label or by PICO CLI is marked when the tool answers: the button went down 0.3 s before,
    and the picture has often changed already."""
    out = []
    for s in shots:
        for p in s["pieces"]:
            zero = T.first_picture(p["take"], p["file"])[0]; film = lambda host: p["at"] + (host - zero - p["src"]) / p["speed"]
            for m in T.marks(p["take"])["marks"]:
                if m.get("file") != p["file"] or not m.get("at"): continue
                x = m["host"] - (0.0 if m.get("how", "hand") == "hand" else 0.3)
                path = [(film(t), *xy) for t, *xy in m.get("path", [])] or [(film(x), *m["at"])]
                if x - zero >= p["src"] + p["dur"] * p["speed"] or (path[-1][0] if len(path) > 1 else film(x)) < p["at"]: continue          # a hand that already holds when the piece starts keeps its ring
                until = min([p["at"] + p["dur"]] + [t for t, _, seconds in p["views"] if not seconds and t > max(film(x), p["at"] + 0.02)])
                out.append(dict(shot=s["n"], press=film(x), release=path[-1][0] if len(path) > 1 else film(x) + 0.16, path=path, lead=1.0 if m["name"] in P.SLOW else 0.45, since=p["at"], until=until, what=m["name"], how=m.get("how", "hand")))
    return out


def spoken():
    """Length of each recorded sentence, written by voice_v4.py: {shot: [seconds, …]}."""
    return {int(n): x for n, x in json.loads((P.BUILD / "voice/voice.json").read_text())["seconds"].items()}


def voices(shots, seconds):
    """Where each sentence goes: [(shot, its place in the shot, film second, length, subtitles, last film second it may use)]. A sentence that starts
    before its shot (a negative number) shortens the room of the one before."""
    out = [(s, i, s["start"] + at if not isinstance(at, tuple) and at < 0 else s.when(at), seconds[s["n"]][i], lines) for s in shots for i, (at, _, lines) in enumerate(s["voice"])]
    return [(*x, min([x[0].end] + [y[2] for y in out[k + 1:k + 2]])) for k, x in enumerate(out)]


def subtitles(shots, seconds):
    """Each sentence is cut in the lines of the plan, in proportion of their letters, over the length really spoken."""
    out = []
    for _, _, t, length, lines, limit in voices(shots, seconds):
        total = sum(map(len, lines))
        for i, c in enumerate(lines):
            d = length * len(c) / total
            out.append((round(t, 3), round(min(limit - 0.04, t + d + (0.35 if i == len(lines) - 1 else -0.04)), 3), c)); t += d
    return out


def check(shots, seconds):
    """What would be wrong in the film, in words. Empty when everything fits."""
    bad = []; total = shots[-1].end
    if total > P.LONGEST: bad.append(f"the film lasts {total:.1f} s, more than {P.LONGEST:.0f}")
    for s, i, t, length, _, limit in voices(shots, seconds):
        if t + length > limit - 0.15: bad.append(f"shot {s['n']}, sentence {i + 1}: {t + length - limit + 0.15:.2f} s too long")
    for s in shots:
        for p in s["pieces"]:
            if p["speed"] != 1 and not any(a < p["at"] + 0.1 and b > p["at"] + p["dur"] - 0.1 and label(p["speed"]) in text for a, b, text, *_ in s["tags"] + s["texts"]): bad.append(f"shot {s['n']}: {label(p['speed'])} is not written on the whole piece")
        for a, b, text, *_ in s["texts"]:
            if b - a < 1.6: bad.append(f"shot {s['n']}: « {text} » stays {b - a:.1f} s")
            if max(map(len, re.sub(r"\{.*?\}", "", text.split(r"\N{")[0]).split(r"\N"))) > 42: bad.append(f"shot {s['n']}: a row of « {text} » has more than 42 letters")
        for (a, b, t1, *_), (c, d, t2, *_) in zip(s["texts"], s["texts"][1:]):
            if c < b - 1e-6: bad.append(f"shot {s['n']}: « {t1} » and « {t2} » overlap")
    return bad


if __name__ == "__main__":
    shots = build()
    for s in shots:
        print(f"shot {s['n']:2d}  {s['start']:7.2f} → {s.end:7.2f}  {s['dur']:5.2f} s  " + "  ".join(f"{p['take']}/{p['file']} {p['src']:.2f}+{p['dur']:.2f}" + (f" ×{p['speed']}" if p["speed"] != 1 else "") for p in s["pieces"]))
        for key in ("tags", "texts"):
            for x in s[key]: print(f"          {key[:-1]:5s} {x[0]:7.2f} → {x[1]:7.2f}  " + " · ".join(x[2:]))
    if (P.BUILD / "voice/voice.json").exists():
        for line in check(shots, spoken()): print("!!", line)
