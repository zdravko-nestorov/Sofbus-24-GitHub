"""The checks of the start screen and of what is over it: a home screen of the app never comes over the arrivals that the user opened from the widget.

Two things can open a home screen too late. A second start screen: another launcher, or "Open" after an installation, starts the app once more
over the open app. And the first start screen, when the user taps the icon and then the widget while the app still loads.
"""
import re
import shutil
import subprocess
import time
from collections import Counter
from pathlib import Path

from app import HOME, HOME_MAP, HOME_SCREENS, HOME_STANDARD, HOME_VEHICLES, ICON, PACKAGE, TAB_SEARCH, preferences
from closest import ORLOV, never_asks, put, refuse, turn, with_positions
from daily import has_content
from device import Fail, Skip
from fakesite import STOP as SEARCHED, result, with_site
from settings import COMMON, change, open_settings
from start import FILM, HIGH, HOMES, START, WIDE, fresh, opened, window
from widget import ARRIVALS, LINES, SHOWN, STOP, add, answer, clock, expect_minutes, forget_task, is_locked, lock_screen, serve, unlock_screen

TAPS = 15  # with one second start screen in the same moment, the app before the repair failed 1 of 10 times on Android 15 and 2 of 6 on 16
WATCH = 7  # seconds. An app that starts from zero on a slow machine opened its home screen 4 s after the arrivals
LATE = 8  # seconds from the tap to the arrivals. The app starts from zero on a slow machine in 4
BACK = 5  # seconds from "back" on the arrivals to the home screen below them
MISSED = "the tap did not reach the widget"
ICON_LAST = "the icon came last, Android closed the arrivals"
NO_GAP = "the home screen was not opened over the arrivals"  # only with the pause: this tap says nothing about the gap
AGAIN = MISSED, ICON_LAST, NO_GAP  # Android did not make the wanted order. It is no result, so the tap is tried again
LATER = 0.015  # seconds: how much later the app starts after a tap that did not reach the widget, and two times more after each next one
AIM = 0.03  # seconds from the start by the icon to the arrivals of the widget. Then Android makes the home screen over them most often
PAUSE = "files/pause-before-home"  # the test build waits just before it opens the home screen, one second for each letter in this file
STILL = 4  # seconds of this wait. After 5 Android says that the app does not answer, and its window is over everything
FLASH = 0.2  # seconds of another picture that nobody sees as a flash
LEAVE = "input keyevent KEYCODE_HOME; sleep 1.5"
# The intent of the icon has the category of a launcher, this one has not. So Android does not only bring the app to the front, it makes one more start screen
SECOND = f"am start -f 0x10000000 -n {PACKAGE}/{PACKAGE}.{START} > /dev/null 2>&1"
AMOLED, LIGHT = ("sofbusThemeAmoled", r"AMOLED \((черна|black)\)"), COMMON[0][2]


def stack(device):
    """The open screens of the app, the top one first. One with the sign "f" is closed already, and Android only has not removed it yet."""
    found = re.findall(rf"Hist\s+#\d+: ActivityRecord\{{\S+ u0 {re.escape(PACKAGE)}/([^\s}}]+)([^}}\n]*)", device.shell("dumpsys activity activities"))
    return [name.split(".")[-1] for name, more in found if not more.endswith(" f")]


def open_from_icon(app):
    """The user starts the app from its icon. A start with SECOND would then be the same one, and Android makes no second start screen for it."""
    app.stop()
    app.device.shell(ICON)
    app.device.wait_screen("Sofbus24")
    time.sleep(4)


def as_it_was(app, site):
    """A second start of the open app. The user sees the app as it was, and "back" leads to its home screen."""
    device = app.device
    serve(site, SEARCHED, answer(*LINES))
    open_from_icon(app)
    home = stack(device)
    app.open_tab(TAB_SEARCH)
    app.search(SEARCHED)
    seen, expected = {}, {}

    def second(name):
        before = device.screen(), stack(device)
        for way, leave in (("", ":"), (", from the home screen of Android", LEAVE)):
            device.shell(f"logcat -b events -c; {leave}; {SECOND}")
            time.sleep(6)
            # The last number shows that Android really made a second start screen
            seen[name + way], expected[name + way] = (device.screen(), stack(device), opened(app, START)), (*before, 1)
    second("a tab")
    seen["the searched stop is still there"], expected["the searched stop is still there"] = bool(device.find(text=f".*: {SEARCHED}", limit=5)), True
    result(app)
    second("the arrivals")
    device.back("Sofbus24")
    seen["the tabs"], expected["the tabs"] = len(app.tabs()) > 2, True
    seen["the screens at the end"], expected["the screens at the end"] = stack(device), home
    return seen == expected, expected, seen


