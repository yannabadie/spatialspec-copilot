#!/usr/bin/env python3
"""Shared driver of the v4 film takes: adb, PICO CLI, head pose stream, screen recorder, app log, markers.

One take = one folder with the MP4 files, `log.txt` (app log, device clock), `camera.csv` (every head pose sent)
and `marks.json` (what was done, and when). The edit reads the marks, so a new take needs no new time codes.
"""
import atexit, collections, csv, difflib, json, math, os, re, shlex, struct, subprocess, sys, threading, time
from pathlib import Path

from viewfinder import aim

HOME = Path.home()
HERE = Path(__file__).resolve().parent
ADB = os.environ.get("ADB", str(HOME / "Library/Android/sdk/platform-tools/adb"))
CLI = os.environ.get("PICO_CLI", "pico-cli")
SERIAL = os.environ.get("FILM_SERIAL", "emulator-5554")
APK = os.environ.get("FILM_APK", "")
TAKES = Path(os.environ.get("FILM_TAKES", HERE / "takes")).resolve()
PKG = "com.yannabadie.spatialspeccopilot"
SYSTEM_UI = "com.picoxr.systemui"
FF = os.environ.get("FF", str(HOME / ".local/bin/ffmpeg"))
SDK_CLIENT = HOME / "Library/PICO/sdk/6.3/emulator/skills/emulator-test-server-client"
INJECT = "/system_ext/bin/pvrtracking_inject"
KEEP = re.compile(r"SpatialSpec|AI_RELAY|SPR-BaseSelectInteractor|ORBITAL-DOCK|AndroidRuntime|ANR in")
REC1 = ("Give the avionics bay at least 45 mm of lateral clearance from the core and at least 30 mm of vertical "
        "clearance below the LiDAR dome.")
REC3 = "Our wide-angle LiDAR needs at least 110 mm of vertical clearance above the avionics bay."
LOW_POSE = dict(yaw=-12.0, pitch=-50.0)   # « 12 degrees right, 50 degrees down »
READER = Path(os.environ.get("FILM_READER", HOME / "Library/Caches/spatialspec-film/read_text"))
SIDE = (2160, 2158)                      # the recorder's picture: every place on it is given in these pixels
BY_HAND = os.environ.get("FILM_HAND", "1") != "0"      # 0: every button is pressed by its label


def say(*words):
    print(time.strftime("%H:%M:%S"), *words, flush=True)


def adb(*args, check=True, timeout=40):
    r = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, text=True, timeout=timeout)
    if check and r.returncode:
        raise RuntimeError(f"adb {' '.join(args)}: {r.stderr.strip() or r.stdout.strip()}")
    return r.stdout.replace("\r", "")


# --- quaternions (w, x, y, z), right-handed, -Z forward -------------------------------------------------------------

def q_mul(a, b):
    aw, ax, ay, az = a; bw, bx, by, bz = b
    return (aw*bw - ax*bx - ay*by - az*bz, aw*bx + ax*bw + ay*bz - az*by,
            aw*by - ax*bz + ay*bw + az*bx, aw*bz + ax*by - ay*bx + az*bw)


def q_axis(axis, degrees):
    h = math.radians(degrees) / 2; s = math.sin(h)
    return (math.cos(h), axis[0]*s, axis[1]*s, axis[2]*s)


def ease(u):
    """Smooth start and stop (smootherstep)."""
    u = min(1.0, max(0.0, u))
    return u*u*u*(u*(u*6 - 15) + 10)


def soft(u, ramp=0.18):
    """Constant speed with short eased ends: reads as one steady camera move."""
    u = min(1.0, max(0.0, u)); v = 1 / (1 - ramp)
    if u < ramp: return v*u*u/(2*ramp)
    if u > 1 - ramp: return 1 - v*(1 - u)**2/(2*ramp)
    return v*(u - ramp/2)


CURVES = {"ease": ease, "soft": soft, "linear": lambda u: min(1.0, max(0.0, u))}


