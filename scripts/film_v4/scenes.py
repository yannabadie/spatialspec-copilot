"""What the takes share: the place of the module on the table, the head poses, and the preparation off camera.

Three rules of the app of 25 December decide the poses:
- The panels rest: they stay where they are while the head is within 15 cm of the place where they settled, and glide beyond that. Every
  filmed move stays inside 14 cm, so nothing glides in the picture.
- The simulated hand aims from the place where the head was at the start. Buttons are pressed from READ: head at its start place, only turned.
- The module is slid by hand to the side of the table without the bowl, as a person would do.
"""
import json, math, os, re, time, urllib.request
from filmlib import LOW_POSE, PKG, REC1, SERIAL, SIDE, SYSTEM_UI, TAKES, Hand, adb, say
from viewfinder import aim, on_level, project

# Room of viewfinder.py, app frame, metres. The recorder shows the left eye, 3.2 cm from the app's own axis: it is counted in these values.
AUTO = (0.222, 0.732, -0.910)            # where the app sets the module down on the living-room table
SLIDE = (-0.232, 0.055)                  # the way of the module when the hand pulls the table (x, z)
MODULE = [AUTO[0] + SLIDE[0], AUTO[1], AUTO[2] + SLIDE[1]]          # where the module is: `find_module` writes the real place here, and the head poses follow
ALONG = (0.951, 0.0, 0.309)              # its cable side: the module stands 18 degrees turned
TABLE = 0.545                            # height of the table top
KEPT = (1.04, 2.86)                      # where the module stays in the picture, degrees from the middle: under its sign
SIGN = (1091, 757)                       # the line « cable gap » of the sign at READ: always read well, the first line is not
WHERE = TAKES / "module.json"            # the place found by the last take, for a take that goes on from the app as it is


def at(x=0.0, y=0.0, z=0.0, look=MODULE, off=KEPT):
    """Head pose at this place (metres from the start: right, up, back), turned so that the module keeps its place in the picture."""
    yaw, pitch = aim(look, x, y, z, app_frame=True); return dict(yaw=yaw + off[0], pitch=pitch + off[1], x=x, y=y, z=z)


LOW = dict(LOW_POSE, x=0.0, y=0.0, z=0.0)          # the module where the app sets it down
READ = at()                                        # sign, module and Gemini's panel in one picture, at reading size
PULL = at(-0.057, -0.257, -0.178)                  # closer, on the line from the start place to the bay: the hand aims right from both


def bay():
    """The avionics bay of the plan as drawn."""
    return MODULE[0] - 0.158, 0.742, MODULE[2] - 0.030


def stand(x, z):
    """The module is there: the head poses follow."""
    MODULE[0], MODULE[2] = x, z; READ.update(at()); PULL.update(at(PULL["x"], PULL["y"], PULL["z"]))


def find_module(t):
    """Turn the head to the place where the module really stands, read on its sign. The same pull does not always slide it as far: with a busy
    Mac, by several centimetres. The poses of the film are counted from there."""
    for _ in range(4):
        t.cam.cut(**READ); time.sleep(1.2); sign = t.where("cable gap 19.5 mm · needs 30"); right = 0.00056 * (sign[0] - SIGN[0])
        if abs(right) < 0.008: break
        stand(MODULE[0] + right, MODULE[2] + right * SLIDE[1] / SLIDE[0])
    WHERE.write_text(json.dumps([MODULE[0], MODULE[2]]))
    t.mark("workbench", sign=list(sign), module=[round(v, 3) for v in MODULE])
    if math.dist(sign, SIGN) > 40: say("!! the sign is at", sign, "instead of", SIGN, ": the views of the edit must be read again")


def go(t, seconds, x, y, z, curve="soft", look=MODULE, off=KEPT):
    """One slow head move, the module kept in its place in the picture."""
    way = math.dist((x, y, z), [t.cam.now[k] for k in "xyz"])
    if way > 0.145: raise ValueError(f"a move of {100 * way:.0f} cm makes the panels glide")
    t.cam.move(seconds, curve, look=look, off=off, x=x, y=y, z=z)


# --- the app, off camera ----------------------------------------------------------------------------------------------

