"""The checks of the start: it ends with one home screen, also when the user or Android changes something during the load."""
import contextlib
import re
import shutil
import statistics
import subprocess
import time

from app import HOME, HOME_MAP, HOME_SCREENS, HOME_STANDARD, HOME_VEHICLES, ICON, PACKAGE, SETTLE
from device import Fail, Skip

START = "HomeScreenSelect"
HOMES = {"standard": HOME_STANDARD, "map": HOME_MAP, "vehicles": HOME_VEHICLES}
QUESTION = "sofbus24_home_screen_select"
# A slow phone: the app stands still from the moment its start screen is visible until GO. All of this runs on the emulator itself,
# because the load can end in 0.3 seconds
LOADING = ("timeout 20 logcat -b events -m 1 -s wm_on_resume_called am_on_resume_called > /dev/null; "
           f"run-as {PACKAGE} kill -STOP $(pidof {PACKAGE})")
WIDE, HIGH = 108, 240  # a picture of the film, made small
LOWER = 6  # lines of such a picture: the height of the status bar of Android
# Seconds. Android takes its icon away a moment before it uncovers the screen of the app: up to 0.08 in 18 films of the good app. The app of
# commit 8f52d31d, which was really empty at the start, had 0.38 or more in all of its 12 films
NO_PICTURE = 0.2
WHITE = 4  # seconds: the empty window of Android before version 12. Up to 2 on the runners of GitHub
FILM = "/data/local/tmp/sofbus24-start.mp4"
GO = f"run-as {PACKAGE} kill -CONT $(pidof {PACKAGE})"


def fresh(app, home):
    app.fresh(home=home)
    app.device.shell("logcat -b events -c")


def steps(app):
    """(event, screen) for every step in the life of a screen of the app since fresh(), the oldest first. Before Android 10 the names start with am_."""
    found = re.findall(r"[wa]m(_\w+)\s*\(\s*\d+\): \[(.*)\]", app.device.shell("logcat -d -b events -v brief"))
    named = [(f"wm{event}", re.search(rf"{re.escape(PACKAGE)}(?:/{re.escape(PACKAGE)}|/)?\.(\w+)", text)) for event, text in found]
    return [(event, screen[1]) for event, screen in named if screen]


def opened(app, screen):
    return steps(app).count(("wm_create_activity", screen))


def one_home_screen(app, home):
    """The home screen opens, and no second one opens after it."""
    screen = HOME_SCREENS[home]
    app.device.wait(lambda: app.device.screen() == screen, 40)
    time.sleep(6)
    show = "home screens opened: {}, the screen is {}".format
    expected, actual = show(1, screen), show(opened(app, screen), app.device.screen())
    return actual == expected, expected, actual


def slow_start(app, home, during, step, times):
    """Do something while the start data loads. The log must show that it came before the home screen, else try again."""
    for _ in range(3):
        fresh(app, home)
        app.device.shell(f"{ICON}; {LOADING}")
        during()
        result = one_home_screen(app, home)
        done, first = steps(app), ("wm_create_activity", HOME_SCREENS[home])
        if (done[:done.index(first)] if first in done else done).count((step, START)) >= times:
            return result
    raise Skip("the start data was loaded too early in 3 tries")


def change(app, options, home):
    """The theme of Android changes during the load, so Android makes a new start screen."""
    before = app.device.night()
    other = "no" if before == "yes" else "yes"
    try:
        return slow_start(app, home, lambda: app.device.shell(f"cmd uimode night {other}; sleep 1; {GO}"), "wm_on_create_called", 2)
    finally:
        app.device.shell(f"cmd uimode night {before}")


def back(app, options, home):
    """The user leaves the app during the load and comes back before its end."""
    def during():
        app.leave()
        app.device.shell(f"{ICON}; sleep 1; {GO}")
    return slow_start(app, home, during, "wm_on_resume_called", 2)