def no_flash(app, options):
    """A film of a second start over the open app. The picture never changes, so the user sees no empty and no black screen."""
    device = app.device
    if not shutil.which("ffmpeg"):
        raise Skip("ffmpeg is not on this computer, and the film needs it")
    app.fresh(auto_update=False)
    open_from_icon(app)
    high, top = window(device)
    try:
        device.shell(f"logcat -b events -c; screenrecord --size 540x{HIGH * 5} --bit-rate 8000000 --time-limit 8 {FILM} & sleep 3; {SECOND}; wait")
        video = device.out / "second-start.mp4"
        video.write_bytes(device.file(FILM))
    finally:
        device.shell(f"rm -f {FILM}")
    times = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "frame=best_effort_timestamp_time", "-of", "csv=p=0",
                            str(video)], capture_output=True, text=True, timeout=120).stdout.replace(",", " ").split()
    raw = subprocess.run(["ffmpeg", "-v", "error", "-i", str(video), "-vf", f"crop=540:{high}:0:{top},scale={WIDE}:{HIGH}", "-fps_mode", "passthrough",
                          "-f", "rawvideo", "-pix_fmt", "gray", "-"], capture_output=True, timeout=120).stdout
    films = [raw[i:i + WIDE * HIGH] for i in range(0, len(raw) - WIDE * HIGH + 1, WIDE * HIGH)]
    if not films:
        raise Skip("Android made no film")
    other = [sum(abs(a - b) for a, b in zip(film, films[0])) / len(film) > 8 for film in films]
    seconds = [float(second) for second in times[:len(films)]] + [float(times[len(films) - 1])]
    changed = sum(seconds[i + 1] - seconds[i] for i, is_other in enumerate(other) if is_other)
    print(f"NOTE  {len(films)} pictures in the film, another picture for {changed:.2f} s", flush=True)
    show = "start screens made {}, another picture for more than {} s: {}, at the end: {}, the screen is {}".format
    made = opened(app, START)
    return (made == 1 and changed <= FLASH and not other[-1] and device.screen() == "Sofbus24",
            show(1, FLASH, False, False, "Sofbus24"), show(made, FLASH, changed > FLASH, other[-1], device.screen()))


def watch(device):
    """The screens on top after the tap, in their order, and the seconds until the arrivals came. It ends WATCH seconds after them.

    When they do not come, it ends after 4 seconds if nobody asked for them, and after 20 if Android made them and does not show them
    """
    began, tops, came = time.time(), [], None
    while True:
        passed = time.time() - began
        if came is not None and passed > came + WATCH or came is None and passed > 4 and (passed > 20 or not asked_for(device.shell("logcat -d -b events -v brief"))):
            return tops, came
        screen = device.screen()
        if screen not in (*tops[-1:], "no window"):
            tops.append(screen)
            came = passed if came is None and screen == ARRIVALS else came
        time.sleep(0.2)


def asked_for(events):
    """True when Android has made the screen with the arrivals, by the events since the tap."""
    return bool(re.search(rf"[wa]m_create_activity\S*.*\.{ARRIVALS}\b", events))


def icon_last(events):
    """Did the start from the icon come after the tap on the widget? Then Android closes the arrivals ("finishOnTaskLaunch"), as the app wants it."""
    return bool(re.search(rf"[wa]m_finish_activity\S*.*\.{ARRIVALS},reset-task\b", events))


def ahead(starts):
    """The seconds from the start by the check to the arrivals of the widget, by the words of Android. Below 0 when the start by the check came last."""
    def last(words):
        found = re.findall(rf"(\d\d:\d\d:\d\d)(\.\d+) .*START u0 .*{words}", starts)
        return clock(found[-1][0]) + float(found[-1][1]) if found else None
    icon, widget = last(rf"{START}\b.* from uid 2000\b"), last(rf"{ARRIVALS}\b")
    return None if None in (icon, widget) else widget - icon


