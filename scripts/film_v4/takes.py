"""Reads the takes back: exact time of the first picture (from the nod at the start), marks, app sounds."""
import functools, json, os, re, subprocess
from pathlib import Path

FF = os.environ.get("FF", str(Path.home() / ".local/bin/ffmpeg"))
ROOT = Path(os.environ.get("FILM_TAKES", Path(__file__).resolve().parent / "takes")).resolve()
SOUND = re.compile(r"^\s*(\d+\.\d+).*Played 3D ECS SFX (sfx_\w+) at .*\(gain=([\d.]+)\)")


@functools.lru_cache(None)
def marks(take):
    return json.loads((ROOT / take / "marks.json").read_text())


def thumbnails(path, start=0.0, seconds=4.0, side=48):
    """Small grey pictures with their time stamps."""
    r = subprocess.run([FF, "-hide_banner", "-ss", str(start), "-t", str(seconds), "-i", str(path), "-map", "0:v:0", "-vf",
                        f"scale={side}:{side}:flags=area,format=gray,showinfo", "-fps_mode", "passthrough", "-f", "rawvideo", "-"], capture_output=True)
    times = [float(x) for x in re.findall(r"pts_time:([0-9.]+)", r.stderr.decode(errors="replace"))]; n = side * side
    return [(start + t, r.stdout[i*n:(i + 1)*n]) for i, t in enumerate(times) if len(r.stdout) >= (i + 1)*n]


@functools.lru_cache(None)
def first_picture(take, name):
    """Mac time of time stamp 0 in the file. The nod gives two jumps of the whole picture, a quarter of a second apart."""
    f = next(f for f in marks(take)["files"] if f["name"] == name); pics = thumbnails(ROOT / take / f"{name}.mp4", seconds=f.get("search", 4.0))
    jump = [(sum(abs(a - b) for a, b in zip(p, q)) / len(p), t) for (_, p), (t, q) in zip(pics, pics[1:])]
    if not jump: return f["asked"] + 0.4, "no picture"
    top = max(j for j, _ in jump); high = [t for j, t in jump if j > 0.45 * top and top > 0.6]
    for t in high:
        if any(0.12 < u - t < 0.45 for u in high): return f["clap"] - t, "nod"
    return f["asked"] + 0.4, f"nod not found (largest jump {top:.2f})"


def position(take, name, mark, offset=0.0, nth=0):
    """Seconds into the file for a mark of the take."""
    got = [m for m in marks(take)["marks"] if m["name"] == mark and m.get("file") == name]
    if not got: raise KeyError(f"{take}/{name}: no mark {mark!r}; there are {sorted({m['name'] for m in marks(take)['marks'] if m.get('file') == name})}")
    return got[nth]["host"] + offset - first_picture(take, name)[0]


def sounds(take, name, start, seconds):
    """App sounds heard during a piece of the file: [(seconds from the start of the piece, file, gain)]."""
    info = marks(take); zero = first_picture(take, name)[0] + info["device_minus_host"] + start; out = []
    for line in (ROOT / take / "log.txt").read_text().splitlines():
        m = SOUND.match(line)
        if m and 0 <= float(m[1]) - zero < seconds: out.append((round(float(m[1]) - zero, 3), m[2] + ".wav", float(m[3])))
    return out


if __name__ == "__main__":
    import sys
    for take in sys.argv[1:] or sorted(p.parent.name for p in ROOT.glob("*/marks.json")):
        for f in marks(take)["files"]:
            if (ROOT / take / f"{f['name']}.mp4").exists(): print(take, f["name"], first_picture(take, f["name"]), f.get("fps"))