def find_option(device, text):
    """Scroll to this developer option, down to the end of the list and then up again. Android 11 does not go there by itself.

    An option at the lower end is under the buttons of Android. One that is in the list but not visible yet has an empty box, [0,0][0,0]:
    a tap there goes to the corner of the screen and opens the notifications.
    """
    height = int(re.findall(r"\d+", device.shell("wm size"))[-1])
    device.find(text=text, limit=5)  # a new Android goes to the option by itself, some time after the page is there
    swipes = 0
    for way in ("1500 500 700", "700 500 1500"):
        last = None
        for _ in range(60):
            views = device.views()
            box = next((view["box"] for view in views if re.fullmatch(text, view["text"])), None)
            if box and box[3] <= box[1]:
                print(f"NOTE  the option is in the list but not visible, its box is {box}", flush=True)
            elif box and height * 0.1 < box[1] and box[3] < height * 0.9:
                print(f"      the option is at {box} after {swipes} swipes", flush=True)
                return box
            now = [(view["text"], view["box"]) for view in views]
            if now and now == last:  # the end of the list
                break
            last = now or last
            device.shell(f"input swipe 500 {way} 800")  # a slow swipe, because the list must not run past it
            swipes += 1
    raise Fail(f"'{text}' is on the screen, where it can be tapped", f"it was not there in {swipes} swipes down and up, the screen is {device.screen()}")


@contextlib.contextmanager
def no_kept_activities(device):
    """The developer option "Don't keep activities": Android closes every screen that the user leaves, as on a phone with little memory.

    It must be a tap: a new value in the settings does nothing before the next boot.
    """
    def is_on():
        return device.shell("settings get global always_finish_activities") == "1"

    def tap_option(value):
        # Android 11 shows the developer options only after another page of the settings has seen that they are on
        device.shell("am force-stop com.android.settings; am start -W -a android.settings.DEVICE_INFO_SETTINGS; sleep 2")
        if device.api <= 26:  # the page is there only after 7 taps on the build number. Before them Android 8 opens a page that closes itself, and adb waits for it
            for _ in range(8):
                if device.find(text="Build number", limit=2):
                    break
                device.shell("input swipe 500 1700 500 500 300")
            left, top, right, bottom = device.find(text="Build number") or (0, 0, 0, 0)
            device.shell(f"for i in 1 2 3 4 5 6 7 8; do input tap {(left + right) // 2} {(top + bottom) // 2}; done; sleep 1")
        device.shell("am start -W -a android.settings.APPLICATION_DEVELOPMENT_SETTINGS"
                     " --es :settings:fragment_args_key immediately_destroy_activities")
        device.tap_box(find_option(device, "Don.t keep activities"))
        return device.wait(lambda: is_on() == value, 5)

    def switch(value):
        try:
            changed = tap_option(value)
        finally:  # also after an error. When they are open while the developer options go off, they switch off adb too
            device.shell("am force-stop com.android.settings")
        if not changed and value:
            raise Skip("the developer option \"Don't keep activities\" does not change to True")
        if not changed:  # left on, it changes every check after this one
            raise Fail("the developer option \"Don't keep activities\" is off again", "it stays on")

    with device.kept("global development_settings_enabled"):
        device.shell("settings put global development_settings_enabled 1")
        if is_on():  # a run that was stopped in the middle leaves it on, and a tap would switch it off
            switch(False)
        switch(True)
        try:
            yield
        finally:
            switch(False)


def closed(app, options, home):
    """The user leaves the app during the load, and Android closes the start screen."""
    def during():
        app.device.shell(f"input keyevent KEYCODE_HOME; sleep 1; {GO}")
        app.wait_left()
        time.sleep(6)
        app.device.shell(ICON)
    with no_kept_activities(app.device):
        return slow_start(app, home, during, "wm_on_paused_called", 1)


