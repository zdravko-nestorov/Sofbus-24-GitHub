"""One emulator: adb commands, the screen and the crash log."""
import contextlib
import hashlib
import os
import re
import shutil
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET
from pathlib import Path

OURS = "bg.znestorov.sofbus24."  # how the screens of the app begin in the events of Android
SCREEN_FILE = "/data/local/tmp/sofbus24-screen.xml"
# A short message (toast) in the lines of "uiautomator events". Older Android names the class Toast$TN
TOAST = r"ClassName: android\.widget\.Toast(?:\$TN)?; Text: \[(.*?)\]; ContentDescription: "


class Fail(Exception):
    """A step of a check did not work. It has the expected and the actual result."""

    def __init__(self, expected, actual):
        super().__init__(f"{expected} | {actual}")
        self.expected = expected
        self.actual = actual


class Skip(Exception):
    """The check cannot run here. The text is the reason."""


def find_adb():
    sdks = [os.environ.get("ANDROID_HOME"), os.environ.get("ANDROID_SDK_ROOT")]
    places = [Path(sdk) / "platform-tools" / "adb" for sdk in sdks if sdk]
    if shutil.which("adb"):
        places.append(Path(shutil.which("adb")))
    places.append(Path.home() / "Library/Android/sdk/platform-tools/adb")
    for place in places:
        if place.is_file():
            return str(place)
    raise SystemExit("adb is not found. Set ANDROID_HOME to the folder of the Android SDK.")


def tap_without_screen(events, began, ended):
    """Was the screen of the app away during this tap? In the first minutes Android changes its own apps, and then it can open our screen again.

    Its reason is 80000000 then. Only this counts, from the start of it until the
    screen can take a touch again: that is later than its onResume. A tap that is lost in any other way is a fault.
    """
    away = None
    for line in events.splitlines():
        parts = re.match(r"\s*([0-9]+\.[0-9]+)\s.*?\b([aw]m_\w+|input_focus)\s*: (.*)", line)
        if not parts:
            continue
        at, name, what = float(parts[1]), parts[2], parts[3]
        if "_relaunch" in name and OURS in what and what.rstrip("]").endswith(",80000000"):
            away = at
        elif "_relaunch" in name and OURS in what:  # a turn, the theme or the language: there the app has to hold
            away = None
        elif away is not None and name == "input_focus" and what.startswith("[Focus entering") and OURS in what:
            if away <= ended and at >= began:
                return True
            away = None
    return away is not None and away <= ended


# These only read, and always say something. Now and then adb gives nothing back from Android 7, so they are asked again
PROOF = 'proof() {{ echo "$(md5sum < {0} | cut -c 1-32) $(stat -c %s {0})"; }}'
ALWAYS_ANSWERS = re.compile(r"cat /proc/uptime|wm (size|density)|echo \$EPOCHREALTIME|dumpsys \w+|cmd uimode night")


def whole_file(said):
    """The answer has the checksum and the size, the bytes of the file, and the checksum and the size again. Return the bytes, what is wrong with them, and if only adb lost something.

    Two times the same sum, but other bytes: adb lost something. Two sums: the application was just writing the file.
    """
    before, _, rest = said.partition(b"\n")
    end = re.search(rb"([0-9a-f]{32})? (\d*)\n\Z", rest)
    after, data = (end[0].strip(b"\n"), rest[:end.start()]) if end else (b"", rest)
    if before == after == b" " and not data:
        return b"", "", False  # no such file
    if before == after == f"{hashlib.md5(data).hexdigest()} {len(data)}".encode():
        return data, "", False
    show = " and ".join((one.decode("ascii", "replace")[:60].strip() or "nothing") for one in (before, after))
    return data, f"checksum and size on the phone before and after: {show}, {len(data)} bytes came", before == after and re.fullmatch(rb"[0-9a-f]{32} \d+", before) is not None