def allow(t, timeout=25):
    """Press `Allow` in the PICO permission window. « Don't allow » also contains the word: take the exact label."""
    end = time.time() + timeout
    while time.time() < end:
        for n in t.ui(package=SYSTEM_UI):
            if (n.get("name") or "").strip() == "Allow" and any(a.get("key") == "click" for a in n.get("actions") or []):
                ok = t.press_node(n["node"], SYSTEM_UI); t.mark("allow", ok=ok)
                if ok: return True
        time.sleep(0.2)
    raise TimeoutError("the permission window did not show")


def forget():
    """App as on its first day (Gemini off, nothing accepted), but already allowed to read the room."""
    adb("shell", "pm", "clear", PKG); adb("shell", "pm", "grant", PKG, "com.picovr.permission.SPATIAL_DATA"); say("app data cleared, room permission kept:", granted())


def granted(wait=0.0):
    """Has the app the room permission? After a press on `Allow`, the answer comes within a second: `wait` for it."""
    end = time.time() + wait
    while True:
        if "SPATIAL_DATA: granted=true" in adb("shell", "dumpsys", "package", PKG): return True
        if time.time() >= end: return False
        time.sleep(0.15)


def seat(t, scene="livingroom_day"):
    """Fresh launch, model seated on the real table, camera back at the start."""
    t.cam.cut(yaw=0, pitch=0, x=0, y=0, z=0); t.scene(scene)
    if granted(): t.launch()
    else:
        t.launch(seated=False); here = t.log.here(); t.click("Place it on my table"); allow(t)
        t.log.wait(r"SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE", 60, here); time.sleep(1.5)


def slide_clear(t, grab=(1110, 1434), mark="slide", steps=55, step=0.002, pause=0.03):
    """The hand pulls the bare table in front of the module, which slides with it to the side without the bowl. Head at LOW, panels away.
    PICO OS makes the ray go about 2.4 times as far as the hand, after its first four millimetres: 11 cm of hand make the way SLIDE. The hand
    goes down to bring the module closer (before 26 December the app wanted it raised)."""
    here = t.log.here(); ux, uz = -0.967, 0.335; lost = 0.004 / step          # the direction of the hand, measured on 26 December
    x0, z0 = on_level(grab, TABLE, **LOW, app_frame=True); way = []
    hand = Hand(t, gaze=(grab[0] / SIDE[0], grab[1] / SIDE[1])); hand.grab(mark)
    for i in range(1, steps + 1):
        hand.x += ux * step; hand.y += uz * step; u = max(0.0, (i - lost) / (steps - lost))
        way.append((time.time(), *project((x0 + SLIDE[0] * u, TABLE, z0 + SLIDE[1] * u), **LOW, app_frame=True)[:2])); time.sleep(pause)
    time.sleep(0.3); hand.gesture = "open"; t.trace(mark, way); time.sleep(0.5); hand.leave(wait=False); time.sleep(0.4)
    if not t.log.find(r"action=SLIDE_SURFACE", here): raise RuntimeError(f"the hand did not take the table ({hand.error})")


def workbench(t, shown=True, fresh=True, steps=55):
    """The plan as first drawn, module on the free side of the table, head at READ. `fresh`: Gemini off, as on the first day. `steps`: how far
    the hand slides the module, four millimetres and a half each."""
    if fresh: forget()
    seat(t); t.cam.cut(**LOW); time.sleep(1.0); panels(t, False); slide_clear(t, steps=steps); find_module(t); panels(t, shown)


def drawer(t, open_):
    """Advanced drawer of the right panel."""
    names = [n.get("name") for n in t.ui() if n["role"] == "Button"]
    is_open = "Hide Advanced" in names
    if is_open != open_: t.click("Hide Advanced" if is_open else "Advanced"); time.sleep(0.6)


def panels(t, shown):
    """Banner and side panels put away, or brought back, with the chip of the command bar."""
    names = [n.get("name") for n in t.ui() if n["role"] == "Button"]; want = "Show panels" if shown else "Hide panels"
    if want in names: t.click(want); time.sleep(0.6)


# --- Gemini -----------------------------------------------------------------------------------------------------------

def gemini(t, on):
    """Turn Gemini on or off, off camera. Never opens the field for the judge code while recording."""
    names = [n.get("name") for n in t.ui() if n["role"] == "Button"]
    is_on = "Turn on Gemini" not in names
    if on and not is_on:
        t.click("Turn on Gemini"); t.wait_ui(r"^Turn on$"); t.click("Turn on"); t.wait_ui(r"^Ask Gemini|^Allow redesign")
    if not on and is_on: t.click("Turn off Gemini"); t.wait_ui(r"^Turn on Gemini$")