def window(device):
    """The part of a film of 540x1200 where the app draws: (height, top). A film of a shorter screen has black bars above and below it.

    From Android 15 an application draws on the whole screen. Before that not under the status bar (24 dp) and the three buttons (48 dp).
    """
    text = device.shell("wm size; wm density")
    wide, high = map(int, re.findall(r"size: (\d+)x(\d+)", text)[-1])
    unit = int(re.findall(r"density: (\d+)", text)[-1]) / 160 * 540 / wide  # pixels of the film in one dp
    height = 540 * high / wide
    top, status, buttons = (HIGH * 5 - height) / 2, *((24, 48) if device.api < 35 else (0, 0))
    return round(height - (status + buttons) * unit), round(top + status * unit)


def kinds(video, image, place=(1200, 0)):
    """[(second, kind)] for every picture of the film. The kinds are icon, empty, picture and other. The place is the answer of window().

    The film and the image of the start screen are made small and gray. The picture is known by its correlation with the image, outside the
    box in the middle: the dark layer over it and the size of the screen change nothing there. See shows().
    """
    if not shutil.which("ffmpeg"):
        raise Skip("ffmpeg is not on this computer, and the film of the start needs it")

    def gray(source, scale):
        done = subprocess.run(["ffmpeg", "-v", "error", "-i", str(source), *scale, "-f", "rawvideo", "-pix_fmt", "gray", "-"], capture_output=True, timeout=120)
        return [done.stdout[i:i + WIDE * HIGH] for i in range(0, len(done.stdout) - WIDE * HIGH + 1, WIDE * HIGH)]
    times = subprocess.run(["ffprobe", "-v", "error", "-select_streams", "v", "-show_entries", "frame=best_effort_timestamp_time", "-of", "csv=p=0",
                            str(video)], capture_output=True, text=True, timeout=120).stdout.replace(",", " ").split()
    films = gray(video, ["-vf", f"crop=540:{place[0]}:0:{place[1]},scale={WIDE}:{HIGH}", "-fps_mode", "passthrough"])
    size = f"540:{place[0]}"
    model = gray(image, ["-vf", f"scale={size}:force_original_aspect_ratio=increase,crop={size},scale={WIDE}:{HIGH}"])[0]

    def kind(film):
        if shows(film, model):
            return "picture"
        middle = sorted(film[WIDE * HIGH // 12:-WIDE * HIGH // 12])
        half = middle[len(middle) // 2]
        flat = sum(abs(one - half) <= 6 for one in middle) / len(middle)
        return "empty" if flat > 0.995 else "icon" if flat > 0.8 else "other"
    return [(float(second), kind(film)) for second, film in zip(times, films)]


def shows(film, model):
    """True when the film has the picture at this moment.

    In the first moment of a slow start the picture stands lower by the status bar, under a thin black bar, and then it goes to its place.
    """
    outside = [i for i in range(WIDE * HIGH) if HIGH * 0.08 < i // WIDE < HIGH * 0.36 or HIGH * 0.62 < i // WIDE < HIGH * 0.92]
    return any(correlation([film[i + lower * WIDE] for i in outside], [model[i] for i in outside]) > 0.8 for lower in range(LOWER + 1))


def correlation(one, two):
    a, b = sum(one) / len(one), sum(two) / len(two)
    top = sum((x - a) * (y - b) for x, y in zip(one, two))
    return top / ((sum((x - a) ** 2 for x in one) * sum((y - b) ** 2 for y in two)) ** 0.5 or 1)


def tap_on_icon(device):
    """The tap of a user on the icon, in the list of all applications. Android 12.0 shows no icon at the start when adb starts the application."""
    device.shell("input keyevent KEYCODE_HOME; sleep 2")
    width, height = map(int, re.findall(r"size: (\d+)x(\d+)", device.shell("wm size"))[-1])
    device.shell(f"input swipe {width // 2} {height * 5 // 6} {width // 2} {height // 5} 250; sleep 2")
    left, top, right, bottom = device.box(text="Софбус 24|Sofbus 24")
    return f"input tap {(left + right) // 2} {top + (bottom - top) // 3}"


def icon_goes(log):
    """What the log of Android says about the end of its icon: when its own animation starts, counted from the first drawing of the start screen, and how long
    it takes. The screen of the app is drawn before it, so a slow animation keeps the screen empty while the app is ready. 39 is the number of this animation."""
    def seconds(what):
        found = re.search(rf" (\d+):(\d+):([\d.]+) .*{what}", log)
        return found and int(found[1]) * 3600 + int(found[2]) * 60 + float(found[3])
    drawn, begin, end = (seconds(what) for what in (rf"VRI\[{START}\].*reportDrawFinished", r"jank_cuj_events_begin_request: \[39,", r"jank_cuj_events_(?:end|cancel)_request: \[39,"))
    return f"the animation of Android starts {begin - drawn:.2f} s after the app is drawn and takes {end - begin:.2f} s" if drawn and begin and end else "no times of the animation in the log"


def picture(app, options, home):
    """The picture with the loading is there as soon as the start screen is drawn, and not an empty screen.

    The start is filmed on the emulator, and the film is read afterwards. So nothing depends on how fast adb or the computer is.
    After the icon that Android shows, the next thing must be the picture. Before Android 12 Android shows an empty window and no icon, and
    the home screen may come without the picture.
    """
    device = app.device
    if not options.app_repo:
        raise Skip("it needs --app-repo, for the image of the start screen")
    image = options.app_repo / "sofbus24/src/main/res/drawable-xhdpi/bkg_home_screen_select.png"
    before, found, goes = device.shell("cmd uimode night").split()[-1], {}, {}
    try:
        for mode in ("no", "yes"):
            device.shell(f"cmd uimode night {mode}")
            fresh(app, home)
            go = tap_on_icon(device) if device.api == 31 else ICON
            device.shell("logcat -b events -c")
            device.shell(f"screenrecord --size 540x{HIGH * 5} --bit-rate 8000000 --time-limit 12 {FILM} & sleep 2; {go}; wait")
            word = next(word for word, number in HOMES.items() if number == home)
            video = device.out / f"start-picture-{word}-step-{mode}.mp4"
            video.write_bytes(device.file(FILM))
            log = device.shell("logcat -d -b events -v threadtime")
            (device.out / f"start-picture-{word}-step-{mode}-log.txt").write_text(log, encoding="utf-8")
            goes[mode] = icon_goes(log)
            seen = kinds(video, image, window(device))
            if device.screen() != HOME_SCREENS[home]:
                raise Fail(f"the screen {HOME_SCREENS[home]} opens after the start screen", f"the screen is {device.screen()}")
            found[mode] = [(second, kind) for i, (second, kind) in enumerate(seen) if i == 0 or seen[i - 1][1] != kind]
    finally:
        device.shell(f"rm -f {FILM}; cmd uimode night {before}")

    def empty(changes):
        """How many seconds the screen is empty between the icon and the picture, or the end of the film when no picture comes."""
        names = [kind for _, kind in changes]
        end = names.index("picture") if "picture" in names else len(names) - 1
        start = names.index("icon") if "icon" in names[:end] else end
        return sum(changes[i + 1][0] - changes[i][0] for i in range(start, end) if names[i] == "empty")

    def good(changes):
        """The picture comes, and between the icon and the picture the screen is not empty."""
        names = [kind for _, kind in changes]
        if device.api < 31:  # an empty window first. When the start data is ready at once, the home screen comes without the picture
            start = names.index("empty") if "empty" in names else None
            after = next((second for second, kind in changes[start + 1:] if kind != "empty"), None) if start is not None else 0
            return after is not None and (start is None or after - changes[start][0] <= WHITE)
        if "picture" not in names:
            return False
        return "icon" in names[:names.index("picture")] and empty(changes) <= NO_PICTURE
    show = "a picture right after the icon: light Android {}, dark Android {}".format
    actual = [good(changes) for changes in found.values()]
    text = "; ".join(f"{mode}: " + ", ".join(f"{second:.2f} {kind}" for second, kind in changes[:14]) + f", {goes[mode]}" for mode, changes in found.items())
    return actual == [True, True], show(True, True), show(*actual) + f" (empty for {max(map(empty, found.values())):.2f} s, the limit is {NO_PICTURE}; {text})"


def push(app, options):
    """The app does not register for push messages. Nobody sends them any more."""
    app.fresh()
    app.start()
    time.sleep(SETTLE)
    log = app.device.shell(f"logcat -d -b main -v brief --pid $(pidof {PACKAGE})")
    if not log:
        raise Fail("the app has a log", "the log is empty")
    found = [line for line in log.splitlines() if re.match(r"./GCM\s*\(", line)]
    return not found, "no push registration in the log of the app", found[0] if found else "no push registration"


def question(app, options):
    """The first start asks for the home screen. The user leaves without an answer and comes back: the question is still there."""
    device = app.device
    app.fresh()
    device.shell(f"run-as {PACKAGE} rm {HOME}; logcat -b events -c; {ICON}")
    if not device.find(id=QUESTION, limit=40):
        raise Fail("the first start asks for the home screen", f"the screen is {device.screen()}")
    app.leave()
    device.shell(ICON)
    time.sleep(8)
    early = [screen for screen in HOME_SCREENS.values() if opened(app, screen)]
    if early or not device.find(id=QUESTION, limit=5) or "home_screen.xml" in app.files("shared_prefs"):
        raise Fail("the question is still there when the user comes back", f"opened without an answer: {early}, the screen is {device.screen()}")
    device.tap(id="sofbus24_home_screen_standard")
    device.tap(id="sofbus24_home_screen_select_btn")
    passed, expected, actual = one_home_screen(app, HOME_STANDARD)
    return passed, f"the question is still there, after the answer {expected}", f"the question is still there, after the answer {actual}"


def clear_map(app, options):
    """Android stops the app while the map is the home screen. The user comes back and clears the map."""
    app.fresh(home=HOME_MAP)
    app.stop()
    app.device.shell(ICON)
    app.device.wait_screen("ClosestStationsMap")
    time.sleep(SETTLE)
    app.leave_and_return()
    app.device.wait_screen("ClosestStationsMap")
    time.sleep(SETTLE)
    app.device.tap(id="action_gm_map_clear")
    time.sleep(8)
    screen = app.device.screen()
    return screen == "ClosestStationsMap", "screen ClosestStationsMap after 'Clear'", f"screen {screen}"


def part(check, home):
    """Make a check for one home screen."""
    return lambda app, options: check(app, options, home)


def no_services(app, options):
    """The home screen is the map, but the phone has no Google Play services. After the message the standard home screen opens. The
    choice of the user stays, so the message comes on the next start too."""
    device = app.device
    app.fresh(auto_update=False, home=HOME_MAP)
    device.shell("pm disable-user --user 0 com.google.android.gms")
    try:
        app.stop()
        device.shell(ICON)
        first = bool(device.find(text="Услуги за Google Play"))
        time.sleep(SETTLE)
        device.shell("input keyevent KEYCODE_BACK")
        opened = device.wait(lambda: device.screen() == "Sofbus24", 15)
        time.sleep(SETTLE)
        shown = opened and len(app.tabs()) == 3  # Favourites, Search and Schedule of the standard home screen
        device.screenshot("start-no-services-home")
        app.stop()
        device.shell(ICON)
        again = bool(device.find(text="Услуги за Google Play", limit=10))
    finally:
        device.shell("pm enable com.google.android.gms")
    show = "the message {}, the standard home screen after it {}, the message on the next start {}".format
    return first and shown and again, show(True, True, True), show(first, shown, again)


def cold_start(device, screen):
    """One cold start with the icon. {name: milliseconds after START in the log of Android}. A time that Android does not give is not there.

    first: the first picture of the app, as "am start -W" says it. shown: the last "Displayed" of the start. home: the first picture of the home
    screen is drawn, from the list of pictures that Android keeps for each window.
    """
    device.shell(f"am force-stop {PACKAGE}; sleep 2; logcat -b main -b system -c; sleep 0.3")
    total = re.search(r"TotalTime: (\d+)", device.shell(ICON.split(" >")[0].replace("am start ", "am start -W ", 1)))
    home = {}

    def drawn():
        window = re.search(rf"\.{screen}\b[^\n]*\n(?:(?!Window:).)*?---PROFILEDATA---\n(.*?)---PROFILEDATA---",
                           device.shell(f"dumpsys gfxinfo {PACKAGE} framestats"), re.DOTALL)
        lines = [line.split(",") for line in window[1].split()] if window else []
        home.update(zip(*lines[:2]) if len(lines) > 1 else ())  # the names of the columns and the first picture
        return int(home.get("FrameCompleted", 0)) > 0
    is_drawn = device.wait(drawn, 30)
    if device.screen() != screen:
        raise Fail(f"the screen {screen} opens", f"the screen is {device.screen()}")
    time.sleep(3)  # the work after the start is not a part of the next one, and "Displayed" can come late
    log = device.shell("logcat -d -b main -b system -v threadtime -v monotonic -s ActivityTaskManager ActivityManager")
    begin = re.search(rf"^\s*(\d+\.\d+).* START u0 .*{re.escape(PACKAGE)}/\S*{START}", log, re.MULTILINE)
    if not begin:
        raise Fail("the log of Android has the start", f"it is not there: {log[:300]}")
    shown = re.findall(rf"^\s*(\d+\.\d+).* Displayed {re.escape(PACKAGE)}/\S*\.{screen}\b", log, re.MULTILINE)
    times = {"first": int(total[1]) if total else None, "shown": round((float(shown[-1]) - float(begin[1])) * 1000) if shown else None,
             "home": round(int(home["FrameCompleted"]) / 1e6 - float(begin[1]) * 1000) if is_drawn else None}
    return {name: value for name, value in times.items() if value is not None}


def speed(app, options, home):
    """The live version and this one on the same emulator, in turns: a cold start until the home screen is drawn."""
    device = app.device
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    app.fresh(apk=options.old_apk, auto_update=False, home=home)
    app.start()
    found = {"old": [], "new": []}
    for _ in range(5):
        for name, file in (("old", options.old_apk), ("new", options.apk)):
            app.stop()
            device.install(file, older=True)
            cold_start(device, HOME_SCREENS[home])  # the first start after an installation is slower, so it does not count
            found[name] += [cold_start(device, HOME_SCREENS[home]) for _ in range(4)]
    times = {name: {kind: [one[kind] for one in starts if kind in one] for kind in ("first", "shown", "home")} for name, starts in found.items()}
    kind = next((kind for kind in ("home", "shown") if all(len(times[name][kind]) >= 15 for name in times)), None)
    if not kind:
        raise Fail("Android gives the time of the home screen", str(times))
    middle = {name: {one: round(statistics.median(values)) for one, values in kinds_.items() if values} for name, kinds_ in times.items()}
    limit = max(middle["old"][kind] * 1.15, statistics.quantiles(times["old"][kind], n=4)[2])
    return middle["new"][kind] <= limit, f"the median '{kind}' of the new version is at most {limit:.0f} ms", f"medians {middle}; all {times}"


ALL = {"start-no-services": no_services, "start-push": push, "start-question": question, "start-clear-map": clear_map,
       **{f"start-{name}-{word}": part(check, home)
          for name, check in (("change", change), ("back", back), ("closed", closed), ("picture", picture), ("speed", speed)) for word, home in HOMES.items()}}
