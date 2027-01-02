"""A trial, not for master: the app is opened from its icon, the user goes home and taps the widget. Does a home screen of the app come over the arrivals?

The owner saw this on a Xiaomi with Android 15. Every way is tried ROUNDS times, and after each tap the screen is watched for WATCH seconds without "back".
"""
import functools
import os
import re
import time
from collections import Counter

from app import HOME_SCREENS, ICON, PACKAGE
from device import Fail
from fakesite import with_site
from widget import ARRIVALS, LINES, SHOWN, STOP, add, answer, expect_minutes, forget_task, serve

ROUNDS = int(os.environ.get("ICON_ROUNDS") or 10)
WATCH = 10
HOME = "input keyevent KEYCODE_HOME"
RECENT = "input keyevent KEYCODE_APP_SWITCH"
# Another intent than the one of the icon: Android then puts a second start screen over the open app. A user has no such button, it is only to wake the start screen
SECOND = f"am start -f 0x10000000 -n {PACKAGE}/{PACKAGE}.HomeScreenSelect > /dev/null 2>&1"
LOADING = (0.1, 0.2, 0.3, 0.4, 0.5, 0.7, 0.9, 1.2, 1.5, 2)
CLOSE = (0, 0.01, 0.02, 0.03, 0.05)  # later than that the app is over the widget already
OVER, GOOD, LOST = "A HOME SCREEN IS OVER THE ARRIVALS", "good", "the tap did not reach the widget"
# What happens before the tap. {p} is the pause of this turn
WAYS = {
    "loaded": (LOADING, f"{ICON}; sleep 5; {HOME}; sleep 1.5", "{tap}"),
    "loading": (LOADING, f"{ICON}; sleep {{p}}; {HOME}; sleep 1", "{tap}"),
    "recent": (LOADING, f"{ICON}; sleep {{p}}; {HOME}; sleep 2; {RECENT}; sleep 1.5; {HOME}; sleep 1.5", "{tap}"),
    "postponed": (CLOSE, f"{ICON}; sleep 0.3; {HOME}; sleep 3", f"({ICON}) & sleep {{p}}; {{tap}}; wait"),
    # As "loaded", but the app was opened with another intent than the one in the widget. So the tap on the widget itself makes a second start screen
    "other": (LOADING, f"{SECOND}; sleep 5; {HOME}; sleep 1.5", "{tap}"),
    "other-loading": (LOADING, f"{SECOND}; sleep {{p}}; {HOME}; sleep 1", "{tap}"),
    "second": (CLOSE, f"{ICON}; sleep 5; {HOME}; sleep 1.5", f"({SECOND}) & sleep {{p}}; {{tap}}; wait"),
}
SHORT = {"HomeScreenSelect": "START", "Sofbus24": "HOME", ARRIVALS: "ARRIVALS"}


def watch(device):
    """The names of the screens on top, each with the second when it came."""
    began, seen = time.time(), []
    while time.time() - began < WATCH:
        screen = device.screen()
        if not seen or seen[-1][1] != screen:
            seen.append((round(time.time() - began, 1), screen))
        if time.time() - began > 4 and ARRIVALS not in [name for _, name in seen]:
            break  # the tap is lost, or the arrivals are already covered
        time.sleep(0.2)
    return seen


def steps(device, since):
    """What Android did with the three screens of the app since this time, from its events."""
    found = []
    for line in device.shell("logcat -d -b events -v time").splitlines():
        part = re.search(r"^(\S+ \S+) .*?\b(?:wm|am)_(?:on_)?(\w+?)(?:_called)?\b.*?\.(HomeScreenSelect|Sofbus24|ArrivalsWidgetStationActivity)\b", line)
        if part and part[1] >= since and "top_resumed" not in part[2]:
            found.append((part[1][-6:], SHORT[part[3]], part[2]))
    return found


def judge(seen, done):
    """What the user got: the screens that were on top, and the events of Android."""
    tops = [name for _, name in seen]
    opened = [number for number, (_, screen, what) in enumerate(done) if screen == "ARRIVALS" and what in ("create", "create_activity", "resume")]
    if not opened and ARRIVALS not in tops:
        return LOST
    after = tops[tops.index(ARRIVALS) + 1:] if ARRIVALS in tops else tops
    over = any(screen == "HOME" and what in ("create", "create_activity", "resume") for _, screen, what in done[opened[0] + 1:]) if opened else False
    if over or any(name in HOME_SCREENS.values() for name in after):
        return OVER
    return GOOD if tops[-1] == ARRIVALS else f"another screen: {tops}"


def tap_after(app, way):
    """Open the arrivals with a tap on the widget in this way, and then once more from the home screen of Android."""
    pauses, before, tapping = WAYS[way]

    def check(app, site):
        device, seen, second, woke = app.device, Counter(), Counter(), 0
        serve(site, STOP, answer(*LINES))
        add(app)
        expect_minutes(app, SHOWN, "when it is new")
        box = device.box(id="arrivals_widget_line")
        tap = f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}"

        def turn(command, counter, name):
            since = device.shell("date '+%m-%d %H:%M:%S.%N'")[:18]
            device.shell(command)
            tops = watch(device)
            done = steps(device, since)
            said = judge(tops, done)
            counter[said] += 1
            print(f"NOTE  {name}: {said} | {tops} | {', '.join(' '.join(step) for step in done)}", flush=True)
            if said not in (GOOD, LOST):
                device.screenshot(f"icon-{name.replace(' ', '-')}")
                device.shell("input keyevent KEYCODE_BACK")
                time.sleep(2)
                print(f"NOTE  {name}: after \"back\" the screen is {device.screen()}", flush=True)
            return said, any(screen == "START" and what == "resume" for _, screen, what in done)
        for number in range(ROUNDS * 4):  # a tap that is lost is not a result, so there are more turns than rounds
            if seen.total() - seen[LOST] >= ROUNDS:
                break
            pause = pauses[number % len(pauses)]
            forget_task(app)
            time.sleep(1)
            device.shell("logcat -b events -c")
            device.shell(before.format(p=pause))
            said, front = turn(tapping.format(p=pause, tap=tap), seen, f"{way} {number + 1}, pause {pause}")
            woke += front
            if said != LOST:
                woke += turn(f"{HOME}; sleep 1.5; {tap}", second, f"{way} {number + 1}, the next tap")[1]
        bad = [name for name in (*seen, *second) if name not in (GOOD, LOST)]
        if seen[GOOD] + sum(seen[name] for name in set(bad)) < ROUNDS:
            raise Fail(f"{ROUNDS} taps that reach the widget", f"{dict(seen)}, the next tap {dict(second)}")
        return not bad, f"the arrivals stay on top for {WATCH} s", f"{dict(seen)}, the next tap {dict(second)}, the start screen was in front after {woke} taps"
    return check


ALL = {f"icon-tap-{way}": with_site(functools.partial(lambda way, app, site: tap_after(app, way)(app, site), way), oldest=29) for way in WAYS}