class Camera:
    """Head pose of the emulator, sent 60 times a second through the injector that PICO CLI itself uses.

    `yaw` > 0 turns left, `pitch` < 0 looks down (degrees); x, y, z are metres from the start pose, x to the right,
    y up, z towards the viewer. The room frame does not turn with the head.
    """
    KEYS = ("yaw", "pitch", "x", "y", "z")

    def __init__(self, folder):
        self.now = dict.fromkeys(self.KEYS, 0.0)
        self.busy = threading.Lock()
        left_on = adb("shell", "getprop", "persist.pxr.tracking_inject.enable").strip() == "1"     # a run that was killed leaves its last pose
        adb("shell", "setprop", "persist.pxr.tracking_inject.enable", "1")
        adb("shell", INJECT, "enable")
        self.origin = dict(x=0.0, y=0.0, z=0.0, rw=1.0, rx=0.0, ry=0.0, rz=0.0) if left_on else self.read()
        self.child = subprocess.Popen([ADB, "-s", SERIAL, "shell", INJECT, "inject-hmd-stream"], text=True, bufsize=1,
                                      stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        if self.child.stdout.readline().strip() != "injectHMDStream ready":
            raise RuntimeError("the pose stream did not open")
        self.file = open(Path(folder) / "camera.csv", "a", newline="")
        self.csv = csv.writer(self.file)
        self.csv.writerow(["host_epoch", *self.KEYS])

    @staticmethod
    def read():
        out = adb("shell", INJECT, "get-hmd")
        got = {k: float(re.search(rf"(?:^|[\s,]){k}\s*=?\s*([-+0-9.eE]+)", out).group(1)) for k in ("x", "y", "z", "rw", "rx", "ry", "rz")}
        return got

    def numbers(self):
        """The pose of now as the injector takes it: the turn (w, x, y, z), then the place."""
        p = self.now; o = self.origin; q = q_mul(q_axis((0, 1, 0), p["yaw"]), q_mul(q_axis((1, 0, 0), p["pitch"]), (o["rw"], o["rx"], o["ry"], o["rz"])))
        return [f"{v:.9f}" for v in (*q, o["x"] + p["x"], o["y"] + p["y"], o["z"] + p["z"])]

    def send(self, moving=True, **pose):
        self.now.update(pose); p = self.now
        self.child.stdin.write("pose " + " ".join(self.numbers()) + f" {2 if moving else 1} 1000\n")
        answer = self.child.stdout.readline().strip()
        if not answer.startswith("injectHMDStream ret=0"):
            raise RuntimeError(f"pose refused: {answer!r}")
        self.csv.writerow([f"{time.time():.4f}", *(f"{p[k]:.5f}" for k in self.KEYS)])

    def cut(self, **pose):
        """Jump to a pose (off camera)."""
        with self.busy: self.send(moving=False, **pose)

    def move(self, seconds, curve="ease", look=None, off=(0.0, 0.0), **target):
        """Go to a pose in `seconds`; every key given is reached at the same time.

        With `look` (a point of the app frame), only the position is given: the head keeps this point in the same place
        of the picture, `off` degrees away from the middle at the end of the move.
        """
        with self.busy:
            start = {k: self.now[k] for k in target}; f = CURVES[curve]; n = 0
            at = lambda: aim(look, self.now["x"], self.now["y"], self.now["z"], app_frame=True)
            if look: ay, ap = at(); gap = (self.now["yaw"] - ay, self.now["pitch"] - ap)
            t0 = time.perf_counter()
            while True:
                u = (time.perf_counter() - t0) / seconds; g = f(u); pose = {k: start[k] + (target[k] - start[k]) * g for k in target}
                if look:
                    self.now.update(pose); ay, ap = at()
                    pose.update(yaw=ay + gap[0] + (off[0] - gap[0]) * g, pitch=ap + gap[1] + (off[1] - gap[1]) * g)
                self.send(**pose); n += 1
                if u >= 1: break
                time.sleep(max(0.0, t0 + n/60 - time.perf_counter()))
        return n / seconds

    def go(self, seconds, curve="ease", **target):
        """Same move in the background, so that buttons can be pressed meanwhile. Call .join() to wait."""
        th = threading.Thread(target=self.move, args=(seconds, curve), kwargs=target, daemon=True); th.start(); return th

    def leave(self):
        """Send no pose any more and leave the head where it is. PICO CLI reads that pose first, then moves from there."""
        self.child.stdin.close(); self.child.wait(5); adb("shell", INJECT, "inject-hmd", *self.numbers()); self.file.close()

    @classmethod
    def again(cls, folder):
        """Take the head back after PICO CLI, at the start pose."""
        adb("shell", "setprop", "persist.pxr.tracking_inject.enable", "1"); adb("shell", INJECT, "enable"); adb("shell", INJECT, "inject-hmd", "1", "0", "0", "0", "0", "0", "0"); return cls(folder)

    def close(self):
        """Give the head back exactly as it was found."""
        try:
            self.send(moving=False, **dict.fromkeys(self.KEYS, 0.0)); self.child.stdin.close(); self.child.wait(5)
        except Exception as e:
            say("pose stream closed badly:", e); self.child.kill()
        o = self.origin
        adb("shell", INJECT, "inject-hmd", *(str(o[k]) for k in ("rw", "rx", "ry", "rz", "x", "y", "z")), check=False)
        adb("shell", "setprop", "persist.pxr.tracking_inject.enable", "0", check=False)
        self.file.close()


class Log:
    """App log, kept line by line with the device clock (`-v epoch`)."""

    def __init__(self, folder):
        self.lines = []; self.cond = threading.Condition(); self.file = open(Path(folder) / "log.txt", "a")
        adb("logcat", "-G", "16M", check=False)
        start = adb("shell", "date", "+%s.000").strip()
        self.child = subprocess.Popen([ADB, "-s", SERIAL, "logcat", "-v", "epoch", "-T", start], text=True, errors="replace",
                                      stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        for line in self.child.stdout:
            if not KEEP.search(line): continue
            m = re.match(r"\s*(\d+\.\d+)", line); t = float(m.group(1)) if m else 0.0
            with self.cond:
                self.lines.append((t, line.rstrip())); self.file.write(line.rstrip() + "\n"); self.file.flush(); self.cond.notify_all()

    def here(self):
        with self.cond: return len(self.lines)

    def find(self, pattern, since=0):
        rx = re.compile(pattern)
        with self.cond: return [(t, l) for t, l in self.lines[since:] if rx.search(l)]

    def wait(self, pattern, timeout=30, since=0, quiet=False):
        rx = re.compile(pattern); end = time.time() + timeout; i = since
        with self.cond:
            while True:
                while i < len(self.lines):
                    if rx.search(self.lines[i][1]): return self.lines[i]
                    i += 1
                left = end - time.time()
                if left <= 0: break
                self.cond.wait(left)
        if quiet: return None
        raise TimeoutError(f"not in the app log after {timeout} s: {pattern}")

    def close(self):
        self.child.terminate(); self.file.close()


class Quiet:
    """Asks the other jobs of this Mac to hold their long test runs during a take: a folder they look at, twelve minutes at most."""
    FOLDER = Path(os.environ.get("FILM_QUIET", HOME / ".local/share/hackathons/pico-godot/silence"))

    def __init__(self, limit=float(os.environ.get("FILM_LOAD", "12")), patience=float(os.environ.get("FILM_PATIENCE", "240"))):
        self.mine = False; self.limit, self.patience = limit, patience

    def ask(self):
        try: self.FOLDER.mkdir(); self.mine = True
        except (FileExistsError, FileNotFoundError): pass                  # somebody already asked, or this Mac has no such folder
        end = time.time() + self.patience
        while os.getloadavg()[0] > self.limit and time.time() < end: time.sleep(3)
        say("load", round(os.getloadavg()[0], 1), "" if os.getloadavg()[0] <= self.limit else "!! still busy: expect fewer pictures per second")

    def end(self):
        if self.mine: self.FOLDER.rmdir(); self.mine = False


Word = collections.namedtuple("Word", "text x y w h")          # a text of the picture; x, y: its middle


def read_text(picture, box=None):
    """Every text of a picture of the headset with its place, read on this Mac in a quarter of a second (read_text.swift; no network).
    `box`: only this part of the picture (x, y, width, height)."""
    source = HERE / "read_text.swift"
    if not READER.exists() or READER.stat().st_mtime < source.stat().st_mtime:
        READER.parent.mkdir(parents=True, exist_ok=True); subprocess.run(["swiftc", "-O", str(source), "-o", str(READER)], check=True)
    out = subprocess.run([str(READER), str(picture), *(str(round(v)) for v in box or ())], capture_output=True, text=True, timeout=90).stdout
    rows = [line.split("\t", 4) for line in out.splitlines()]; return [Word(r[4], int(r[0]) + int(r[2]) // 2, int(r[1]) + int(r[3]) // 2, int(r[2]), int(r[3])) for r in rows if len(r) == 5]


def plain(text):
    """A text without what a reader of pictures confuses: capitals, signs, l for I."""
    return re.sub(r"[^a-z0-9]", "", text.lower().translate(str.maketrans("l1|", "iii")))


def same_text(a, b, least=0.84):
    a, b = plain(a), plain(b); return a == b or min(len(a), len(b)) > 6 and difflib.SequenceMatcher(None, a, b).ratio() >= least


class Take:
    def __init__(self, name):
        self.quiet = Quiet(); atexit.register(self.quiet.end)
        self.name = name; self.dir = TAKES / name; self.dir.mkdir(parents=True, exist_ok=True)
        for old in (*self.dir.glob("*.mp4"), *self.dir.glob("log.txt"), *self.dir.glob("camera.csv"), *self.dir.glob("ui-*.json")): old.unlink()
        self.marks = []; self.files = []; self.recorder = None; self.recording = None; self.known = {}
        self.mute(); self.offset = self.clock_offset()
        self.log = Log(self.dir); self.cam = Camera(self.dir); self._client = None
        self.info = dict(take=name, started=time.strftime("%Y-%m-%d %H:%M:%S %Z"), load=os.getloadavg()[0], device_minus_host=self.offset, **installed())
        say("take", name, "·", self.info)

    @staticmethod
    def mute():
        """No sound from the emulator, checked at the start of every take. The sounds of the film are placed from the app log."""
        adb("shell", "cmd", "audio", "adj-mute", "3", check=False); state = adb("shell", "cmd", "audio", "get-stream-volume", "3").strip()
        if not state.endswith("-> 0"): raise RuntimeError(f"the emulator is not silent: {state}")

    # -- clocks and marks ----------------------------------------------------------------------------------------------
    @staticmethod
    def clock_offset(samples=8):
        """Device clock minus Mac clock, from the fastest round trip."""
        best = None
        for _ in range(samples):
            a = time.time(); d = float(adb("shell", "date +%s.%N").strip()); b = time.time()
            if best is None or b - a < best[0]: best = (b - a, d - (a + b) / 2)
        return round(best[1], 4)

    def mark(self, name, **data):
        self.marks.append(dict(name=name, host=round(time.time(), 4), file=self.recording, **data)); self.save(); say("  ·", name, data or "")

    def mark_log(self, name, hit, **data):
        """Mark placed at the time of a log line (device clock), not at the time it was read."""
        self.marks.append(dict(name=name, host=round(hit[0] - self.offset, 4), file=self.recording, **data)); self.save(); say("  ·", name, data or "")

    def trace(self, name, path):
        """The way of a hand that holds something, for the ring of the edit: [(Mac time, x, y)] in the picture, added to the last mark of this name."""
        m = next(m for m in reversed(self.marks) if m["name"] == name); m["path"] = [[round(t, 4), round(x), round(y)] for t, x, y in path]; self.save()

    def fact(self, **values):
        """A value read on the device that the edit writes on the picture."""
        self.info.setdefault("facts", {}).update(values); self.save(); say("  =", values)

    def until(self, mark, seconds):
        """Wait until so many seconds after a mark: keeps a shot as long as its sentence, whatever the speed of the emulator."""
        at = next(m["host"] for m in reversed(self.marks) if m["name"] == mark); left = at + seconds - time.time()
        if left > 0: time.sleep(left)
        elif left < -0.5: self.mark(f"late after {mark}", seconds=round(-left, 1))

    def save(self):
        (self.dir / "marks.json").write_text(json.dumps(dict(self.info, files=self.files, marks=self.marks), indent=1, ensure_ascii=False) + "\n")

    # -- screen recorder -----------------------------------------------------------------------------------------------
    def rec(self, name, bit_rate=40_000_000):
        """Android screenrecord, 2160 x 2158, no sound, 180 s at most: the same recorder as `pico-cli capture record`."""
        assert not self.recorder, "already recording"
        self.learn()
        if os.environ.get("FILM_CALM", "1") != "0" and len(self.files) == 0: self.quiet.ask()
        self.remote = f"/sdcard/film-v4-{self.name}-{name}.mp4"
        adb("shell", "rm", "-f", self.remote)
        asked = time.time()
        self.recorder = subprocess.Popen([ADB, "-s", SERIAL, "shell", f"exec screenrecord --bit-rate {bit_rate} --time-limit 178 {self.remote}"],
                                         stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
        for _ in range(100):
            if adb("shell", f"stat -c %s {self.remote} 2>/dev/null || true", check=False).strip(): break
            time.sleep(0.05)
        self.recording = name; self.files.append(dict(name=name, asked=round(asked, 4))); time.sleep(0.6)
        self.clap()

    def clap(self):
        """A 1.2 degree nod before the action. The edit finds it in the picture and knows the exact time of frame 0."""
        base = self.cam.now["pitch"]
        time.sleep(0.5); self.cam.cut(pitch=base + 1.2); self.files[-1]["clap"] = round(time.time(), 4)
        time.sleep(0.25); self.cam.cut(pitch=base); time.sleep(0.5); self.save()

    def stop(self):
        self.mark("rec_stop")
        adb("shell", "pkill -INT screenrecord", check=False)
        try: self.recorder.wait(20)
        except subprocess.TimeoutExpired: self.recorder.kill()
        name, self.recording, self.recorder = self.recording, None, None
        out = self.dir / f"{name}.mp4"; time.sleep(0.5)
        adb("pull", self.remote, str(out), timeout=180); adb("shell", "rm", "-f", self.remote, check=False)
        self.files[-1].update(frame_rate(out), file=out.name); self.save()
        say("  recorded", out.name, self.files[-1])

    def drop(self):
        """Give up the recording in progress: no file, no marks of it. The shot starts again from its beginning."""
        name, self.recording = self.recording, None
        adb("shell", "pkill -INT screenrecord", check=False)
        try: self.recorder.wait(20)
        except subprocess.TimeoutExpired: self.recorder.kill()
        self.recorder = None; time.sleep(0.5); adb("shell", "rm", "-f", self.remote, check=False)
        self.marks = [m for m in self.marks if m["file"] != name]; self.files = [f for f in self.files if f["name"] != name]; self.save(); say("  given up:", name)

    # -- app interface, through the public accessibility actions of PICO CLI -------------------------------------------
    @staticmethod
    def cli(*args, timeout=60):
        Take.last_command = shlex.join(["pico-cli", *args])                             # as typed, for the shot that shows it
        r = subprocess.run([CLI, *args], capture_output=True, text=True, timeout=timeout)
        try: return json.loads(r.stdout)
        except ValueError: return dict(tool_status="ERROR", raw=(r.stdout + r.stderr)[-1500:])

    def ui(self, save=None, package=PKG):
        """Every node with a name, value, role or action, as a flat list."""
        d = self.cli("interact", "query", "--package", package, "-d", SERIAL, "--format", "json", "--compact")
        if save: (self.dir / f"ui-{save}.json").write_text(json.dumps(d, indent=1, ensure_ascii=False) + "\n")
        out = []
        def walk(n):
            if isinstance(n, dict):
                if "node" in n and "role" in n: out.append(n)
                for x in n.values(): walk(x)
            elif isinstance(n, list):
                for x in n: walk(x)
        walk(d.get("data", d)); return out

    def texts(self, pattern, save=None):
        rx = re.compile(pattern); seen = []
        for n in self.ui(save):
            v = n.get("name") or ""
            if rx.search(v) and v not in seen: seen.append(v)
        return seen

    def wait_ui(self, pattern, timeout=20, save=None):
        end = time.time() + timeout
        while time.time() < end:
            got = self.texts(pattern, save)
            if got: return got
            time.sleep(0.3)
        raise TimeoutError(f"not on screen after {timeout} s: {pattern}")

    def learn(self):
        """Remember the buttons now on screen: a known button is pressed in half a second instead of three. Buttons seen earlier
        stay known (their node does not change while a panel is put away). Of two buttons with one label, the newer one counts.
        This call slows the picture down for a second: off camera only."""
        seen = set(self.known.values()); fresh = {}
        for n in self.ui():
            if n["role"] == "EditText": self.field = n["node"]
            if n["role"] == "ScrollView": self.scroller = n["node"]
            if n["role"] != "Button" or not n.get("name"): continue
            if n["name"] not in fresh or fresh[n["name"]] in seen: fresh[n["name"]] = n["node"]
        self.known.update(fresh); return fresh

    def press_node(self, node, package=PKG):
        d = self.cli("interact", "act", "--package", package, "-d", SERIAL, "--node", node, "--action-id", "16", "--refresh", "never", "--timeout-ms", "0", "--format", "json")
        return d.get("tool_status") == "SUCCESS"

    def click(self, text, package=PKG, mark=None, must=True, node=None, at=None):
        """Press a button by its label. The label is the one on screen: no coordinates, no head pose involved.
        `at`: its place in the picture, only written in the marks, for the ring of the edit."""
        where = dict(at=list(at), how="label") if at else {}
        if not node and package == PKG and text in self.known:
            if self.press_node(self.known[text], package): self.mark(mark or f"click {text}", ok=True, **where); return True
            self.known.pop(text)
        target = ["--node", node, "--action-id", "16"] if node else ["--role", "Button"]
        d = self.cli("interact", "act", "--package", package, "-d", SERIAL, *target, "--text", text, "--action", "click", "--refresh", "never", "--format", "json")
        ok = d.get("tool_status") == "SUCCESS"
        self.mark(mark or f"click {text}", ok=ok, **where)
        if must and not ok: raise RuntimeError(f"button {text!r}: {json.dumps(d)[:600]}")
        return ok

    def press(self, text, at=None, mark=None, log=None, shows=None, seen=None, otherwise=None):
        """Press a button on camera as a person does: the eyes go to it, the fingers close, then open. `at` is its place in the
        picture (`where` looks for it when it is not given); it goes into the marks, and the edit draws its ring there.

        The press must show: `log` is a line the app then writes, `shows` a text that is then in the picture, `seen` any other test.
        If nothing comes, the button is pressed by its label (or by `otherwise`), and the mark says so. Returns the place of `shows`: often
        the next button."""
        name = mark or f"click {text}"; at = at or self.where(text)
        if BY_HAND:
            here = self.log.here(); hand = Hand(self, gaze=(at[0] / SIDE[0], at[1] / SIDE[1]), lease=700)
            time.sleep(0.45); hand.gesture = "pinch"; self.mark(name, at=list(at), how="hand"); time.sleep(0.16); hand.gesture = "open"; time.sleep(0.2); hand.leave(wait=False)
            good = self.log.wait(log, 1.2, here, quiet=True) if log else self.where(shows, timeout=1.5, must=False) if shows else seen() if seen else True
            if good: return good
            self.marks = [m for m in self.marks if m["name"] != name]; self.mark("pinch without effect", text=text, error=hand.error)
        done = otherwise() if otherwise else self.click(text, mark=name, at=at)
        return self.where(shows) if shows else done

    # -- what the picture shows ----------------------------------------------------------------------------------------
    def still(self, path):
        """One picture of the headset, in the size of the recorder."""
        r = subprocess.run([ADB, "-s", SERIAL, "exec-out", "screencap", "-p"], capture_output=True, timeout=40); Path(path).write_bytes(r.stdout); return path

    def look(self, name="look", box=None):
        """Every text now in the picture, with its place. No accessibility call: a recording in progress keeps its speed."""
        picture = self.still(self.dir / f"{name}.png"); size = struct.unpack(">II", picture.read_bytes()[16:24])
        if size != SIDE: raise RuntimeError(f"the still picture is {size}, not {SIDE}")
        return read_text(picture, box)

    def where(self, text, box=None, timeout=6.0, must=True):
        """The middle of a button or of a text in the picture, wherever the panel is now and whatever stands above it."""
        end = time.time() + timeout
        while True:
            hits = [w for w in self.look(box=box) if same_text(w.text, text)]
            if hits: best = max(hits, key=lambda w: (plain(w.text) == plain(text), w.h)); return best.x, best.y
            if time.time() >= end: break
            time.sleep(0.1)
        if must: raise TimeoutError(f"not in the picture after {timeout:.0f} s: {text!r}")
        return None

    def small(self, text, guess):
        """The place of a label too small to be read letter by letter, near `guess`: what looks most like it there, else `guess` itself."""
        picture = self.dir / "look.png"; best = (0.0, None)
        for w, h, down in ((230, 50, 0), (190, 40, 0), (230, 90, 0), (270, 160, 20)):
            for word in read_text(picture, (guess[0] - w // 2, guess[1] - h // 2 + down, w, h)):
                best = max(best, (difflib.SequenceMatcher(None, plain(word.text), plain(text)).ratio(), (word.x, word.y)))
        self.mark("small", text=text, likeness=round(best[0], 2), at=list(best[1] or guess), guess=list(guess)); return best[1] if best[0] >= 0.5 else tuple(guess)

    def scroll(self, forward=True):
        """Scroll the right panel by one page: at reading size, what follows the request card is below the edge of the panel."""
        node = getattr(self, "scroller", None) or next((n["node"] for n in self.ui() if n["role"] == "ScrollView"), None)
        if not node: return say("nothing to scroll: the whole panel is in view")          # Gemini off: the panel is small, everything fits
        d = self.cli("interact", "act", "--package", PKG, "-d", SERIAL, "--node", node, "--action-id", "4096" if forward else "8192", "--refresh", "never", "--timeout-ms", "0", "--format", "json")
        self.mark("scroll " + ("down" if forward else "up"), ok=d.get("tool_status") == "SUCCESS")

    def names(self):
        return [n.get("name") for n in self.ui() if n["role"] == "Button"]

    def sentence(self, text, check=True):
        """Put the sentence in the request field. On camera: `check=False`, half a second, and the field is read back later."""
        if not check and getattr(self, "field", None):
            d = self.cli("interact", "act", "--package", PKG, "-d", SERIAL, "--node", self.field, "--action-id", "2097152", "--refresh", "never", "--timeout-ms", "0",
                         "--arguments", json.dumps({"ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE": text}), "--format", "json")
            if d.get("tool_status") == "SUCCESS": self.mark("sentence", text=text[:40]); return
        field = next((n for n in self.ui() if n["role"] == "EditText"), None)
        if not field: self.scroll(False); time.sleep(0.9); field = next(n for n in self.ui() if n["role"] == "EditText")          # the panel was scrolled down
        d = self.cli("interact", "act", "--package", PKG, "-d", SERIAL, "--node", field["node"], "--action-id", "2097152", "--refresh", "never",
                     "--arguments", json.dumps({"ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE": text}), "--format", "json")
        got = [n.get("value") or "" for n in self.ui() if n["role"] == "EditText"]          # an empty field has no value
        if text not in got:
            if check: raise RuntimeError(f"sentence not in the field: {got} · {json.dumps(d)[:400]}")
            say("!! the field still holds", got)
        self.mark("sentence", text=text[:40])

    def slider(self, value, node=None):
        """Separation slider, 0 to 1."""
        node = node or next(n["node"] for n in self.ui() if n["role"] == "SeekBar")
        self.cli("interact", "act", "--package", PKG, "-d", SERIAL, "--node", node, "--action-id", "16908349", "--refresh", "never", "--timeout-ms", "0",
                 "--arguments", json.dumps({"android.view.accessibility.action.ARGUMENT_PROGRESS_VALUE": round(value, 3)}), "--format", "json")
        return node

    # -- emulator test server: scene, gaze, hand ------------------------------------------------------------------------
    @property
    def client(self):
        """Client shipped with the PICO SDK (scene, gaze, hand)."""
        if not self._client:
            sys.path.insert(0, str(SDK_CLIENT)); import client as sdk
            self._client = sdk.Client(timeout=20.0)
        return self._client

    def scene(self, name):
        self.client.set_scene(name); time.sleep(2.0); self.mark("scene", scene=name)

    # -- app life ------------------------------------------------------------------------------------------------------
    def install(self, apk=APK, fresh=False):
        if fresh: adb("uninstall", PKG, check=False)
        adb("install", "-r", "-d", str(Path(apk).resolve()), timeout=240); self.info.update(installed()); self.save(); say("installed", self.info["apk_sha256"][:12])

    def launch(self, seated=True, timeout=60, again=True):
        """Stop, start, and wait until the model is on a real table. A change of room that ends late puts the head back at its start:
        the pose is sent again just before, and the app is started once more if it finds the table too far."""
        self.client.set_mode("eye_hand")                                              # the app reads it when it starts
        adb("shell", "am", "force-stop", PKG); time.sleep(1.0); self.cam.cut(); here = self.log.here(); self.known = {}
        self.cli("app", "launch", PKG, "-d", SERIAL, "--format", "json"); self.mark("launch")
        self.log.wait(r"mesh pipeline ready: USDZ PBR 5/5", timeout, here)
        if seated:
            hit = self.log.wait(r"SURFACE_STATE mode=DEVICE_SPATIAL_SURFACE|SURFACE_STATE .*TABLE_TOO_FAR", timeout, here)
            if "TABLE_TOO_FAR" in hit[1]:
                if not again: raise RuntimeError("the table is too far from the head, twice")
                self.mark("table too far, started again"); return self.launch(seated, timeout, False)
            time.sleep(1.5)
        return here

    def gaps(self, since=0):
        """Last reading of the two gaps, in millimetres, from the lever log line (its values are gap minus 30 and minus 25)."""
        hit = self.log.find(r"LEVER action=", since)
        if not hit: return None
        m = re.search(r"liveAvnCoreMargin=(\S+) liveOptAvnMargin=(\S+)", hit[-1][1]); return round(float(m.group(1)) + 30, 1), round(float(m.group(2)) + 25, 1)

    def cable_gaps(self, since=0):
        """Every reading of the cable gap since then: [(Mac time, millimetres)]."""
        return [(t - self.offset, float(re.search(r"liveAvnCoreMargin=(\S+)", line).group(1)) + 30) for t, line in self.log.find(r"LEVER action=", since)]

    def close(self):
        if self.recorder: self.stop()
        self.quiet.end(); self.info["ended"] = time.strftime("%Y-%m-%d %H:%M:%S %Z"); self.info["load_end"] = os.getloadavg()[0]; self.save()
        self.cam.close(); self.log.close()

    def __enter__(self): return self

    def __exit__(self, kind, error, trace):
        if error: say("TAKE FAILED:", kind.__name__, error); self.mark("failed", error=str(error)[:300])
        self.close()


class Hand(threading.Thread):
    """Right hand of the emulator, aimed by the gaze. The same pose is sent thirty times a second, so the hand never goes away:
    it opens, closes on what the gaze looks at, moves by steps and stays closed.

    At the end of a pull, the app gets one last movement with the end of the gesture, often a very large one, which it cuts to 8 cm and
    applies: the part then jumps, about one time out of two, whatever the way to end (fingers that open, scripted release, hand no longer
    sent; measured on 25 December). `let_go` opens the fingers in place and says how far the part went; the take starts again if it jumped.

    Before the app is launched, the emulator must be in `eye_hand` mode: `Take.launch` sees to it.
    """
    def __init__(self, take, gaze, x=0.42, y=0.68, depth=0.45, rate=30, lease=2000):
        super().__init__(daemon=True); take.client                                    # puts the SDK client on the path
        import client as sdk
        self.sdk = sdk.Client(timeout=20.0); self.take, self.gaze, self.x, self.y, self.depth, self.period, self.LEASE = take, gaze, x, y, depth, 1 / rate, lease
        self.gesture = "open"; self.alive = True; self.error = None; self.start()

    def run(self):
        n = 0          # the gaze stays on its place: sent again before its lease ends, not with each step, so that the hand moves twice as often
        while self.alive:
            t0 = time.perf_counter()
            try:
                if n % 12 == 0: self.sdk.set_gaze(*self.gaze, depth_meters=1.1, lease_ms=self.LEASE)
                n += 1; self.sdk.set_hand_gesture("right", self.gesture, x=self.x, y=self.y, depth_meters=self.depth, lease_ms=self.LEASE)
            except Exception as e: self.error = str(e); return
            time.sleep(max(0.0, self.period - (time.perf_counter() - t0)))

    def grab(self, mark="pinch"):
        time.sleep(0.6); self.gesture = "pinch"; self.take.mark(mark, at=[round(g * n) for g, n in zip(self.gaze, SIDE)]); time.sleep(0.35)

    def pull_bay(self, here, target=32.0, quick=0.0005, slow=0.00022, limit=10.0):
        """Pull the avionics bay to the left, slowly, until the gap written by the app in its own log reaches `target` millimetres."""
        self.grab(); end = time.time() + limit; got = None
        while time.time() < end and not self.take.log.find(r"MOVE_AVIONICS", here): self.x -= quick; time.sleep(0.05)      # about one centimetre before the gesture starts
        while time.time() < end:
            got = self.take.gaps(here)
            if got and got[0] >= target: break
            self.x -= slow; time.sleep(0.05)
        return got

    def let_go(self, wait=0.6):
        """Open the fingers where they are. Returns the largest step the app applied after that, in millimetres."""
        here = self.take.log.here(); self.gesture = "open"; time.sleep(wait); self.leave(wait=False)
        steps = [abs(float(v)) for _, line in self.take.log.find(r"action=MOVE_AVIONICS", here) for v in re.search(r"MOVE_AVIONICS\(([-+\d.]+), ([-+\d.]+)\)", line).groups()]
        return round(1000 * max(steps, default=0.0), 1)

    def leave(self, wait=True):
        self.alive = False; self.join(2)
        if wait: time.sleep(self.LEASE / 1000 + 0.4)


def installed():
    """What is on the emulator: version and SHA-256 of the installed file."""
    path = adb("shell", "pm", "path", PKG, check=False).strip().removeprefix("package:")
    if not path: return dict(apk_sha256="", version="not installed")
    sha = adb("shell", "sha256sum", path.splitlines()[0]).split()[0]
    v = re.search(r"versionName=(\S+)", adb("shell", "dumpsys", "package", PKG)); return dict(apk_sha256=sha, version=v.group(1) if v else "?")


def frame_rate(path):
    """Distinct frames per second, from the time stamps of the file itself."""
    err = subprocess.run([FF, "-hide_banner", "-i", str(path), "-map", "0:v:0", "-vf", "scale=64:-2,showinfo", "-f", "null", "-"], capture_output=True, text=True).stderr
    t = [float(x) for x in re.findall(r"pts_time:([0-9.]+)", err)]
    if len(t) < 3: return dict(frames=len(t), seconds=0, fps=0)
    gaps = sorted(b - a for a, b in zip(t, t[1:])); return dict(frames=len(t), seconds=round(t[-1] - t[0], 2), fps=round(len(gaps)/(t[-1] - t[0]), 1), worst_gap_ms=round(gaps[-1]*1000), gap_p99_ms=round(gaps[int(.99*len(gaps))]*1000))
