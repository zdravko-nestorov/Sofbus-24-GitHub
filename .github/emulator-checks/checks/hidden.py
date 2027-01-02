"""A trial, not for master: when does Android 10 hide the whole app? A message of the app is open, the app goes away in one of six ways and starts again from the
icon. A hidden app: the picture of the screen has one colour, and Android finds no window for a touch. Then the windows, the layers and the input are saved."""
import os
import re
import time
from collections import Counter

from app import ICON, PACKAGE
from device import Fail
from fakesite import NEW_VERSION, with_site
from keep import MENU_INFO

ROUNDS = int(os.environ.get("HIDDEN_ROUNDS", 15))
WAYS = {"force": "message open, force-stop, start at once", "wait": "message open, force-stop, 3 s, start", "closed": "message closed, force-stop, start at once",
        "user": "message open, home, 3 s, icon", "kill": "message open, home, Android ends the process, icon at once", "killwait": "the same, the icon after 3 s"}


def colours(device):
    """How many colours the middle of the screen has, and the first one with its transparency."""
    width, height = map(int, re.findall(r"size: (\d+)x(\d+)", device.shell("wm size"))[-1])
    rows = device.pixels((0, 0, width, height), 0)[::40]
    seen = {bytes(row[i:i + 4]) for row in rows for i in range(0, len(row), 160)}
    return len(seen), tuple(next(iter(seen)))


def leave(app, way):
    device = app.device
    if way == "closed":
        device.shell("input keyevent KEYCODE_BACK; sleep 1")
    if way in ("force", "wait", "closed"):
        app.stop()
        time.sleep(3 if way == "wait" else 0)
        return ""
    device.shell("input keyevent KEYCODE_HOME; sleep 3")
    if way == "user":
        return ""
    before = device.shell(f"pidof {PACKAGE}")
    how = "am kill"
    # The process ends and the icon is tapped in one command of the phone, so nothing waits for adb
    wait = "sleep 3; " if way == "killwait" else ""
    said = device.shell(f"for i in 1 2 3 4 5 6 7 8 9 10; do am kill {PACKAGE}; [ -z \"$(pidof {PACKAGE})\" ] && break; sleep 0.3; done; echo \"left $(pidof {PACKAGE})\"; {wait}{ICON}")
    if f"left {before}" in said:
        how = "not ended"
    return how


def save(app, name):
    device = app.device
    device.screenshot(name)
    for what, command in {"window": "dumpsys window", "surfaces": "dumpsys SurfaceFlinger", "input": "dumpsys input", "activities": "dumpsys activity activities",
                          "events": "logcat -d -b events -t 1500", "main": "logcat -d -b main -b system -t 3000"}.items():
        (device.out / f"{name}-{what}.txt").write_text(device.shell(command), encoding="utf-8")


def one(app, way, name):
    """ "good", "hidden", or why the round says nothing."""
    device = app.device
    device.shell("input keyevent KEYCODE_BACK; sleep 1")
    app.stop()
    time.sleep(3)
    device.shell(ICON)
    device.wait_screen("Sofbus24")
    app.menu(MENU_INFO)
    device.wait_screen("About")
    device.tap(id="action_about_update_app")
    if not device.find(id="android:id/button[13]", limit=15):
        return "no message"
    how = leave(app, way)
    if how == "not ended":
        return "Android did not end the process"
    if way not in ("kill", "killwait"):
        device.shell(ICON)
    time.sleep(4)
    many, first = colours(device)
    device.shell(f"log -t HiddenTap {name}; input tap 99 132; sleep 1")
    lost = device.shell("logcat -d -b system -b main").rpartition(f"HiddenTap: {name}")[2].count("no touchable window")
    if many > 1 and not lost:
        return "good"
    save(app, name)
    time.sleep(5)
    later, _ = colours(device)
    device.screenshot(f"{name}-later")
    return f"hidden: {many} colour {first}, touches without a window {lost}, 5 s later {later} colours, {device.screen()} is in front"


def rounds(way):
    def check(app, site):
        site.write("configuration.xml", NEW_VERSION)
        seen = Counter()
        for number in range(1, ROUNDS + 1):
            name = f"hidden-{way}-{number}"
            try:
                result = one(app, way, name)
            except Fail as fail:
                result = f"the round broke: {fail}"[:160]
                app.device.screenshot(f"{name}-broke")
            seen["hidden" if result.startswith("hidden") else result] += 1
            if result != "good":
                print(f"NOTE  {WAYS[way]}, round {number}: {result}", flush=True)
        return seen == Counter(good=ROUNDS), f"{WAYS[way]}: {ROUNDS} good starts", dict(seen)
    return with_site(check)


ALL = {f"hidden-{way}": rounds(way) for way in WAYS}