def next_start(later, missed, gap):
    """How many seconds after the tap the app starts next time, by what this tap had. "missed" is the number of the last taps that did not reach the widget."""
    if missed:
        return min(later + LATER * 2 ** (missed - 1), 2)
    return later if gap is None else max(later + (gap - AIM) * 0.6, -1)


def came_over(events, home):
    """Did Android make the home screen over the arrivals, and was it shown there? A screen has no picture before its "onResume".

    The start screen is alone when it opens the home screen, and the arrivals can come just before it. On Android 14 that were 6 of 15 taps with 3a9a0822
    """
    after = re.split(rf"[wa]m_create_activity\S*.*\.{ARRIVALS}\b", events, maxsplit=1)[-1]
    made = re.split(rf"[wa]m_create_activity\S*.*\.{home}\b", after, maxsplit=1)
    return len(made) == 2, len(made) == 2 and bool(re.search(rf"[wa]m_on_resume_called\S*.*\.{home}\b", made[1]))


def with_tap(before, together=":", taps=TAPS, home=HOME_STANDARD, film=False, turn_phone=False, paused=False):
    """The widget is tapped in the same moment as the command "together". The arrivals stay on top, and "back" opens the home screen below them.

    "paused": a very slow phone. The app has seen that its start screen is alone, and then it stands still before it opens the home screen. The user
    goes back and taps the widget in this time. So Android creates the arrivals in between, with every tap
    "turn_phone": the user turns the phone over the arrivals, so Android makes every screen again. The home screen still opens only one time
    """
    below = HOME_SCREENS[home]

    def check(app, site):
        device, seen, opens, waits, covered, under = app.device, Counter(), [], [], [], []
        serve(site, STOP, answer(*LINES))
        add(app)
        expect_minutes(app, SHOWN, "when it is new")
        box = device.box(id="arrivals_widget_line")
        tap = f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}"
        forget_task(app)
        app.write(HOME, preferences(f'<int name="user_choice" value="{home}" />'))
        # The number of this try in the names of the files, so nothing is written over
        tries = 1 + max((int(file.name.split("-")[1]) for file in device.out.glob("second-*-*-*")), default=0)

        def judge(number):
            (tops, came), screens = watch(device), stack(device)
            opens.append("-" if came is None else f"{came:.1f}")
            story = f"{tops}, the screens are {screens}"
            events = device.shell("logcat -d -b events -v brief")
            if icon_last(events):
                return ICON_LAST
            if ARRIVALS not in screens:
                # The home screen of Android can be paused for the app before the tap. Then Android drops the touch and nobody asks for the arrivals:
                # that is no result, so it is tried again. Arrivals that were asked for and are not there are a fault
                return f"the arrivals were asked for and are not there: {story}" if asked_for(events) else MISSED
            over, shown = came_over(events, below)
            covered.extend([number] * over)
            under.extend([number] * (not over and below in screens))
            if tops[-1:] != [ARRIVALS] or set(tops[tops.index(ARRIVALS):]) & set(HOME_SCREENS.values()):
                device.screenshot(f"second-{tries}-{number}-top")
                return story
            if came > LATE and not paused:
                return f"the arrivals came only after {came:.0f} s: {story}"
            if shown:
                return f"{below} was shown over the arrivals for a moment: {story}"
            if paused:
                app.write(PAUSE, b"")  # "back" opens the home screen in the usual time
            if turn_phone:
                turn(device, 1)
                device.shell("logcat -b events -c")
            began = time.time()
            device.shell("input keyevent KEYCODE_BACK")
            is_back = device.wait(lambda: device.screen() == below, 20)
            waits.append(round(time.time() - began, 1))
            if turn_phone and is_back:
                time.sleep(4)
                times, after = opened(app, below), stack(device)
                device.screenshot(f"second-{tries}-{number}-turned")
                turn(device, 0)  # the check finds the tabs only in portrait
                # The home screen that waits under the arrivals was made before the turn or is made on "back". It is never made two times
                if times > 1 or after != [below, START]:
                    return f"{story}, after the turn and back {below} came {times} times: {after}"
            if not is_back or waits[-1] > BACK or not has_content(app, home):
                device.screenshot(f"second-{tries}-{number}-back")
                return f"{story}, {waits[-1]} s after back: {device.screen()}, {stack(device)}"
            return NO_GAP if paused and not over else "good"
        # Seconds from the tap to the start by the check. Below 0 the app starts first. Android says what the order really was, and the next tap uses it
        later, missed, gaps = 0, 0, []
        for number in range(1, taps * 4 + 1):
            forget_task(app)
            if paused:
                app.write(PAUSE, b"")
            before(app, tap)
            record = f"screenrecord --size 540x{HIGH * 5} --bit-rate 8000000 --time-limit 7 {FILM} & sleep 2; " if film else ""
            if paused:
                app.write(PAUSE, b"x" * STILL)
                device.shell(f"logcat -b events -c; {ICON}")
                # The lines open only after the location is known or given up, 3.3 to 3.9 s. So the user leaves when the app stands still, not after fixed seconds
                device.wait(lambda: Path(PAUSE).name in device.shell("logcat -d -b events -v brief"), 20)
                device.shell(f"input keyevent KEYCODE_HOME; sleep 1.5; {tap}")
            else:
                device.shell(f"logcat -b events -c; {record}(sleep {max(0, later):.3f}; {together}) & sleep {max(0, -later):.3f}; {tap}; wait")
            if film:
                (device.out / f"second-{tries}-{number}-film.mp4").write_bytes(device.file(FILM))
            word = judge(number)
            seen[word] += 1
            missed = missed + 1 if word == MISSED else 0
            if together != ":":
                gap = None if missed else ahead(device.shell("logcat -d -b system | grep 'START u0'"))
                gaps.append("-" if gap is None else f"{gap * 1000:.0f}")
                later = next_start(later, missed, gap)
            if word not in ("good", *AGAIN):  # the events say who opened what, and when
                (device.out / f"second-{tries}-{number}-events.txt").write_text(f"{below}: {word}\n" + device.shell("logcat -b events -b system -t 2500"))
            if seen.total() - sum(seen[one] for one in AGAIN) == taps:
                break
        print(f"NOTE  seconds from the tap to the arrivals: {' '.join(opens)}, from back to the home screen: {waits}, tried again: {[(one, seen[one]) for one in AGAIN]}, "
              f"ms from the icon to the arrivals: {' '.join(gaps) or 'no icon'}. The order of Android: the home screen over the arrivals at {len(covered)} taps {covered}, under them at {len(under)} taps {under}", flush=True)
        tried = seen.total() - sum(seen[one] for one in AGAIN)
        if tried < taps:
            raise Fail(f"{taps} taps that open the arrivals", dict(seen))
        return (seen["good"] == taps, f"the arrivals stay on top for {WATCH} s, and {below} comes in {BACK} s after back, {taps} times",
                {word: count for word, count in seen.items() if word not in AGAIN})
    return check