def sure(t, sentence, level=2):
    """Before a real call: read, in the app's own box « What will be sent », that the request is the one of the film."""
    for text in t.texts(r'"design_level"'):
        if f'"design_level":{level}' in text and sentence in text: return
    raise RuntimeError(f"the app would not send this sentence at level {level}: no call made")


def bring(t, text):
    """Where a button of the right panel is, after a scroll when it is below the edge."""
    seen = t.where(text, timeout=0.0, must=False)
    if not seen: t.scroll(); time.sleep(0.9)
    return seen or t.where(text)


def recorded_button(t, recorded):
    """Open the recorded proposals, under « More » when Gemini is on, and give the whole label of the one that starts so."""
    if "Replay a recorded proposal" not in t.names(): t.click("More"); time.sleep(0.5)
    t.click("Replay a recorded proposal"); t.wait_ui("^" + recorded); return next(n for n in t.names() if n and n.startswith(recorded))


def approved(t):
    """Off camera: the plan that the film has just approved, from the recorded answer to the same request (cable gap 45.0 mm, LiDAR gap 30.0 mm).
    No call to Gemini. The card is closed and « More » folded again: the panel is ready for the next request."""
    here = t.log.here(); t.click(recorded_button(t, "REC-1")); t.log.wait(r"PROPOSE_DIAGNOSIS\(AI-REC", 10, here); time.sleep(0.6)
    t.click("Apply"); t.log.wait(r"decision=APPLIED", 10, here); time.sleep(1.0); dismiss(t)
    if {"More", "Replay a recorded proposal"} <= set(t.names()): t.click("More"); time.sleep(0.5)


def dismiss(t):
    """Close the card of an approved proposal, and bring the request field back in view. The newest of the buttons with this name."""
    t.click("Dismiss", node=[n["node"] for n in t.ui() if n.get("name") == "Dismiss"][-1]); time.sleep(0.5); t.scroll(False); time.sleep(0.6)


def ask(t, nth, live, recorded, verdict, button):
    """Ask on camera and note the real wait. Live: `Ask Gemini`, at the place `button`, pressed by hand, then the relay's answer in the app
    log. Not live: the recorded proposal, chosen under « More »; the card says that it is not a live answer, and no call leaves the device."""
    here = t.log.here()
    if live:
        asked = lambda: bool(t.where("Cancel", timeout=2.0, must=False) or t.log.find(r"AI_RELAY", here) or "Cancel" in t.names())          # never a second press on a request that has left
        t.press("Ask Gemini", button, mark=f"asked_{nth}", seen=asked); hit = t.log.wait(r"AI_RELAY .*outcome=", 75, here); t.mark_log(f"answer_{nth}", hit, line=hit[1][-160:])
        if f"verdict={verdict}" not in hit[1]: raise RuntimeError(f"not the answer of the film: {hit[1][-160:]}")
    else:
        label = recorded_button(t, recorded); t.mark(f"asked_{nth}"); t.click(label, mark="recorded"); t.mark_log(f"answer_{nth}", t.log.wait(r"PROPOSE_DIAGNOSIS\(AI-REC", 10, here))
    host = {m["name"]: m["host"] for m in t.marks}; wait = host[f"answer_{nth}"] - host[f"asked_{nth}"]; t.fact(**{f"wait_{nth}": round(wait), "answers": "live" if live else "recorded"})


def wake_relay():
    """The relay sleeps after a quiet time and then needs twelve seconds. One health check from the Mac wakes it up: it is not a call to Gemini."""
    url = os.environ.get("FILM_RELAY")
    if not url: return
    for _ in range(4):
        try:
            with urllib.request.urlopen(url + "/v1/health", timeout=20) as r: say("relay awake:", r.status); return
        except OSError as e: say("relay:", e)


def network(t, on):
    if on: adb("shell", "cmd", "connectivity", "airplane-mode", "disable"); adb("shell", "svc", "wifi", "enable")
    else: adb("shell", "cmd", "connectivity", "airplane-mode", "enable"); adb("shell", "svc", "wifi", "disable")
    t.mark("network " + ("on" if on else "off"))


def verdict(t):
    """What the sign says right now."""
    got = t.texts(r"^(FITS|TOO SMALL|VERIFIED|REJECTED|cable gap|LiDAR gap|exploded view|\d\.\d\d× |LIVE|RECORDED)")
    say("  sign:", " | ".join(got)); return got
