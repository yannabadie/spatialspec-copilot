"""What the edit draws on the pictures: the two gaps of the module with the names of its parts, and the distance between the table and its outline.

Every line starts from a place of the room, in metres. The head pose of each picture (`camera.csv`) says where this place is in it, so the lines
stay on their subject while the head moves. Nothing of the app is changed: these are lines on top, like the rings.
"""
import bisect, csv, functools, math
import takes as T, timing, v4_plan as P
from viewfinder import exact

TURN = math.radians(18)          # how the module stands on the table
# Rev A, as the app measures it (SpatialSpecModels.kt), metres from the middle of the module: the bay ends 89.5 mm from the axis and the core starts
# at 70, so the cable gets 19.5; the top of the bay is at 70 mm and the LiDAR turret starts at 75, so the LiDAR gets 5.
CABLE = ((-0.0895, -0.044, 0.050), (-0.070, -0.044, 0.050))
BAY_TOP = ((-0.108, 0.070, 0.030), (-0.060, 0.070, 0.030))
LIDAR_FOOT = ((-0.098, 0.075, 0.030), (-0.050, 0.075, 0.030))


@functools.lru_cache(None)
def poses(take):
    rows = [(float(r["host_epoch"]), tuple(float(r[k]) for k in ("yaw", "pitch", "x", "y", "z"))) for r in csv.DictReader(open(T.ROOT / take / "camera.csv")) if r["host_epoch"] != "host_epoch"]
    return [h for h, _ in rows], [p for _, p in rows]


def head(take, host):
    """Head pose at this second of the Mac clock, between the two poses sent around it. The nod at the start of a file is a jump, never a way."""
    times, all_ = poses(take); i = bisect.bisect_right(times, host)
    if i == 0: return all_[0]
    if i == len(times) or times[i] - times[i - 1] > 0.1: return all_[i - 1]
    u = (host - times[i - 1]) / (times[i] - times[i - 1]); return tuple(a + (b - a) * u for a, b in zip(all_[i - 1], all_[i]))


@functools.lru_cache(None)
def module(take):
    """Where this take found the module on the table (`scenes.find_module`)."""
    return next(m["module"] for m in T.marks(take)["marks"] if m["name"] == "workbench")


def on_module(point, take):
    x, y, z = point; c, s = math.cos(TURN), math.sin(TURN); mx, my, mz = module(take); return mx + x * c - z * s, my + y, mz + x * s + z * c


def seen(shot, t, point, frame):
    """Where a place is in the film at second `t`: (x, y) in the 1920 x 960 picture. `frame`: "module", "app" or "room"."""
    piece = next((p for p in shot["pieces"] if t < p["at"] + p["dur"] - 1e-6), shot["pieces"][-1]); take = piece["take"]
    host = T.first_picture(take, piece["file"])[0] + piece["src"] + (t - piece["at"]) * piece["speed"]
    x, y, _ = exact(on_module(point, take) if frame == "module" else point, *head(take, host), app_frame=frame != "room")
    vx, vy, vw, vh = timing.view_at(piece["views"], t); left = shot.get("left", 0); return left + (x - vx) / vw * (P.W - left), (y - vy) / vh * P.H


# --- shapes, in the drawing language of ASS ----------------------------------------------------------------------------

def line(a, b, width):
    dx, dy = b[0] - a[0], b[1] - a[1]; n = math.hypot(dx, dy) or 1.0; ox, oy = -dy / n * width / 2, dx / n * width / 2
    return "m " + " l ".join(f"{x:.1f} {y:.1f}" for x, y in ((a[0] + ox, a[1] + oy), (b[0] + ox, b[1] + oy), (b[0] - ox, b[1] - oy), (a[0] - ox, a[1] - oy)))


def tip(a, b, size):
    """An arrow head on `b`, coming from `a`."""
    dx, dy = b[0] - a[0], b[1] - a[1]; n = math.hypot(dx, dy) or 1.0; ux, uy = dx / n, dy / n; back = (b[0] - ux * size, b[1] - uy * size)
    return f"m {b[0]:.1f} {b[1]:.1f} l {back[0] - uy * size * 0.5:.1f} {back[1] + ux * size * 0.5:.1f} l {back[0] + uy * size * 0.5:.1f} {back[1] - ux * size * 0.5:.1f}"


def middle(a, b): return (a[0] + b[0]) / 2, (a[1] + b[1]) / 2


def cable(at):
    """The gap between the bay and the core, side to side: a mark on each side and an arrow between them. Also where its label goes."""
    a, b = (at(p) for p in CABLE); marks = [line(at((x, y - 0.024, z)), at((x, y + 0.030, z)), 6) for x, y, z in CABLE]
    return [*marks, line(a, b, 6), tip(b, a, 12), tip(a, b, 12)], middle(a, b)


def lidar(at, moved=0.0):
    """The gap between the top of the bay and the underside of the LiDAR turret, up and down: a small bar on each, five millimetres apart, and an arrow
    that points at them from above and from below, as on a drawing when the gap is too small to hold one. `moved`: how far a hand has pulled the bay to the side."""
    (x, y, z), end = BAY_TOP; bay = (x + moved, y, z), end; low, high = middle(*(at(p) for p in BAY_TOP)), middle(*(at(p) for p in LIDAR_FOOT)); x = (x + end[0]) / 2; above, below = at((x + 0.005, 0.190, z)), at((x + 0.005, 0.015, z))
    return [line(*(at(p) for p in bay), 3), line(*(at(p) for p in LIDAR_FOOT), 3), line(above, high, 5), tip(above, high, 17), line(below, low, 5), tip(below, low, 17)], above


def apart(at, near, far):
    """The distance between two lines of the room: a mark on each, an arrow between them."""
    a, b = at(near), at(far); return [line((a[0] - 46, a[1]), (a[0] + 46, a[1]), 7), line((b[0] - 46, b[1]), (b[0] + 46, b[1]), 7), line(a, b, 7), tip(b, a, 26), tip(a, b, 26)], middle(a, b)