def with_pause(*options, **more):
    """The checks after this one have no pause again."""
    def run(app, site):
        try:
            return with_tap(*options, paused=True, **more)(app, site)
        finally:
            app.write(PAUSE, b"")
    return run


def turned(check):
    """Android has its own setting for the rotation again at the end."""
    def run(app, site):
        with app.device.kept("system accelerometer_rotation", "system user_rotation"):
            return check(app, site)
    return run


def keys(text):
    return lambda app, tap: app.device.shell(text)


def open_arrivals(app, tap):
    app.device.shell(tap)
    app.device.wait_screen(ARRIVALS, 20)
    time.sleep(3)


def locked(start, seconds=8, stopped=False):
    """The phone is locked over the app, and unlocked again. Then the user goes to the home screen of Android and taps the widget."""
    def before(app, tap):
        device = app.device
        start(app, tap)
        device.shell("input keyevent KEYCODE_SLEEP")
        time.sleep(seconds)
        if stopped:
            process = device.shell(f"pidof {PACKAGE}").split()
            device.shell(f"run-as {PACKAGE} kill -9 {' '.join(process)}")
            if not device.wait(lambda: app.is_stopped(*process[:1]), 5):  # the widget can start a new process at once
                raise Skip("the app does not stop while the screen is off")
        if not device.wait(lambda: is_locked(device), 10):
            raise Skip("the emulator shows no lock screen")
        unlock_screen(device)
        app.leave()
        time.sleep(1.5)
    tapped = with_tap(before, taps=10)

    def check(app, site):
        with lock_screen(app.device):
            return tapped(app, site)
    return check