class Device:
    def __init__(self, serial, out):
        self.serial = serial
        self.out = out
        self.began = time.time()
        self.adb = find_adb()
        if not self.wait(lambda: self.shell("getprop sys.boot_completed") == "1", 30):  # adb can lose the emulator for a moment
            raise SystemExit(f"{serial} is not ready. Look at the list from: adb devices")
        # adb can give an empty answer for a moment. Only a clear "1" is an emulator, everything else is refused at the end
        if not self.wait(lambda: "1" in (self.shell("getprop ro.boot.qemu"), self.shell("getprop ro.kernel.qemu")), 30):
            raise SystemExit(f"{serial} is not an emulator. The checks delete the app data, so a real phone is refused.")
        if not self.wait(lambda: self.shell("getprop ro.build.version.sdk").isdigit(), 30):
            raise SystemExit(f"{serial} does not say which Android it has")
        self.api = int(self.shell("getprop ro.build.version.sdk"))

    def wait_started(self, limit=90):
        """Wait until Android has finished its start. After sys.boot_completed it still tells every app about it and changes its theme. Then it can
        open a screen again, and a tap in that moment is lost. An emulator that runs for a long time is not asked."""
        up = float(self.shell("cat /proc/uptime").split()[0])
        if up > 900:
            return
        began, last = time.time(), "Finished processing BOOT_COMPLETED for u0"
        if self.api >= 33:
            ended = self.wait(lambda: last in self.shell("logcat -d -b system -s ActivityManager:I UserController:I"), limit)
        elif self.api >= 29:
            try:
                ended = "idle" in self.run("shell", "am wait-for-broadcast-idle", timeout=limit).stdout.decode("utf-8", "replace").lower()
            except subprocess.TimeoutExpired:
                ended = False
        else:
            return  # Android 7 and 8 do not say it
        print(f"NOTE  Android {'has finished' if ended else 'did not say that it has finished'} its start, asked for {time.time() - began:.0f} s, "
              f"it runs for {up + time.time() - began:.0f} s", flush=True)

    def run(self, *args, data=None, timeout=60):
        return subprocess.run([self.adb, "-s", self.serial, *args], input=data or b"", capture_output=True, timeout=timeout)

    def shell(self, command, data=None):
        for _ in range(3 if ALWAYS_ANSWERS.fullmatch(command) else 1):
            done = self.run("shell", command, data=data)
            said = (done.stdout + done.stderr).decode("utf-8", "replace").strip()
            if said:
                break
        return said

    def file(self, path, owner=""):
        """The bytes of a file on the phone, with the proof that all of them came. A file that is not there is empty here.

        On Android 7 adb now and then gives nothing or only a part. So the phone says the checksum and the size before and after the bytes. When they are
        not the same as what came, the file is read again and this is named: up to 5 times when the phone says the same sum twice, because then only adb lost
        something, and else up to 3 times. "owner": the start of a command that may read the file.
        """
        for number in range(1, 6):
            data, problem, is_lost = whole_file(self.run("exec-out", f"{owner}sh -c '{PROOF.format(path)}; proof; cat {path}; proof' 2>/dev/null").stdout)
            if not problem:
                return data
            print(f"NOTE  not the whole file {path} came, try {number}: {problem}", flush=True)
            if number >= 3 and not is_lost:
                break
            time.sleep(1)
        raise Fail(f"the whole file {path} comes from the phone", problem)

    def install(self, apk, older=False):
        """older: this version may be older than the one that is on the phone, and the data stay."""
        # Without this Android 7 gets the file as the input of its command, and sometimes waits for ever for the rest of it
        how = ["install", "-r"] + ["-d"] * older + ["--no-streaming"] * (self.api < 26)
        try:
            done = self.run(*how, str(apk), timeout=90)
        except subprocess.TimeoutExpired:  # Android 7 sometimes never answers to this command
            print("NOTE  adb install gave no answer in 90 seconds, so it runs again", flush=True)
            self.run("reconnect")
            self.run("wait-for-device")
            done = self.run(*how, str(apk), timeout=180)
        text = (done.stdout + done.stderr).decode("utf-8", "replace").strip()
        if done.returncode != 0 or "Success" not in text:
            raise Fail(f"{Path(apk).name} is installed", text[-200:])

    def has_network(self):
        return re.search(r"NetworkAgentInfo.*(IS_VALIDATED|lastValidated\{true\})", self.shell("dumpsys connectivity")) is not None

    def crashes(self, package):
        """The first lines of every crash of the app since clear_crashes()."""
        log = [re.sub(r"^\S+\s*\(\s*\d+\):\s*", "", line) for line in self.shell("logcat -d -b crash -v brief").splitlines()]
        lines = [line for line in log if not line.startswith(("uid:", "tagged_addr_ctrl:", "pac_enabled_keys:", "esr:"))]
        return [" / ".join(lines[i + 1:i + 3]) for i, line in enumerate(lines)
                if f"Process: {package}," in line or f">>> {package} <<<" in line]

    def clear_crashes(self):
        self.shell("logcat -b all -c")

    def windows(self, package):
        """The number of open windows of the app. A dialog is one more window."""
        return len(re.findall(rf"Window #\d+ Window\{{\S+ u\d+ {package}/", self.shell("dumpsys window windows")))

    @contextlib.contextmanager
    def kept(self, *settings):
        """Put these settings of Android back at the end, for example "system user_rotation"."""
        before = {name: self.shell(f"settings get {name}") for name in settings}
        try:
            yield
        finally:
            for name, value in before.items():
                self.shell(f"settings delete {name}" if value == "null" else f"settings put {name} {value}")

    def night(self):
        """Is the dark theme of Android on? The answer is "yes", "no" or "auto"."""
        said = self.shell("cmd uimode night")
        if "night mode" not in said.lower():
            raise Skip(f"API {self.api} has no command for the dark theme, it says: {said[:80] or 'nothing'}")
        return said.split()[-1]

    def night_command(self, night):
        """The command for the dark theme, "yes" or "no". The shell of Android 10 may not change it ("Night mode locked" in the log), and only root may."""
        return f"{'su 0 ' if self.api == 29 else ''}cmd uimode night {night}"

    def set_night(self, night):
        """Android changes its theme, and it has really changed. Android 10 refuses it without a word, and then a check of the dark theme saw only the light one."""
        self.shell(self.night_command(night))
        if self.api >= 29 and night in ("yes", "no") and self.night() != night:
            raise Fail(f"Android changes its dark theme to {night}", f"it stays {self.night()}")

    # The screen

    def wait(self, condition, limit):
        end = time.time() + limit
        while time.time() < end:
            if condition():
                return True
            time.sleep(0.5)
        return False

    def focus(self):
        """The window on top, for example package/package.main.Sofbus24."""
        found = re.findall(r"mCurrentFocus=Window\{\S+ u\d+ ([^}]+)\}", self.shell("dumpsys window | grep mCurrentFocus"))
        return found[-1] if found else ""

    def screen(self):
        return self.focus().split(".")[-1] or "no window"

    def wait_screen(self, name, limit=40):
        if not self.wait(lambda: self.screen() == name, limit):
            raise Fail(f"the screen {name} opens", f"the screen is {self.screen()}")

    def views(self):
        """All views on the screen, from top to bottom. The list is empty when adb cannot read the screen now."""
        raw = self.shell(f"rm -f {SCREEN_FILE}; uiautomator dump {SCREEN_FILE} > /dev/null 2>&1; cat {SCREEN_FILE}")
        nodes = ET.fromstring(raw).iter("node") if raw.endswith("</hierarchy>") else []
        return [{"text": node.get("text", ""), "id": node.get("resource-id", ""), "description": node.get("content-desc", ""),
                 "box": [int(number) for number in re.findall(r"\d+", node.get("bounds"))],
                 "enabled": node.get("enabled") == "true", "clickable": node.get("clickable") == "true",
                 "checked": node.get("checked") == "true", "in use": node.get("focused") == "true"} for node in nodes]

    def find(self, text=None, id=None, description=None, limit=20):
        """Find the first view with this text, id and description (only the given ones, a | is between two descriptions). Return its box."""
        end = time.time() + limit
        while True:
            for view in self.views():
                if ((text is None or re.fullmatch(text, view["text"]))
                        and (id is None or re.search(id + "$", view["id"]))
                        and (description is None or view["description"] in description.split("|"))):
                    return view["box"]
            if time.time() > end:
                return None
            time.sleep(0.5)

    def texts(self, id, limit=20):
        """The texts of all views with this id. It waits for the first one."""
        end = time.time() + limit
        while True:
            found = [view["text"] for view in self.views() if view["id"].endswith(f"/{id}")]
            if found or time.time() > end:
                return found
            time.sleep(0.5)

    @contextlib.contextmanager
    def messages(self):
        """Listen for the short messages (toasts). It gives a function with the texts of the messages that were shown from the start on.

        Find the view first, then tap it inside with tap_box(). views(), find(), texts() and tap() do not work inside: adb reads the
        screen with uiautomator too.
        """
        log = self.out / "events.txt"
        with log.open("wb") as file:
            listener = subprocess.Popen([self.adb, "-s", self.serial, "shell", "uiautomator events"], stdout=file, stderr=subprocess.STDOUT)
        try:
            time.sleep(2)  # it needs about 1 second to start, and says nothing when it is ready
            yield lambda: re.findall(TOAST, log.read_text("utf-8", "replace"), re.S)
        finally:
            listener.terminate()
            listener.wait()
            self.shell("pkill uiautomator")
            self.wait(lambda: not self.shell("pidof uiautomator"), 10)
            log.unlink()

    def box(self, text=None, id=None, description=None, limit=20):
        """The box of a view like find(), but the view must be there."""
        box = self.find(text, id, description, limit)
        if not box:
            raise Fail(f"'{text or id or description}' is on the screen", f"it is not on the screen {self.screen()}")
        return box

    def tap(self, text=None, id=None, description=None, limit=20, touch=False):
        box = self.box(text, id, description, limit)
        self.touch_box(box) if touch else self.tap_box(box)

    def touch_box(self, box):
        """A touch on the screen of the emulator itself, for a screen that ignores the taps of adb."""
        for state in "10":
            self.run("emu", "event", "mouse", str((box[0] + box[2]) // 2), str((box[1] + box[3]) // 2), "0", state)
            time.sleep(0.1)
        time.sleep(1.2)

    def tap_box(self, box):
        tap = f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}"
        if self.api < 29 or time.time() - self.began > 600:
            self.shell(tap)
            time.sleep(1.2)
            return
        clock = self.shell(f"echo $EPOCHREALTIME; {tap}; echo $EPOCHREALTIME").split()
        time.sleep(1.2)
        events = self.shell(f"logcat -d -b events -v epoch -T {float(clock[0]) - 5:.3f}")
        if tap_without_screen(events, float(clock[0]), float(clock[-1])):
            print("NOTE  Android was opening the screen of the app again at the moment of a tap (80000000), so the tap is made again", flush=True)
            time.sleep(1.5)
            self.shell(tap)
            time.sleep(1.2)

    def type_once(self, text):
        """Write in the field that is in use, in the place of its old text. Only for a check of the field while the user types: nobody looks if all of it came."""
        self.shell("input keyevent KEYCODE_MOVE_END " + "KEYCODE_DEL " * 40)
        self.shell(f"input text {text}")

    def type(self, text):
        """Write in the field that is in use, in the place of its old text. Only ASCII: adb cannot type Cyrillic.

        Android can stop its keyboard meanwhile, when the memory is full: then only "12" of "1287" comes. So it is written again when the field has another
        text, and each time is named. It never fails here: when the whole text is there and the result is wrong, the check itself says it.
        """
        wanted = "".join(shlex.split(str(text))).replace("%s", " ")  # what the shell and "input text" make of it
        for number in range(1, 4):
            self.type_once(text)
            seen = []

            def is_whole():
                seen[:] = [view["text"] for view in self.views() if view["in use"]] or seen
                return wanted in seen
            if self.wait(is_whole, 8):
                return
            print(f"NOTE  the field has {seen} and not '{wanted}' after it was written, try {number}", flush=True)

    def back(self, screen):
        """Press 'back' and wait for the screen that was there before."""
        self.shell("input keyevent KEYCODE_BACK")
        self.wait_screen(screen)

    def swipe_up(self, box):
        """A short swipe in the middle of a view. A swipe from the edge of the screen means 'back'."""
        x, y, move = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2, (box[3] - box[1]) // 9
        self.shell(f"input swipe {x} {y + move} {x} {y - move} 400")

    def pixels(self, box, border=0.1):
        """The rows of pixels in a view, 4 bytes for a pixel. The border of the view (a tenth on every side) is left out."""
        for _ in range(3):  # sometimes Android gives no picture, or only a part of it
            raw = self.run("exec-out", "screencap").stdout
            width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
            if width and height and len(raw) > width * height * 4:
                break
            time.sleep(1)
        else:
            raise Fail("Android gives a picture of the screen", f"{len(raw)} bytes for {width} x {height}")
        pixels = raw[len(raw) - width * height * 4:]
        side, end = int((box[2] - box[0]) * border), int((box[3] - box[1]) * border)
        left, right, top, bottom = box[0] + side, box[2] - side, box[1] + end, box[3] - end
        rows = [pixels[(y * width + left) * 4:(y * width + right) * 4] for y in range(top, bottom)]
        if not rows or not all(rows):
            raise Fail(f"the view is on the screen of {width} x {height}", f"its place is {box}")
        return rows

    def one_colour(self):
        """What is wrong with a screen that shows nothing, or "". Android can say that the app is in front and not show it. Then every point has the same
        colour, and when all is 0 the picture is transparent: no window gives it anything, and a viewer can show it as white."""
        width, height = map(int, re.findall(r"size: (\d+)x(\d+)", self.shell("wm size"))[-1])
        seen = {bytes(row[i:i + 4]) for row in self.pixels((0, 0, min(width, height), min(width, height)), 0)[::20] for i in range(0, min(width, height) * 4, 80)}
        if len(seen) > 1:
            return ""
        point = tuple(seen.pop())
        return f"the screen has one colour, {point}" + (", the picture is transparent" if point == (0, 0, 0, 0) else "")

    def has_text_drawn(self, box):
        """True when a view has text on its background. It is for views that do not give their text to adb.

        The background has one colour in every row (the difference is 1 or 2 of 255). Text makes a big difference.
        """
        return any(max(row[colour::4]) - min(row[colour::4]) > 40 for row in self.pixels(box) for colour in range(3))

    def brightness(self, box):
        """The brightness (0 to 255) of most of the pixels in a view."""
        greens = sorted(b"".join(row[1::4] for row in self.pixels(box)))
        return greens[len(greens) // 2]

    def screenshot(self, name):
        (self.out / f"{name}.png").write_bytes(self.run("exec-out", "screencap", "-p").stdout)
