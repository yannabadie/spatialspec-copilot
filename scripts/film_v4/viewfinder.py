#!/usr/bin/env python3
"""Where a point of the room lands in the 2160 x 2158 picture for a given head pose. Used to plan camera moves on paper.

Raw room frame: x right, y up from the floor, z towards the viewer; the app's own frame is shifted by -0.256 m in z.
Focal 1287.1 px and head at (0, 1.65, 0): docs/evidence/contour-offset-table.md.
"""
import math

F, CX, CY, SHIFT = 1287.1, 1080.0, 1079.0, 0.256


def project(point, yaw=0.0, pitch=0.0, x=0.0, y=0.0, z=0.0, app_frame=False):
    p = exact(point, yaw, pitch, x, y, z, app_frame); return p and (round(p[0]), round(p[1]), round(p[2], 3))


def exact(point, yaw=0.0, pitch=0.0, x=0.0, y=0.0, z=0.0, app_frame=False):
    """The same place, not rounded: for a drawing that follows a slow move of the head."""
    px, py, pz = point; pz += SHIFT if app_frame else 0.0
    vx, vy, vz = px - x, py - (1.65 + y), pz - z
    a = math.radians(-yaw); c, s = math.cos(a), math.sin(a); vx, vz = c*vx + s*vz, -s*vx + c*vz
    a = math.radians(-pitch); c, s = math.cos(a), math.sin(a); vy, vz = c*vy - s*vz, s*vy + c*vz
    if vz >= -0.01: return None
    return CX + F*vx/-vz, CY - F*vy/-vz, -vz


def on_level(at, height, yaw=0.0, pitch=0.0, x=0.0, y=0.0, z=0.0, app_frame=False):
    """The point of a horizontal plane (a table top) that is at this place of the picture: (x, z)."""
    vx, vy, vz = (at[0] - CX) / F, (CY - at[1]) / F, -1.0
    a = math.radians(pitch); c, s = math.cos(a), math.sin(a); vy, vz = c*vy - s*vz, s*vy + c*vz
    a = math.radians(yaw); c, s = math.cos(a), math.sin(a); vx, vz = c*vx + s*vz, -s*vx + c*vz
    k = (height - (1.65 + y)) / vy; return x + k*vx, z + k*vz - (SHIFT if app_frame else 0.0)


def aim(target, x=0.0, y=0.0, z=0.0, app_frame=False):
    """Yaw and pitch that put `target` in the middle of the picture from this head position."""
    tx, ty, tz = target; tz += SHIFT if app_frame else 0.0
    dx, dy, dz = tx - x, ty - (1.65 + y), tz - z
    return math.degrees(math.atan2(-dx, -dz)), math.degrees(math.atan2(dy, math.hypot(dx, dz)))


if __name__ == "__main__":
    low = dict(yaw=-12, pitch=-50)
    for name, p in {"bay": (0.03, 0.74, -0.89), "table centre": (0.0, 0.54, -0.672)}.items():
        print(name, project(p, **low, app_frame=True))