def restart(home):
    """The theme AMOLED on and off, with the restart that the app offers. The start screen makes itself again then, and it must not take itself for a second one."""
    screen = HOME_SCREENS[home]

    def check(app, options):
        device, seen = app.device, {}
        app.fresh(auto_update=False, home=home)
        app.start()
        for name, theme in (("on", AMOLED), ("off", LIGHT), ("on again", AMOLED)):
            device.wait_screen(screen)
            change(app, open_settings(app, COMMON[:1]), COMMON[0], theme)
            device.shell("input keyevent KEYCODE_BACK")
            device.tap(id="android:id/button1")
            device.wait(lambda: device.screen() == screen, 20)
            time.sleep(4)
            seen[name] = device.screen(), stack(device), has_content(app, home)
        expected = dict.fromkeys(seen, (screen, [screen, START], True))
        return seen == expected, expected, seen
    return check


def approximate(app):
    """The lines are the home screen and only the approximate location is allowed. The home screen opens one time, also after the user leaves and comes back."""
    device = app.device
    if device.api < 31:
        raise Skip("before Android 12 the user cannot choose the approximate location only")
    fresh(app, HOME_VEHICLES)
    device.shell(f"pm revoke {PACKAGE} android.permission.ACCESS_FINE_LOCATION")
    if not never_asks(app, "FINE"):
        refuse(app)
    put(app, ORLOV, "network", 2000)
    app.stop()
    device.shell(f"logcat -b events -c; {ICON}")
    screen, seen = HOME_SCREENS[HOME_VEHICLES], []
    for leave in (False, True):
        if leave:
            app.leave()
            device.shell(f"sleep 2; {ICON}")
        device.wait(lambda: device.screen() == screen, 20)
        time.sleep(6)
        seen.append((device.screen(), opened(app, screen), stack(device)))
    expected = [(screen, 1, [screen, START])] * 2
    return seen == expected and app.granted("COARSE") and not app.granted("FINE"), expected, seen


# The app is left before it has loaded, so it starts from zero under the arrivals. Commit 8cb3b6e7 failed here 10 of 10 times
LOADING = keys(f"{ICON}; sleep 0.3; {LEAVE}; sleep 1.5")
# The same, also on a fast machine: the app is left in the moment when its start screen is in front. The load needs 0.3 s or more after that
LEFT = keys(f"logcat -b events -c; {ICON}; timeout 20 logcat -b events -m 1 -s wm_on_resume_called am_on_resume_called > /dev/null; {LEAVE}; sleep 3")
OPEN = keys(f"{ICON}; sleep 5")
ALL = {"widget-second-start": with_site(as_it_was), "widget-second-film": no_flash,
       "widget-second-tap": with_site(with_tap(keys(f"{ICON}; sleep 5; {LEAVE}"), SECOND)),
       "widget-first-tap": with_site(with_tap(LOADING, ICON)),
       "widget-first-tap-map": with_site(with_tap(LOADING, ICON, 5, HOME_MAP)),
       "widget-first-tap-vehicles": with_site(with_tap(LOADING, ICON, 5, HOME_VEHICLES)),
       "widget-first-gap": with_site(with_pause(LEFT)),
       "widget-first-gap-map": with_site(with_pause(LEFT, taps=5, home=HOME_MAP)),
       "widget-first-gap-vehicles": with_site(with_pause(LEFT, taps=5, home=HOME_VEHICLES)),
       "widget-first-turn": with_site(turned(with_tap(LOADING, ICON, 5, turn_phone=True))),
       "widget-first-film": with_site(with_tap(LOADING, ICON, 5, film=True)),
       "widget-locked-open": with_site(locked(OPEN)), "widget-locked-loading": with_site(locked(keys(f"{ICON}; sleep 0.3"))),
       "widget-locked-arrivals": with_site(locked(open_arrivals, 60)), "widget-locked-stopped": with_site(locked(OPEN, stopped=True)),
       **{f"themes-restart-{word}": restart(home) for word, home in HOMES.items()}, "start-approximate": with_positions(approximate)}
