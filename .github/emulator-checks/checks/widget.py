"""The checks of the widget with the next arrivals, on the real home screen of Android.

The tool adds the widget as a person does: a long press on the home screen of Android, "Widgets", the name of the app, "Add". Its texts are then in
the list of views like those of a screen of the app. The arrivals come from the fake site.

Never stop the app by force in the middle of a check: from Android 15 this switches its widgets and their alarms off. Use close().
"""
import contextlib
import functools
import http.server
import json
import re
import struct
import subprocess
import threading
import time
import zlib
from collections import Counter

from app import DOWNLOADS, ICON, PACKAGE, SETTINGS, SETTLE, STATIONS, preferences
from closest import turn
from daily import STOP
from device import SCREEN_FILE, Fail, Skip
from fakesite import fake_site, with_site
from look import nodes, restart_home
from pages import cross
from settings import COMMON, MENU_SETTINGS, change, leave_settings, open_settings

SETUP = "ArrivalsWidgetActivity"
WIDGETS = "shared_prefs/arrivals_widget.xml"
TICK = f"{PACKAGE.removesuffix('.main')}.widget.TICK"
SEARCH = "24"  # adb cannot type Cyrillic, and the name of the app is Cyrillic
LANGUAGE = COMMON[1]
BUS, TRAM, METRO, TROLLEY = 1, 2, 3, 4
PIN = "1111"  # only for the lock screen of the emulator, during one check
MESSAGE = "text"  # the view with a message in the place of the arrivals

LINES = ("76", BUS, 4, 16, 31), ("4", TROLLEY, 6, 18), ("11", TROLLEY, 9), ("204", BUS, 12, 25)
SHOWN = [("76", 4), ("4", 6), ("11", 9)]  # as many as the widget has space for when it is new
MIXED = ("76", BUS, 9, 31), ("4", TROLLEY, 5, 18), ("11", TROLLEY, 11), ("204", BUS, 14, 25)  # by number the soonest one is not the first
DASH = "\u2013"  # in the place of the minutes, when a chosen line has no vehicles


# The site

def answer(*lines):
    """The arrivals at one stop, as the site sends them. A line is its number, its type and the minutes."""
    return json.dumps({str(place): {
        "id": place, "name": number, "ext_id": f"M{number[1:]}" if kind == METRO else f"X{number}", "type": kind, "route_name": "А - Б",
        "last_stop": "TB0682", "details": [{"t": minute, "ac": True, "wheelchairs": True, "bikes": False} for minute in minutes]}
        for place, (number, kind, *minutes) in enumerate(lines, 1)})


def serve(site, stop, text):
    (site.folder / "stops").mkdir(exist_ok=True)
    site.write(f"stops/{int(stop):04}.json", text)


DAY = 24 * 3600
BEGAN_AFTER_NOON = time.localtime().tm_hour >= 12


def clock(text):
    """'01:58:42.604' is 7122 seconds. In a run that began before midnight the hours after it are a part of the same day, so 00:10 is 24:10."""
    seconds = sum(int(part) * size for part, size in zip(re.split("[:.]", text), (3600, 60, 1)))
    return seconds + DAY if BEGAN_AFTER_NOON and seconds < DAY / 2 else seconds


def questions(site, stop=STOP):
    """The times (seconds of the day) of all questions for the arrivals at this stop."""
    log = site.folder / "requests.log"
    lines = log.read_text().splitlines() if log.exists() else []
    if any("/trip/getVirtualTable" in line and "stop=" not in line for line in lines):
        raise Skip("the fake site does not write the number of the stop in its log")
    return [clock(line.split()[0]) for line in lines if line.endswith(f"stop={int(stop):04}")]


def requests(site):
    """The kinds of all requests, in their order. A load without cookies asks for them first, and can wait there."""
    return [line.split()[2] for line in (site.folder / "requests.log").read_text().splitlines()]


def loads(site, stop=STOP):
    """The times of the loads. The two tries of one load after an error count as one."""
    times = questions(site, stop)
    return [now for before, now in zip([-60, *times], times) if now - before > 8]


def by_number(rows):
    """The order of the application: buses, trolleybuses, trams, metro, and the numbers in each of them. Lines like N1 are after the others."""
    return sorted(rows, key=lambda row: ((BUS, TROLLEY, TRAM, METRO).index(row[1]), not row[0].isdigit(), int(re.sub(r"\D", "", row[0]))))


# The home screen of Android and the widget on it

def widgets(app):
    """The numbers of the widgets of the app that Android knows."""
    text = app.device.shell("dumpsys appwidget").split("\nWidgets:")[-1].split("\nHosts:")[0]
    return [int(part.split()[0]) for part in text.split("] id=")[1:] if f"{PACKAGE}/" in part]


def to_home(app):
    """Go to the first page of the home screen of Android. This also closes the frame around a new widget."""
    app.leave()
    time.sleep(1)


def close_frame(device):
    """On Android 12, and sometimes on 14, the button Home does not close the frame around a widget. Its views can not be read then."""
    if 31 <= device.api <= 34:
        device.shell("sleep 1; input keyevent KEYCODE_BACK; sleep 0.5")


def free_place(device):
    """A point on the home screen of Android with no widget and no icon near it."""
    found = nodes(device)
    width, height = max((node["box"][2:] for node in found), default=(0, 0))
    small = [node["box"] for node in found if (node["box"][2] - node["box"][0]) * (node["box"][3] - node["box"][1]) < width * height * 0.4
             and (node["id"] or node["text"] or node["name"])]
    for down in (33, 26, 40, 47, 54, 19):
        for right in (86, 50, 14):
            x, y = width * right // 100, height * down // 100
            if not any(box[0] - 40 <= x <= box[2] + 40 and box[1] - 40 <= y <= box[3] + 40 for box in small):
                return x, y
    return None


def launcher_menu(app, item):
    """Press long on a free place of the home screen of Android and choose one line."""
    for _ in range(4):  # in the first minutes Android opens its home screen again by itself, and the menu closes
        app.device.shell("cmd statusbar collapse")
        to_home(app)
        width, height = max((node["box"][2:] for node in nodes(app.device)), default=(0, 0))
        x, y = free_place(app.device) or (width * 86 // 100, height * 33 // 100)
        app.device.shell(f"input swipe {x} {y} {x} {y} 900")
        lines = []

        def is_open():  # on Android 8 it is a row of buttons, and their names can be in capital letters
            lines[:] = [node["box"] for node in nodes(app.device) if node["text"].casefold() == item.casefold()
                        or item == "Widgets" and node["id"] == "widget_button"]
            return lines
        if app.device.wait(is_open, 5):
            return app.device.tap_box(lines[0])
        app.device.screenshot("launcher-no-menu")
        print(f"NOTE  the menu of the home screen did not open, a long press at {x}, {y}", flush=True)
        restart_home(app.device)
        time.sleep(5)
    raise Fail(f"{item!r} is in the menu of the home screen", f"it is not there, the screen is {app.device.screen()}")


def add(app, stop=STOP, line=None, down=None):
    """Add a widget for this stop and this line (its name in the settings of the widget), or for all lines. Return its number.

    Up to Android 14 every next widget goes to the next page of the home screen. With "down", a part of the height, it goes there on the same page.
    More parts are the places for the next tries.
    """
    old = widgets(app)
    if 31 <= app.device.api <= 33:
        # Every check removes the app and installs it again. The home screen of Android 12 then still looks for the files of the
        # removed one and shows "Can't load widget". The check "widget-next-update" shows if an update of the app does the same
        restart_home(app.device)
        time.sleep(5)
    open_setup(app, down)
    choose(app, stop, line)
    new = []

    def look():
        new[:] = [number for number in widgets(app) if number not in old]
        return new
    app.device.wait(look, 15)  # the launcher writes it some moments after the settings are closed
    if len(new) != 1:
        raise Fail("there is one new widget", f"new widgets: {new}, the screen is {app.device.screen()}")
    close_frame(app.device)
    to_home(app)
    return new[0]


def open_setup(app, down=None):
    """Add a widget. Its settings open."""
    device = app.device
    if device.api < 35:  # there is no button "Add"
        return drag_widget(app, down)

    for tries_left in (2, 1, 0):
        began = device.shell("date '+%m-%d %H:%M:%S.000'").strip()
        tap_add(app)
        try:
            return device.wait_screen(SETUP)
        except Fail:
            log = device.shell(f"logcat -d -b system -T '{began}' -s ActivityTaskManager:I")
            if not tries_left or not refused(log):
                raise
            print("NOTE  the home screen refused the new widget before its settings opened, so it is added again", flush=True)


def refused(log):
    """Did the home screen of Android 17 lose a new widget by itself? It starts its own helper for the settings twice, the second one cancels the first, and nobody asks for our screen."""
    starts = [line for line in log.splitlines() if "START u0" in line]
    return sum("ProxyActivityStarter" in line for line in starts) == 2 and not any(name in line for line in starts for name in ("AppWidgetConfigActivityProxy", SETUP))


def search_list(device):
    """Android 17: write in the field for a search of the list. The text is lost when the field does not take keys yet.

    It is written again only when the whole of it is not on the screen, and then the field is made empty first: of "24" sometimes only the "4" comes, and
    a second "24" makes "244" of it. This is the way to the widget, not a part of the check.
    """
    field = []

    def has_field():
        # A widget in the list can also have the name "Search", but it is lower
        field[:] = [node["box"] for node in nodes(device) if node["name"] == "Search" and node["clickable"]]
        return field
    if not device.wait(has_field, 20):
        raise Fail("the list of the widgets has a field for a search", f"the screen is {device.screen()}")
    device.tap_box(min(field, key=lambda box: box[1]))
    for number in range(1, 4):
        if number > 1:
            device.shell("input keyevent KEYCODE_MOVE_END" + " KEYCODE_DEL" * 3 * len(SEARCH))
        device.shell(f"input text {SEARCH}")
        if device.find(text=f".*{SEARCH}.*", limit=8) or number == 3:
            return  # the next tap says it when the application is not in the list
        print(f"NOTE  the list of the widgets lost the text of the search, try {number}", flush=True)


def knows_widget(said):
    """Does Android have the widget in its own list, by "dumpsys appwidget"? The widgets on the home screen are in another part of it."""
    providers = said.split("Providers:", 1)[-1].split("\nWidgets:", 1)[0]
    return re.search(rf"provider ProviderId\{{.*{re.escape(PACKAGE)}/\S*\.ArrivalsWidget\b", providers) is not None


def open_found(app):
    """Android 17: open the list of the widgets, search for the application and return its row.

    Soon after the start of the phone the list can say "No widgets or shortcuts found" for the right text, and it stays so. Then the list is opened
    again. It is a fail when the application is not there three times, so a widget that is really missing is found.
    """
    device = app.device
    for number in range(1, 4):
        launcher_menu(app, "Widgets")
        search_list(device)
        row = device.find(text=".* 24", limit=20)
        if row:
            return row
        said = device.shell("dumpsys appwidget")
        device.screenshot(f"widget-list-empty-{number}")
        (device.out / f"widget-list-empty-{number}.txt").write_text(said)
        print(f"NOTE  the application is not in the list of the widgets, try {number}, Android itself {'knows' if knows_widget(said) else 'does NOT know'} the widget, the screen has {[view['text'] for view in device.views() if view['text']][:6]}", flush=True)
        to_home(app)
    raise Fail("the application is in the list of the widgets", "it was not there three times")


def tap_add(app):
    """Find the widget in the list of the home screen and tap its button "Add"."""
    device = app.device
    if device.api < 37:
        launcher_menu(app, "Widgets")
        device.tap(id="widgets_search_bar_edit_text")
        device.type(SEARCH)
        device.tap(id="app_title", text=".* 24")
        device.tap(id="widget_preview_container")
        device.tap(id="widget_add_button")
    else:  # a new list: the names of the views are other ones, and the button "Add" has none
        device.tap_box(open_found(app))
        device.tap(id="widget_preview")
        device.tap(id="widget_details")  # the button is in the middle of it


def drag_widget(app, down=None):
    """Android 7 to 14: the user finds the widget in the list and drags it to the home screen. Its settings open."""
    old, before = widgets(app), things(app) if app.device.api >= 26 else None
    places = down if isinstance(down, tuple) else (down,) * 3
    for number, place in enumerate(places, 1):  # the list can still move when the finger takes the widget, or a place can have no space
        drag_once(app, place, number)
        if app.device.wait(lambda: app.device.screen() == SETUP, 8):
            return
        taken = [one for one in widgets(app) if one not in old]
        print(f"NOTE  the widget did not come to the home screen, try {number}, place {place or 'the middle'}, "
              f"its number from Android: {taken or 'none'}", flush=True)
        if taken:  # it is there and only its settings are slow. One more drag would add a second one
            break
        if before is not None:
            take_away_others(app, before)
    app.device.wait_screen(SETUP)


def things(app):
    """The names and the boxes of what is on the first page of the home screen, without everything that touches one of our own widgets."""
    to_home(app)
    found = nodes(app.device)
    width, height = max((node["box"][2:] for node in found), default=(0, 0))
    ours = [one[0]["box"] for one in all_views(app)]

    def touches(box, one):
        return box[0] < one[2] and one[0] < box[2] and box[1] < one[3] and one[1] < box[3]
    return [(node["text"] or node["name"] or node["class"], node["box"]) for node in found if (node["text"] or node["name"] or node["clickable"])
            and not any(touches(node["box"], one) for one in ours)
            and node["box"][2] - node["box"][0] > 60 and (node["box"][2] - node["box"][0]) * (node["box"][3] - node["box"][1]) < width * height * 0.4]


def take_away_others(app, before):
    """The finger took another thing from the list and left it on the home screen. Remove it, so its place is free again.

    The home screen moves other things to make place. So a thing is new only when there are more things with its name than before.
    """
    now, new = things(app), []
    for name in {name for name, _ in now}:
        moved = [box for other, box in now if other == name and (name, box) not in before]
        more = sum(other == name for other, _ in now) - sum(other == name for other, _ in before)
        new += moved if more >= len(moved) else []  # some of them were there before, and nobody knows which
    for box in [one for one in new if not any(one != other and inside(one, other) for other in new)]:
        try:
            pull_away(app, lambda place=box: place)
            print(f"NOTE  another thing from the list is removed from the home screen, it was at {box}", flush=True)
        except Fail as failed:  # the next try has another place
            print(f"NOTE  another thing from the list stays on the home screen at {box}: {failed}", flush=True)


def wait_still(device, is_found, preview):
    """The list can still move after a swipe. Then the finger takes another widget and leaves it on the home screen. So look until the place is the same."""
    def is_still():
        before = list(preview)
        return is_found() and before == preview
    if not device.wait(is_still, 20):
        raise Fail("the list of the widgets stands still", f"the widget is at {preview}")


def drag_once(app, down=None, number=1):
    device, others = app.device, len(widgets(app))
    if device.api < 26:
        to_home(app)
        if any(node["id"] == "cling_dismiss_longpress_info" for node in nodes(device)):  # the help of the first start
            device.tap(id="cling_dismiss_longpress_info")
        x, y = free_place(device) or (900, 1300)
        device.shell(f"input swipe {x} {y} {x} {y} 1200")
        device.tap(id="widget_button")
    else:
        launcher_menu(app, "Widgets")
    preview, last, opened = [], [], []

    def is_found():
        found = nodes(device)
        width, height = max((node["box"][2:] for node in found), default=(0, 0))
        if device.api >= 31:  # a list of the applications. A tap on one shows its widgets below it
            title = next((node["box"] for node in found if re.fullmatch(".* 24", node["text"]) and node["id"] == "app_title"), None)
            preview[:] = [node["box"] for node in found if title and node["id"].startswith("widget_preview") and node["box"][1] >= title[1]
                          and node["box"][3] - node["box"][1] > 150][:1]
            last[:] = [width, height]
            # The end of the list can not go higher, so the title is tapped wherever it is. A second tap closes it, so it comes only
            # when three looks after the first one show no widget: Android can lose a tap
            if title and not preview and len(opened) > 3:
                print("NOTE  the tap on the application in the list of widgets did nothing, one more tap", flush=True)
                opened.clear()
            if title and not preview and not opened and title[3] < height * 0.95:
                opened.append(title)
                device.tap_box(title)
                time.sleep(1.5)
            elif not preview and found:
                if opened:
                    opened.append(title)
                device.shell(f"input swipe {width // 2} {height * 7 // 10} {width // 2} {height * 4 // 10} 600; sleep 1")
            return preview
        name = next((node["box"] for node in found if "24" in node["text"] and node["id"] == "widget_name"), None)
        preview[:] = [node["box"] for node in found if name and node["id"] == "widget_preview" and node["box"][0] <= name[0]
                      and node["box"][1] >= name[1] and node["box"][3] - node["box"][1] > 200][:1]
        if not preview and found:
            device.shell(f"input swipe {width // 2} {height * 7 // 10} {width // 2} {height * 3 // 10} 500")
        last[:] = [width, height]
        return preview
    if not device.wait(is_found, 120):
        raise Fail("the widget is in the list of Android", "it is not there")
    for _ in range(5):
        wait_still(device, is_found, preview)
        looked = picture(device)(preview[0])
        device.screenshot(f"widget-list-try-{number}")  # what the finger is going to take
        if same_picture(looked, picture(device)(preview[0])):
            break
        print("NOTE  the list of the widgets moved after the last look, one more look", flush=True)
    (x, y), (width, height) = (preview[0][0] + 100, preview[0][1] + 60), last

    def mouse(right, down, pressed):
        device.run("emu", "event", "mouse", str(right), str(down), "0", str(pressed))
    mouse(x, y, 1)
    time.sleep(1.5)  # a long press
    for _ in range(0 if down else others):  # a page has no place for many widgets, so hold it at the edge until Android shows the next page
        for right, pause in ((width // 2, 0.3), (width - 40, 0.3), (width - 4, number)):  # Android 13 can need more than one second
            mouse(right, height // 2, 1)
            time.sleep(pause)
        x, y = width - 4, height // 2
    end = round(height * (down or 0.5))
    for step in range(1, 11):
        mouse(x + (width // 2 - x) * step // 10, y + (end - y) * step // 10, 1)
        time.sleep(0.1)
    time.sleep(1)
    if down or number > 1:
        device.screenshot(f"widget-drag-{round((down or 0.5) * 100)}-try-{number}")  # where the finger lets it go
    mouse(width // 2, end, 0)


def choose(app, stop=STOP, line=None):
    """Choose a stop and a line in the settings of the widget. "line" can be a list of lines too."""
    device = app.device
    device.tap(id="arrivals_widget_setup_query")
    device.type(int(stop))
    device.tap(id="arrivals_widget_setup_number", text=f"0*{int(stop)}")
    for name in [line] if isinstance(line, str) else line or []:
        device.tap(description=name)
    device.tap(id="arrivals_widget_setup_save")
    app.wait_left()


def all_views(app):
    """The views of every widget on this page of the home screen, without the start of their names. The first one, "background", is the whole widget."""
    found, start = [], "arrivals_widget_"
    screen = nodes(app.device)
    for before, node in zip(screen, screen[1:]):
        if node["id"].startswith(start):
            if before["id"] == "background":
                found.append([before])
            if found:
                found[-1].append({**node, "id": node["id"].removeprefix(start)})
    return found


def views(app):
    """The views of the first widget."""
    return next(iter(all_views(app)), [])


def inside(box, frame):
    return frame[0] <= box[0] and frame[1] <= box[1] and box[2] <= frame[2] and box[3] <= frame[3]


def read(app, found=None):
    """The title, the message, and for every line its number, its minutes and the next vehicles."""
    found = found or views(app)
    first = {node["id"]: node["text"] for node in reversed(found)}
    lines = []
    for item in (node["box"] for node in found if node["id"] == "item"):
        texts = {node["id"]: node["text"] for node in found if inside(node["box"], item)}
        if texts.get("line"):
            shown = texts.get("minutes", "")
            lines.append((texts["line"], int(shown) if shown.isdigit() else shown, re.split(r"\D+", texts.get("later", ""))))
    return {"stop": first.get("station", ""), "message": first.get(MESSAGE, ""), "lines": lines}


def minutes(app):
    return [line[:2] for line in read(app)["lines"]]


def wait_minutes(app, expected, limit=30):
    """Wait until the widget shows these lines with these minutes. A minute less is good too, because the time goes on. Return what it shows."""
    seen = []

    def look():
        seen[:] = minutes(app)
        wanted = [(line, first) for line, _, first, *_ in by_number(LINES)] if expected == SHOWN and len(seen) == 4 else expected  # API 37 has space for all
        return [line for line, _ in seen] == [line for line, _ in wanted] and all(
            now == good or isinstance(now, int) and isinstance(good, int) and 0 <= good - now <= 1 for (_, now), (_, good) in zip(seen, wanted))
    good = app.device.wait(look, limit)
    return good, seen or read(app)["message"] or "nothing"


def expect_minutes(app, expected, step, limit=30):
    good, seen = wait_minutes(app, expected, limit)
    if not good:
        raise Fail(f"the widget shows {expected} {step}", seen)


def refresh(app):
    app.device.tap(id="arrivals_widget_refresh")


def close(app):
    """Android stops the app in the background to get memory. The widget and its alarm stay."""
    app.leave()
    app.stop_in_background()


def install_again(app):
    """The same version again. Android then asks every widget of the app for an update, as it does each 30 minutes."""
    text = app.device.shell(f"pm install -r $(pm path {PACKAGE} | cut -d: -f2)")
    if "Success" not in text:
        raise Fail("the same version is installed again", text[-200:])


def alarms(app):
    """The number of waiting alarms of the widget."""
    waiting = app.device.shell("dumpsys alarm").split("pending alarms:")[-1].split("Past-due")[0]
    return waiting.count(f"tag=*alarm*:{TICK}")


def anrs(app):
    """The times when Android stopped the app because its work in the background took too long. It shows nothing to the user.

    The limit is 10 seconds after a tap on the button of the widget, and 60 seconds for an alarm and an update.
    """
    return [clock(line.split()[1]) for line in app.device.shell("logcat -d -b events -s am_anr").splitlines() if PACKAGE in line]


def deaths(app):
    """Every time when Android stopped the process of the app, with the reason. A stop from this tool is "from pid" or "kill background"."""
    lines = app.device.shell("logcat -d -b events -s am_kill am_crash").splitlines()
    return [line.split(": ", 1)[1] for line in lines if PACKAGE in line and "from pid" not in line and "kill background" not in line]


@contextlib.contextmanager
def offline(device):
    def connected():
        return "CONNECTED" in device.shell("dumpsys connectivity | grep 'NetworkAgentInfo{'")
    # On Android 8 the shell may not change the Wi-Fi ("SecurityException"), and only root may
    root = "su 0 " if device.api < 28 and "uid=0" in device.shell("su 0 id") else ""
    off, on = (f"{root}svc wifi {word}; {root}svc data {word}" for word in ("disable", "enable"))
    device.shell(off)
    try:
        # Android can start the mobile network when the Wi-Fi goes, so say it again
        if not device.wait(lambda: not connected() or device.shell(f"{off}; sleep 2") == "never", 30):
            raise Fail("the emulator has no internet", f"a network is still connected: {device.shell('dumpsys connectivity | grep NetworkAgentInfo{')[:300]}")
        yield
    finally:
        device.shell(on)
        device.wait(connected, 40)
        time.sleep(3)


@contextlib.contextmanager
def on_battery(device):
    """Android delays the alarms of an app only when the phone is not charging, and an emulator always charges."""
    device.shell("dumpsys battery unplug")
    try:
        yield
    finally:
        device.shell("dumpsys battery reset")


@contextlib.contextmanager
def battery_saver(device):
    """The battery saver of the phone. Android allows it only when the phone is not charging."""
    device.shell("settings put global low_power 1")
    try:
        time.sleep(2)
        if device.shell("settings get global low_power").strip() != "1":  # Android puts it back to 0 when it does not start
            raise Skip("the battery saver of the emulator does not start")
        yield
    finally:
        device.shell("settings put global low_power 0")


# The checks

def add_widget(app, site):
    """The user adds the widget for one line of a stop. It shows this line with the arrivals from the site, and asks one time."""
    serve(site, STOP, answer(*LINES))
    add(app, STOP, "Тролейбус 4")
    app.device.wait(lambda: read(app)["lines"], 20)
    seen, asked = read(app), len(questions(site))
    show = "stop {}, lines {}, questions {}".format
    expected = show("ПЛ. ОРЛОВ МОСТ", [("4", 6, ["18"])], 1)
    actual = show(seen["stop"], [(line, now if now != 5 else 6, later if later != ["17"] else ["18"]) for line, now, later in seen["lines"]], asked)
    return actual == expected, expected, actual


def chosen_lines(app):
    """The chosen buttons in the settings of the widget, as a screen reader says them."""
    names = ("Автобус ", "Тролейбус ", "Трамвай ", "Всички линии")
    return [node["name"] or node["text"] for node in nodes(app.device)
            if (node["name"] or node["text"]).startswith(names) and node["checked"]]


def open_again(app, number):
    """Open the settings of a widget that is on the home screen."""
    app.stop_in_background()
    app.device.shell(f"am start -n {PACKAGE}/{PACKAGE.removesuffix('.main')}.widget.{SETUP} --ei appWidgetId {number}")
    app.device.wait_screen(SETUP)
    app.device.find(id="arrivals_widget_setup_save")


def several_lines(app, site):
    """The user chooses two lines of a stop. The widget shows only them, with one question to the site. Its settings show the
    same choice later, also after a rotation, and without the last line all lines are chosen."""
    device, steps = app.device, {}
    serve(site, STOP, answer(*LINES))
    number = add(app, STOP, ["Тролейбус 11", "Тролейбус 4"])
    good, seen = wait_minutes(app, [("4", 6), ("11", 9)])
    steps["the arrivals"] = "right" if good else seen
    steps["questions"] = len(questions(site))
    open_again(app, number)
    steps["chosen later"] = sorted(chosen_lines(app))
    device.tap(description="Тролейбус 4")
    steps["one is removed"] = chosen_lines(app)
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 1)
        turn(device, 0)
        steps["after a rotation"] = chosen_lines(app)
    device.tap(description="Тролейбус 11")
    steps["the last is removed"] = chosen_lines(app)
    device.tap(description="Тролейбус 4")
    device.tap(text="Всички линии")
    steps["all lines"] = chosen_lines(app)
    device.tap(id="arrivals_widget_setup_save")
    app.wait_left()
    to_home(app)
    good, seen = wait_minutes(app, SHOWN)
    steps["all arrivals"] = "right" if good else seen
    expected = {"the arrivals": "right", "questions": 1, "chosen later": ["Тролейбус 11", "Тролейбус 4"], "one is removed": ["Тролейбус 11"],
                "after a rotation": ["Тролейбус 11"], "the last is removed": ["Всички линии"], "all lines": ["Всички линии"], "all arrivals": "right"}
    return steps == expected, expected, steps


ORDERS = {"by number": "arrivals_widget_setup_by_number", "by time": "arrivals_widget_setup_by_time"}


def orders(app):
    """The chosen order in the settings of the widget. On a small screen the buttons are lower, so the list is moved until both are there."""
    device = app.device
    for _ in range(5):
        found = {node["id"]: node["checked"] for node in nodes(device)}
        if all(name in found for name in ORDERS.values()):
            return [name for name, view in ORDERS.items() if found[view]]
        width, height = max((node["box"][2:] for node in nodes(device)), default=(1080, 1920))
        device.shell(f"input swipe {width // 2} {height * 6 // 10} {width // 2} {height * 4 // 10} 500; sleep 1")
    raise Fail("the settings of the widget have the two orders", f"the screen has {sorted(name for name in found if name)}")


def set_order(app, number, name):
    """Choose the order in the settings and save it. Return what was chosen before."""
    open_again(app, number)
    before = orders(app)
    app.device.tap(id=ORDERS[name])
    app.device.tap(id="arrivals_widget_setup_save")
    app.wait_left()
    to_home(app)
    return before


def cells(app):
    """For every line: its number, if its field has another colour than most of them, if it has the green dot, and if a screen reader says that it is the soonest."""
    found = views(app)
    crop, seen = picture(app.device), []
    for item in (node for node in found if node["id"] == "item"):
        inner = {node["id"]: node for node in found if inside(node["box"], item["box"])}
        if inner.get("line", {}).get("text"):
            pixels = Counter(bytes(row[at:at + 3]) for row in crop(inner["minutes"]["box"]) for at in range(0, len(row), 4))
            seen.append((inner["line"]["text"], pixels.most_common(1)[0][0], "live_dot" in inner, item["name"].endswith("идва най-скоро")))
    ground = Counter(colour for _, colour, *_ in seen).most_common(1)[0][0] if seen else None
    return [(line, colour != ground, *rest) for line, colour, *rest in seen]


def expect_order(app, rows, is_by_time, is_live, step):
    """The widget has the lines that come first, in this order, and the soonest one is marked: with a colour, with the dot of "На живо" and in words."""
    expected, seen = [], []

    def is_right():
        shown = minutes(app)
        first = sorted(rows, key=lambda row: row[2])[:len(shown)]
        drawn = first if is_by_time else by_number(first)
        expected[:] = [(line, *[line == first[0][0]] * 2, line == first[0][0] and is_live) for line, *_ in drawn]
        # The time goes on between the load and this look, for all lines
        near = len(shown) == len(drawn) >= 3 and all(isinstance(now, int) and 0 <= row[2] - now <= 3 for (_, now), row in zip(shown, drawn))
        seen[:] = [(line, colour, words, dot) for line, colour, dot, words in cells(app)]
        return near and seen == expected
    if not app.device.wait(is_right, 40):
        raise Fail(f"(line, has a colour, is said to be the soonest, has the dot) {step}: {expected}", f"{seen}, the minutes {minutes(app)}")


def order(app, site):
    """The user chooses the order of the lines in the settings of the widget: by number, as in a new widget, or by the time in which they come. The soonest one
    is marked in both. The choice stays after a rotation, for the next arrivals and in the settings, and it needs no question to the site."""
    device, steps = app.device, {}
    serve(site, STOP, answer(*MIXED))
    number = add(app)
    expect_order(app, MIXED, False, False, "when it is new")
    open_again(app, number)
    steps["a new widget"] = orders(app)
    device.tap(id=ORDERS["by time"])
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 1)
        turn(device, 0)
        steps["after a rotation"] = orders(app)
    asked = len(questions(site))
    device.tap(id="arrivals_widget_setup_save")
    app.wait_left()
    to_home(app)
    expect_order(app, MIXED, True, False, "by time")
    device.screenshot("widget-order-by-time")
    steps["new questions"] = len(questions(site)) - asked
    device.tap(id="arrivals_widget_live")  # it also loads new arrivals
    expect_order(app, MIXED, True, True, "by time, live")
    steps["later"] = set_order(app, number, "by number")
    expect_order(app, MIXED, False, True, "by number, live")
    device.screenshot("widget-order-by-number")
    other = ("76", BUS, 9, 31), ("4", TROLLEY, 12, 18), ("11", TROLLEY, 3), ("204", BUS, 14, 25)
    serve(site, STOP, answer(*other))
    time.sleep(6)  # younger arrivals are not loaded again
    refresh(app)
    expect_order(app, other, False, True, "when another line is the soonest")
    expected = {"a new widget": ["by number"], "after a rotation": ["by time"], "new questions": 0, "later": ["by time"]}
    return steps == expected, f"both orders, the soonest line is marked in each, and the settings: {expected}", steps


def dash(app, site):
    """A chosen line without vehicles keeps its place, with a dash, until it has one again. By time only the lines with vehicles are there, and without
    any vehicles there is only the message."""
    steps, chosen = {}, [row for row in MIXED if row[0] != "204"]

    def load(rows):
        serve(site, STOP, answer(*rows))
        time.sleep(6)  # younger arrivals are not loaded again
        refresh(app)

    def missing():
        """What a screen reader says for the lines with a dash, and the texts that are cut."""
        found = views(app)
        return [node["name"] for node in found if node["id"] == "item" and "няма превозни средства" in node["name"].lower()], cut(app, "widget-dash-judged", found)
    serve(site, STOP, answer(*MIXED))
    number = add(app, STOP, ["Автобус 76", "Тролейбус 4", "Тролейбус 11"])
    expect_minutes(app, [("76", 9), ("4", 5), ("11", 11)], "when it is new")
    load(chosen[1:])
    expect_minutes(app, [("76", DASH), ("4", 5), ("11", 11)], "when 76 has no vehicles")
    app.device.screenshot("widget-dash")
    steps["76 has no vehicles"] = missing()
    load([])
    app.device.wait(lambda: read(app)["message"], 20)
    steps["no vehicles"] = bool(read(app)["message"]), minutes(app)
    load(chosen)
    expect_minutes(app, [("76", 9), ("4", 5), ("11", 11)], "when 76 has a vehicle again")
    steps["76 has a vehicle"] = missing()
    set_order(app, number, "by time")
    load(chosen[1:])
    expect_minutes(app, [("4", 5), ("11", 11)], "by time, when 76 has no vehicles")
    expected = {"76 has no vehicles": (["Автобус 76: Няма превозни средства"], []), "no vehicles": (True, []), "76 has a vehicle": ([], [])}
    return steps == expected, f"a dash for 76, and (what is said for a dash, cut texts) {expected}", steps


RING = 0.6  # dp around the green dot that stay free, as in LiveDotTest of the app


def touched(device, crop, dot):
    """The pixels in a ring around the green dot that have another colour than most of it. A digit or the edge of the field is such a colour."""
    density = int(re.findall(r"\d+", device.shell("wm density"))[-1]) / 160
    around = int(RING * density + 2)
    box = [dot[0] - around, dot[1] - around, dot[2] + around, dot[3] + around]
    rows = crop(box)
    middle, radius = (dot[2] - dot[0]) / 2 + around, (dot[2] - dot[0]) / 2
    # The edge of the dot itself is mixed with the colour under it, so the ring begins a pixel after it
    ring = [bytes(row[x * 4:x * 4 + 3]) for y, row in enumerate(rows) for x in range(len(row) // 4)
            if radius + 1 <= ((x + 0.5 - middle) ** 2 + (y + 0.5 - middle) ** 2) ** 0.5 <= radius + RING * density]
    ground = Counter(ring).most_common(1)[0][0]
    return sum(max(abs(one - two) for one, two in zip(pixel, ground)) > 24 for pixel in ring)


def live_dot(app, site):
    """The green dot of "На живо" touches no digit and no edge: with one, two and three digits, in small and large widgets, and with the largest font."""
    device, seen, now = app.device, {}, first_size(app)
    serve(site, STOP, answer(("4", TROLLEY, 6)))
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    time.sleep(6)
    device.tap(id="arrivals_widget_live")
    with device.kept("system font_scale"):
        for later in (6, 15, 115):
            for name in ("largest", "wide", "smallest"):
                device.shell("settings put system font_scale 1.0; sleep 2")
                if not device.wait(lambda: views(app), 20):  # Android 8 starts the home screen again for another font
                    raise Fail("the widget is there after the change of the font", device.screen())
                resize(app, views(app)[0]["box"], now, SIZES[name])
                now = SIZES[name]
                if name == "largest":  # the smallest widget has no arrow for new arrivals
                    serve(site, STOP, answer(("4", TROLLEY, later)))
                    time.sleep(6)  # younger arrivals are not loaded again
                    refresh(app)
                for font in ("1.0", "2.0"):
                    device.shell(f"settings put system font_scale {font}; sleep 3")
                    case = f"{name}, font {font}, {later} minutes"
                    if not device.wait(lambda: any(isinstance(shown, int) and 0 <= later - shown <= 2 for _, shown in minutes(app)), 20):
                        raise Fail(f"the minutes: {case}", minutes(app))
                    name_of_picture = "widget-live-dot-" + re.sub(r"\W+", "-", case)
                    found, raw = one_moment(app, name_of_picture)
                    dot = next((node["box"] for node in found if node["id"] == "live_dot"), None)
                    seen[case] = touched(device, cut_out(raw), dot) if dot else "no dot"
                    if seen[case]:
                        save_picture(device.out / f"{name_of_picture}.png", raw)
    bad = {case: pixels for case, pixels in seen.items() if pixels}
    return len(seen) == 18 and not bad, "18 pictures, and nothing touches the dot", f"{len(seen)} pictures, pixels next to the dot: {bad}"


def choose_later(app, site):
    """The home screen of Android comes from a backup, and the data of the widget does not. It says "choose a stop", and a tap opens its settings."""
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    close(app)
    app.write(WIDGETS, preferences(""))
    install_again(app)
    app.device.wait(lambda: read(app)["message"] == "Изберете спирка", 15)
    message = read(app)["message"]
    app.device.tap(id="arrivals_widget_text")
    opened = app.device.wait(lambda: app.device.screen() == SETUP, 10)
    good, seen = False, f"the screen {app.device.screen()} opens"
    if opened:
        choose(app)
        to_home(app)
        good, seen = wait_minutes(app, SHOWN)
    show = "the text {!r}, the settings open {}, then the arrivals {}".format
    return message == "Изберете спирка" and opened and good, show("Изберете спирка", True, SHOWN), show(message, opened, seen)


def refresh_button(app, site):
    """The button loads new arrivals. Five quick taps make one load, and a tap after that works again. A tap a little beside the arrow, or on the edge of
    the widget over the two buttons, is for them too and does not open the app."""
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    time.sleep(6)
    asked = len(questions(site))
    serve(site, STOP, answer(("84", BUS, 3), ("5", TROLLEY, 7)))
    box = app.device.find(id="arrivals_widget_refresh")
    app.device.shell("; ".join(["input tap {} {}".format((box[0] + box[2]) // 2, (box[1] + box[3]) // 2)] * 5))
    good, seen = wait_minutes(app, [("84", 3), ("5", 7)])
    time.sleep(3)
    quick = len(questions(site)) - asked
    time.sleep(4)
    serve(site, STOP, answer(("213", BUS, 8)))
    refresh(app)
    again, last = wait_minutes(app, [("213", 8)])
    edge = {}
    for name in ("right of the arrow", "over the arrow", "over the live button"):
        time.sleep(4)
        frame = views(app)[0]["box"]
        box = app.device.find(id="arrivals_widget_live" if "live" in name else "arrivals_widget_refresh")
        asked, before = len(questions(site)), live(app)
        # 1dp is 2 to 4 pixels. The corners of the widget are round, so the tap on the side is at the middle of the arrow
        x, y = (frame[2] - 4, (box[1] + box[3]) // 2) if "right" in name else ((box[0] + box[2]) // 2, frame[1] + 2)
        app.device.shell(f"input tap {x} {y}")
        app.device.wait(lambda: len(questions(site)) > asked, 15)
        time.sleep(3)
        edge[name] = "the app" if PACKAGE in app.device.focus() else "a load" if len(questions(site)) > asked and live(app) == before \
            else "another mode" if live(app) != before else "nothing"
        app.device.shell("input keyevent KEYCODE_HOME")
    edges = {"right of the arrow": "a load", "over the arrow": "a load", "over the live button": "another mode"}
    show = "new arrivals {}, loads after 5 quick taps {}, after one more tap {}, taps on the edge {}".format
    return good and again and quick == 1 and edge == edges, show([("84", 3), ("5", 7)], 1, [("213", 8)], edges), show(seen, quick, last, edge)


def countdown(app, site):
    """Without internet the minutes go down by one each minute, and they are never more than a minute behind."""
    first = 9
    serve(site, STOP, answer(("76", BUS, first)))
    add(app)
    expect_minutes(app, [("76", first)], "when it is new")
    app.device.wait(lambda: app.read(WIDGETS), 5)
    comes = int(re.search(r'"time":(\d+)', app.read(WIDGETS).decode().replace("&quot;", '"'))[1]) / 1000
    clock = time.time() - float(app.device.shell("echo $EPOCHREALTIME"))  # the command date of Android 7 has no parts of a second
    changes, behind = [], []
    with on_battery(app.device), offline(app.device):
        end = time.time() + 230
        while time.time() < end and len(changes) < 4:
            seen, now = minutes(app), time.time() - clock
            if not seen or not isinstance(seen[0][1], int):
                raise Fail("the widget shows minutes without internet", read(app))
            if not changes or changes[-1][1] != seen[0][1]:
                changes.append((now, seen[0][1]))
            behind.append(seen[0][1] - max(0, -int((now - comes) // 60)))
            time.sleep(1)
    shown = [number for _, number in changes]
    down = [before - after for before, after in zip(shown, shown[1:])]
    times = [round(after[0] - before[0]) for before, after in zip(changes, changes[1:])]
    show = "the minutes go down {} times in 230 seconds, by {}, and are behind by at most {} minute".format
    return (len(down) == 3 and set(down) == {1} and 0 <= min(behind) and max(behind) <= 1, show(3, [1], 1),
            f"{show(len(down), sorted(set(down)), max(behind))} (shown {shown}, seconds between two changes {times})")


def network(app, site):
    """No internet, and a site that never answers or is very slow: a message, no crash, not stopped by Android, and the next tap works.

    The site that never answers is tried with a closed app and with one that was open a moment before the tap.
    """
    device, seen, times, again = app.device, {}, {}, {}
    device.shell("logcat -b events -c")
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")

    def failed(name, part, limit):
        """Tap the button and wait for the message. Then the internet and the site are good again."""
        time.sleep(6)
        before = len(anrs(app))
        began, tapped = time.time(), clock(device.shell("date +%T"))
        refresh(app)
        shown = device.wait(lambda: part in read(app)["message"], limit)
        seen[name], times[name] = "the message" if shown else f"no message in {limit} seconds, but {read(app)}", round(time.time() - began)
        if not shown:
            device.screenshot(f"widget-network-{name.replace(' ', '-')}")
        time.sleep(0 if name == "no internet" else max(0, 65 - (time.time() - began)))
        if len(anrs(app)) > before:
            seen[name] += f", and Android stopped the app after {anrs(app)[before] - tapped} seconds"

    def tap_again(name):
        """The site still does not answer. One more tap asks it again and ends with the message again."""
        asked = len(requests(site))
        refresh(app)
        time.sleep(50)
        now = read(app)["message"]
        again[name] = requests(site)[asked:]
        seen[name] += (", then a new request" if again[name] else ", then no new request") + (
            " and the message" if "не отговаря" in now else f" and {read(app)}")

    def recovers(name):
        time.sleep(6)
        refresh(app)
        good, now = wait_minutes(app, SHOWN)
        seen[name] += ", then the arrivals" if good else f", then {now}"

    def open_before():
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        time.sleep(SETTLE)
        to_home(app)
    with offline(device):
        failed("no internet", "нтернет", 20)
    recovers("no internet")
    for name, prepare in (("no answer when the app is closed", lambda: close(app)), ("no answer when the app was open", open_before)):
        prepare()
        site.write("mode", "hang")
        failed(name, "не отговаря", 60)
        tap_again(name)
        site.write("mode", "good")
        recovers(name)
    serve(site, STOP, "error")
    site.write("slow", "13")  # the app waits up to 15 seconds for each part of an answer
    failed("a very slow site", "не отговаря", 60)
    site.write("slow", "0")
    serve(site, STOP, answer(*LINES))
    recovers("a very slow site")
    expected = {name: f"the message{', then a new request and the message' if name.startswith('no answer') else ''}, then the arrivals" for name in seen}
    stopped = anrs(app), deaths(app)
    return (seen == expected and stopped == ([], []), f"{expected}, the app is stopped by Android: ([], [])",
            f"{seen}, the app is stopped by Android: {stopped} (seconds until the message: {times}, requests after one more tap: {again})")


def network_two(app, site):
    """The user taps the buttons of two widgets one right after the other. The site never answers, or it is very slow. The second load waits for
    the first one. Both widgets show a message, and the next taps work."""
    device, seen, times, second = app.device, {}, {}, "682"
    device.shell("logcat -b events -c")

    def good_site():
        site.write("mode", "good")
        site.write("slow", "0")
        serve(site, STOP, answer(*LINES))
        serve(site, second, answer(("11", BUS, 45)))

    def very_slow_site():
        site.write("slow", "13")
        for stop in (STOP, second):
            serve(site, stop, "error")
    good_site()
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    resize(app, views(app)[0]["box"], first_size(app), (3, 1))  # so the second one has space on the same page
    add(app, second, down=(0.68, 0.35, 0.5))  # on Android 14 the first place does not take it

    def both():
        return [read(app, found) for found in all_views(app)]

    def arrivals():
        return [bool(one["lines"]) for one in both()] == [True, True]

    def tap_both():
        time.sleep(6)
        boxes = [node["box"] for found in all_views(app) for node in found if node["id"] == "refresh"]
        device.shell("; ".join(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}" for box in boxes))
    if not device.wait(arrivals, 30):
        raise Fail("two widgets with arrivals on the first page", f"{both()}, Android has the widgets {widgets(app)}")
    for name, broken_site in (("no answer", lambda: site.write("mode", "hang")), ("very slow", very_slow_site)):
        broken_site()
        tap_both()
        began, times[name] = time.time(), {}

        def messages():
            for one in both():
                if "не отговаря" in one["message"]:
                    times[name].setdefault(one["stop"], round(time.time() - began))
            return len(times[name]) == 2
        seen[name] = "two messages" if device.wait(messages, 110) else f"after 110 seconds {both()}"
        time.sleep(max(0, 70 - (time.time() - began)))  # also a late stop by Android
        good_site()
        tap_both()
        seen[name] += ", then the arrivals" if device.wait(arrivals, 40) else f", then {both()}"
    expected, stopped = dict.fromkeys(seen, "two messages, then the arrivals"), (anrs(app), deaths(app))
    return (seen == expected and stopped == ([], []), f"{expected}, the app is stopped by Android: ([], [])",
            f"{seen}, the app is stopped by Android: {stopped} (seconds until the messages: {times})")


def network_alone(app, site):
    """The site is very slow while the widget loads by itself. A message comes at the limit of 45 seconds, before Android stops the app after 60,
    and the next refresh works."""
    device = app.device
    device.shell("logcat -b events -c")
    serve(site, STOP, "error")
    site.write("slow", "4.5")  # one part for the cookies and two for the arrivals: the first try fails after 14 seconds, so the app tries again
    add(app)
    if not device.wait(lambda: questions(site), 30):
        raise Fail("a question for the arrivals", "none")
    began = time.time() - 4.5
    time.sleep(6.5)
    site.write("slow", "14")  # the second try needs 42 seconds more, so 56 together
    shown = device.wait(lambda: "не отговаря" in read(app)["message"], 60)
    after = round(time.time() - began)
    time.sleep(max(0, 70 - after))
    stopped = len(anrs(app))
    site.write("slow", "0")
    serve(site, STOP, answer(*LINES))
    refresh(app)
    good, seen = wait_minutes(app, SHOWN)
    show = "a message after {} seconds, stopped by Android {} times, then {}".format
    return shown and 40 <= after <= 50 and not stopped and good, show("40 to 50", 0, SHOWN), show(after if shown else f"more than {after}", stopped, seen)


# How often it loads. A line can be chosen only at a stop with more than one. name: (stop, line, arrivals, shortest and longest time between two
# loads). Android may add 75 percent to the time of an alarm, so the app asks for it earlier, and what is left is short
LATE = 10
NAME = "ПЛ. ОРЛОВ МОСТ"  # the stop with the number STOP
PACE_OFF = {  # without "На живо"
    "after an error": ("2000", None, "error", (120, 140), (300, 320)),
    "no vehicles": ("4", None, "[]", (300, 300)),
    "all lines, far": ("682", None, answer(("11", BUS, 45)), (180, 180)),
    "all lines, soon": ("11", None, answer(("1", TRAM, 2), ("6", TRAM, 9)), (180, 180)),
    "one line, near": (STOP, "Тролейбус 4", answer(("4", TROLLEY, 6)), (180, 180)),
}
PACE = {  # with "На живо"
    # The new widget has its first error before the tap, and the load of the tap is the second one, so the short wait is over
    "after an error": ("2000", None, "error", (300, 320)),
    "no vehicles": ("4", None, "[]", (300, 300)),
    "all lines, far": ("682", None, answer(("11", BUS, 45)), (90, 90)),
    "all lines, soon": ("11", None, answer(("1", TRAM, 2), ("6", TRAM, 9)), (40, 40)),
    "one line, far": ("10", "Трамвай 1", answer(("1", TRAM, 45)), (90, 90)),
    "one line, near": (STOP, "Тролейбус 4", answer(("4", TROLLEY, 6)), (60, 60)),
    "one line, soon": ("8", "Автобус 213", answer(("213", BUS, 2)), (30, 30)),
}


LIVE = {"off": r"На живо, изключено\. ", "on": r"На живо, включено до (\d\d:\d\d)\. "}


def live(app, found=None):
    """Is "На живо" on? Return the time when it ends, "off", or "no sign"."""
    said = next((node["name"] for node in found or views(app) if node["id"] == "live"), "")
    on = re.match(LIVE["on"], said)
    return on[1] if on else "off" if re.match(LIVE["off"], said) else "no sign"


def find_widget(app, stop):
    """The views of the widget for this stop. It may be on any page of the home screen, so all pages are looked at from the first one. The
    number of a stop is hidden next to a long name, so the widget is found by its name. Two stops can have one name, then the number is seen."""
    name = app.query(app.bundled, f"select STAT_NAME from SOF_STAT where STAT_NUMBER = {int(stop)}")[0][0].removesuffix(" - ПО ЖЕЛАНИЕ")
    app.device.shell("input keyevent KEYCODE_HOME; sleep 2")
    for _ in range(9):
        for found in all_views(app):
            numbers = [node["text"] for node in found if node["id"] == "station_number" and node["text"]]
            if any(node["id"] == "station" and node["text"] == name for node in found) and numbers in ([], [f"{int(stop):04}"]):
                return found
        app.device.shell("input swipe 900 1500 150 1500 250; sleep 1")
    raise Fail(f"the widget of stop {stop} is on the home screen", app.device.screen())


def turn_on(app, stop):
    """Tap the sign "На живо" of the widget for this stop."""
    found = find_widget(app, stop)
    if live(app, found) != "off":
        raise Fail(f"the live mode of stop {stop} is off before the tap", live(app, found))
    app.device.tap_box(next(node["box"] for node in found if node["id"] == "live"))


def is_loaded(app, number):
    """Has the first load of this widget ended, with arrivals or with an error?"""
    saved = re.search(rf'name="{number}">([^<]*)', app.read(WIDGETS).decode())
    checked = re.search(r'"checkedAt":(\d+)', saved[1].replace("&quot;", '"')) if saved else None
    return checked is not None and int(checked[1]) > 0


def pace_of(kinds, is_live):
    def check(app, site):
        """The screen is on and the phone is not locked. The seconds between two loads of many widgets at the same time."""
        device, first = app.device, {}
        for stop, _, text, *_ in kinds.values():
            serve(site, stop, text)
        for stop, line, *_ in kinds.values():
            number = add(app, stop, line)
            first[stop] = 0
            if is_live:
                device.wait(lambda: is_loaded(app, number), 60)  # a tap during the first load waits for that load and asks for nothing new
                time.sleep(6)  # younger arrivals are not loaded again by the tap
                known, asked = len(loads(site, stop)), len(questions(site, stop))
                turn_on(app, stop)
                tapped = clock(time.strftime("%H:%M:%S"))
                if not device.wait(lambda: len(loads(site, stop)) > known, 10):
                    raise Fail(f"a load when the live mode of stop {stop} is turned on",
                               f"no load in 10 seconds, live: {live(app, find_widget(app, stop))}, new questions: {len(questions(site, stop)) - asked}, "
                               f"seconds from all questions to the tap: {[round(tapped - at) for at in questions(site, stop)]}")
                first[stop] = known
                to_home(app)
        limit = sum(longest + LATE for _, longest in kinds["after an error"][3:])
        with on_battery(device):
            device.wait(lambda: all(len(loads(site, stop)) - first[stop] > len(limits) for stop, _, _, *limits in kinds.values()), limit)
        return judge_pace(kinds, {stop: loads(site, stop)[first[stop]:] for stop in first})
    return check


def judge_pace(kinds, seen_loads):
    good, seen, expected = True, {}, {}
    for name, (stop, _, _, *limits) in kinds.items():
        times = seen_loads[stop]
        seen[name] = [after - before for before, after in zip(times, times[1:])]
        expected[name] = " then ".join(f"{shortest} to {longest + LATE}" for shortest, longest in limits)
        limits += limits[-1:] * (len(seen[name]) - len(limits))
        good &= len(seen[name]) == len(limits) and all(low - 2 <= now <= high + LATE for now, (low, high) in zip(seen[name], limits))
    return good, f"seconds between two loads: {expected}", seen


def on_until(device, minutes_left):
    """The hour and the minute when "На живо" ends, by the clock of the phone. Two answers, because the minute can change while the check looks."""
    now = clock(device.shell("date +%T"))
    return [time.strftime("%H:%M", time.gmtime(now + minutes_left * 60 + more)) for more in (-12, 0)]


def moved_views(before, found):
    """The views with the same text that are at another place now, with both places. The hour next to the sign can be some pixels wider or
    narrower than the one before it ("20:11" and "20:48"), and what is left of it moves by exactly that much. This is no fault."""
    hours = [next((node["box"][0] for node in views if node["id"] == "refresh"), 0) for views in (before, found)]
    wider = hours[1] - hours[0] if abs(hours[1] - hours[0]) <= 15 else 0

    def is_same(one, two):
        return all(new - old in (0, wider) for old, new in zip(one[::2], two[::2])) and one[1::2] == two[1::2]
    moved = {}
    for node in found:
        places = [old["box"] for old in before if (old["id"], old["text"]) == (node["id"], node["text"])]
        if places and node["id"] not in ("live_words", "live_row") and not any(is_same(place, node["box"]) for place in places):
            moved[node["id"]] = f"{places[0]} to {node['box']}"
    return moved


def live_mode(app, site):
    """A tap on the sign turns "На живо" on: new arrivals at once and then each minute, until a tap or until the end of the hour. The name of the
    stop stays in its place all the time.

    The hour is not waited here: its end is moved in the saved data of the widget. "live-hour" waits for a real one.
    """
    device, steps = app.device, {}
    serve(site, STOP, PACE["one line, near"][2])
    number = add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    before = views(app)

    def head_text():
        return next((node["text"] for node in views(app) if node["id"] == "station"), "nothing")
    steps["when it is new"] = live(app, before), any(node["id"] == "live_dot" for node in before)
    time.sleep(6)

    def tap(name, is_on):
        known = len(loads(site))
        device.tap(id="arrivals_widget_live")
        heads, began = set(), time.time()
        while time.time() - began < 6:
            heads.add(head_text())
        loaded = device.wait(lambda: len(loads(site)) > known, 8)
        found, end = views(app), on_until(device, 60)
        now = live(app, found)
        steps[name] = "on" if now in end else now, any(node["id"] == "live_dot" for node in found), "a load" if loaded else "no load"
        moved = moved_views(before, found)
        if moved:
            steps[f"moved: {name}"] = moved
        steps[f"the head: {name}"] = sorted(heads | {head_text()})
        return loads(site)[-1]

    with on_battery(device):
        last = tap("turned on", True)
        device.wait(lambda: loads(site)[-1] > last, 60 + LATE)
        steps["the next load"] = "in a minute" if 58 <= loads(site)[-1] - last <= 60 + LATE else f"after {loads(site)[-1] - last:.0f} seconds"
        time.sleep(1)
        last = tap("turned off", False)
        time.sleep(75)
        steps["75 seconds later"] = "no load" if loads(site)[-1] == last else "a load"
        last = tap("turned on again", True)
        close(app)
        path = f"{WIDGETS}"
        # The next alarm is planned with the old end: after 30 seconds, and Android may add 75 percent. So the new end is after it
        end = round((float(device.shell("cat /proc/uptime").split()[0]) + 70) * 1000)
        data, changed = re.subn(rf'(name="live_end_{number}" value=")\d+', rf"\g<1>{end}", app.read(path).decode())
        if changed != 1:
            raise Fail("the end of the hour is saved", "it is not in the data of the widget")
        app.write(path, data.encode())
        off = device.wait(lambda: live(app) == "off", 100)
        late = float(device.shell("cat /proc/uptime").split()[0]) - end / 1000
        steps["the end of the hour"] = "off" if off and late < LATE else f"{live(app)}, {late:.0f} seconds after the end"
        last = loads(site)[-1]
        time.sleep(75)
        steps["75 seconds after the end"] = "no load" if loads(site)[-1] == last else "a load"
    expected = {"when it is new": ("off", False), "the head: turned on": [NAME], "the head: turned off": [NAME],
                "the head: turned on again": [NAME], "turned on": ("on", True, "a load"), "the next load": "in a minute", "turned off": ("off", False, "no load"),
                "75 seconds later": "no load", "turned on again": ("on", True, "a load"), "the end of the hour": "off", "75 seconds after the end": "no load"}
    return steps == expected, expected, steps


EVERY = 10  # minutes between two vehicles


def live_hour(app, site):
    """One hour with the screen on: a widget with "На живо" and the same widget without it. A vehicle comes each 10 minutes. The number of loads of both.

    After the hour the sign is off, and the first widget loads as the second one.
    """
    device, stops = app.device, {STOP: "Тролейбус 4", "1698": "Тролейбус 4"}
    start = time.time() - 240

    def play():
        left = EVERY - (time.time() - start) / 60 % EVERY
        for stop in stops:
            serve(site, stop, answer(("4", TROLLEY, *(int(left + more * EVERY) for more in range(4)))))
    play()
    for stop, line in stops.items():
        add(app, stop, line)
    time.sleep(6)
    turn_on(app, STOP)
    to_home(app)
    began, end = clock(time.strftime("%H:%M:%S")), time.time() + 3600
    with on_battery(device):
        while time.time() < end + 420:
            play()
            time.sleep(15)
    counted = {stop: sum(0 <= now - began <= 3600 for now in loads(site, stop)) for stop in stops}
    later = [now for now in loads(site) if now - began > 3600]
    gaps = [round(after - before) for before, after in zip(later, later[1:])]
    sign = live(app, find_widget(app, STOP))
    good = 18 <= counted["1698"] <= 21 and 40 <= counted[STOP] <= 90 and sign == "off" and all(gap >= 178 for gap in gaps)
    return good, "loads in one hour: 18 to 21 off, 40 to 90 on, then off with at least 180 seconds between two loads", \
        f"loads in one hour: {counted['1698']} off, {counted[STOP]} on, then {sign}, seconds between the loads after it: {gaps}"


# Android 8 to 10 say only what the lock screen itself told them ("showing=true"), the others have a line of their own
def locked_line(device):
    return r"^ *showing=true" if 26 <= device.api < 30 else "(isKeyguardShowing|mShowingLockscreen)=true"


def is_locked(device):
    return re.search(locked_line(device), device.shell("dumpsys window"), re.MULTILINE) is not None


@contextlib.contextmanager
def lock_screen(device):
    """A lock screen with a PIN. The emulator has none, and one without a PIN is not always there."""
    said = device.shell(f"locksettings set-pin {PIN}")
    if device.api < 26 and re.search("not found|unknown|usage", said, re.IGNORECASE):
        raise Skip(f"API {device.api} has no command for a lock screen with a PIN: {said[:100]}")
    try:
        yield
    finally:
        unlock_screen(device)
        device.shell(f"locksettings clear --old {PIN}")
        if is_locked(device):
            raise Fail("the emulator has no lock screen at the end", "it is still locked")


def pin_again(device, number):
    """The phone is still locked after the PIN. Close the page for it: Android 14 takes no new number there after a wrong one."""
    print(f"NOTE  the phone did not take the PIN, try {number}", flush=True)
    device.shell("input keyevent KEYCODE_BACK; sleep 1")


def unlock_screen(device):
    for number in range(1, 4):
        if not is_locked(device):
            return
        device.shell(f"input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; sleep 1; input text {PIN}; input keyevent KEYCODE_ENTER")
        if device.wait(lambda: not is_locked(device), 10):
            return
        pin_again(device, number)


LATE, SLOW_APP = 10, 1  # seconds from the unlock to the new arrivals, and the part of the app in them


def parts_of_load(text, unlocked):
    """The seconds from the unlock to the new arrivals in the file of the app, in parts, from a file of "packets". None when it has no packets or no load.

    "before" is from the unlock to the start of the load: Android wakes the app, and a stopped one waits for the alarm. "network" is from each question to
    the last byte of its answer, in the phone, so the site is in it too. "app" is all the rest between the start of the load and the saved arrivals.
    """
    clocks = re.match(r"computer ([0-9.]+), phone ([0-9.]+)", text)
    found = re.search(r'"?checkedAt&quot;:(\d+)|"checkedAt":(\d+)', text), re.search(r'"?updatedAt&quot;:(\d+)|"updatedAt":(\d+)', text)
    lines = re.findall(r"^(\d+\.\d+) .*?IP (\S+) > (\S+): Flags \[([A-Z.]+)\].* length (\d+)", text, re.M)
    if not (clocks and all(found) and lines):
        return None
    saved, started = (int(one[1] or one[2]) / 1000 for one in found)
    unlocked += float(clocks[2]) - float(clocks[1])
    waits, asked = [], {}
    for at, source, target, flags, length in lines:
        at, out = float(at), target.startswith("10.0.2.2.")
        phone = source if out else target
        if not started - 0.1 <= at <= saved + 0.1:
            continue
        if out and ("S" in flags or int(length)):
            asked.setdefault(phone, at)
        elif not out and ("S" in flags or int(length)):
            if phone in asked:
                waits.append([asked.pop(phone), at])
            elif waits:
                waits[-1][1] = at  # the next part of the same answer
    if not waits:
        return None
    network, last = 0, 0
    for begin, end in sorted(waits):
        network += max(0, end - max(begin, last))
        last = max(last, end)
    return {"all": saved - unlocked, "before": max(0, started - unlocked), "network": network, "app": saved - started - network,
            "slowest": max(end - begin for begin, end in waits)}


def late_unlock(name, parts):
    """The line for an unlock that was late, or nothing. And is the app slow in it?"""
    if not parts or parts["all"] <= LATE:
        return None, False
    slow = parts["app"] > SLOW_APP
    return (f"LATE unlock, {name}: {parts['all']:.1f} s to the new arrivals. {parts['before']:.1f} s before the load, {parts['network']:.1f} s in the network "
            f"(the slowest answer {parts['slowest']:.1f} s), {parts['app']:.2f} s in the app: {'the APP is slow' if slow else 'the app is not slow'}"), slow


@contextlib.contextmanager
def packets(app, site, name):
    """Save when the packets of the fake site come into the phone, the times of the site, and the last arrivals in the file of the app.

    So a late drawing is known as one of the network of the emulator (the packet is late) or of the app (the packet is there, and the drawing is not).
    Only an emulator without Google Play has "su". Without it the file says so, and the check goes on.
    """
    device = app.device
    text = device.out / f"{name}-{time.strftime('%H-%M-%S')}.txt"
    clocks = f"computer {time.time():.3f}, phone {device.shell('date +%s.%N')}"
    with open(text, "wb") as file:
        file.write(f"{clocks}\n".encode())
        file.flush()
        listener = subprocess.Popen([device.adb, "-s", device.serial, "shell", "su 0 timeout 240 tcpdump -i any -n -tt -l 'tcp and host 10.0.2.2'"],
                                    stdout=file, stderr=subprocess.STDOUT)
        try:
            yield text
        finally:
            device.shell("su 0 pkill tcpdump")
            with contextlib.suppress(subprocess.TimeoutExpired):
                listener.wait(10)
            listener.kill()
    with open(text, "a") as file:
        times = site.folder / "all-times.log"
        file.write("\nThe site, the last requests: connected, came, answered\n" + ("\n".join(times.read_text().splitlines()[-8:]) if times.exists() else "nothing"))
        file.write("\n\nThe file of the app\n" + app.read(WIDGETS).decode("utf-8", "replace"))


def after_unlock(app, site, before, wanted):
    """Wait for the new minutes after a load. Return "fresh", or what the widget shows when they are not there in 10 seconds, and the whole story.

    The story goes on for 60 seconds: what the widget shows, and if Android has a new drawing of it. So a late one is known from one that never comes.
    """
    device, began, story = app.device, time.time(), []
    asked = loads(site)[before:]
    if not asked:
        return "no load", "the app did not ask the site"

    def drawing():
        return re.findall(r"RemoteViews@\w+", device.shell("dumpsys appwidget"))
    first, fresh, looked, saved = drawing(), False, 0, None
    while not fresh and time.time() - began < 60:
        looked = time.time() - began
        shown = minutes(app)
        fresh = len(shown) == 1 and shown[0][0] == "4" and isinstance(shown[0][1], int) and 0 <= wanted - shown[0][1] <= 1
        now = shown, "a new drawing" if drawing() != first else "no new drawing since the first look"
        if not story or story[-1][1] != now:
            story.append((round(clock(time.strftime("%H:%M:%S")) - asked[0]), now))
            if not fresh:
                device.screenshot(f"widget-pace-locked-{len(story)}-not-{wanted}")
        if not fresh and looked > 10 and not saved:
            # Who is late? The app saves the new arrivals before it draws them. So with new ones in its file the home screen shows an old picture
            saved = device.out / f"widget-pace-locked-late-{time.strftime('%H-%M-%S')}.txt"
            saved.write_text("\n\n".join((device.shell("date; cat /proc/uptime"), app.read(WIDGETS).decode("utf-8", "replace"), device.shell("dumpsys appwidget"),
                                         device.shell(f"dumpsys activity broadcasts | grep -B 2 -A 12 {PACKAGE} | head -80"), device.shell("logcat -d -t 400"))))
    came, answered = map(float, (site.folder / "times.log").read_text().splitlines()[-1].split())
    told = f"the site answered in {answered - came:.1f} s; " + "; ".join(f"{second} s after the question: {shown}, {drawn}" for second, (shown, drawn) in story)
    if fresh and looked <= 10:
        return "fresh", told
    return f"{story[0][1][0]} and not {wanted} at first, then " + (f"{wanted} after {story[-1][0]} s" if fresh else "the same for 60 s"), told


def pace_locked(app, site):
    """The arrivals get old while the screen is off, and then while the phone is locked: no load. After the unlock they load again.

    The unlock is tried with a running app and with one that Android stopped a moment before. Then only the alarm can start the app. It is planned
    34 seconds ahead, and Android may delay it by 75 percent, so about 60 seconds. The emulator never sleeps, so this does not show a phone that slept.
    """
    device = app.device
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    seen, unlocked, fresh, limits, slow = {}, {}, {"running": 8, "stopped": 5}, {"running": 75, "stopped": 75}, []

    def count(name, during, seconds):
        before = len(loads(site))
        during()
        time.sleep(seconds)
        seen[name] = len(loads(site)) - before

    def unlock(name):
        if not device.wait(lambda: is_locked(device), 10):
            raise Skip(f"the emulator shows no lock screen, after {seen} and {unlocked}")
        if name == "stopped":
            close(app)
        running = bool(device.shell(f"pidof {PACKAGE}"))
        if running != (name == "running"):
            raise Skip(f"the app is not {name} before the unlock")
        before = len(loads(site))
        serve(site, STOP, answer(("4", TROLLEY, fresh[name])))
        with packets(app, site, f"widget-pace-locked-packets-{name}") as text:
            unlock_screen(device)
            began = time.time()
            loaded = device.wait(lambda: len(loads(site)) > before, 100)
            unlocked[name] = round(time.time() - began) if loaded else 100
            fresh[name], story = after_unlock(app, site, before, fresh[name])
        print(f"NOTE  {name}: {story}", flush=True)
        parts = parts_of_load(text.read_text(errors="replace"), began)
        line, is_slow = late_unlock(name, parts)
        slow.extend([name] * is_slow)
        print(f"NOTE  {line or name + ': ' + (str({key: round(value, 2) for key, value in parts.items()}) if parts else 'no packets, so no times of the parts')}", flush=True)
    with on_battery(device), lock_screen(device):
        count("screen off", lambda: device.shell("input keyevent KEYCODE_SLEEP"), 95)
        count("an update by Android with the screen off", lambda: install_again(app), 10)
        count("locked", lambda: device.shell("input keyevent KEYCODE_WAKEUP"), 40)
        unlock("running")
        count("screen off again", lambda: device.shell("input keyevent KEYCODE_SLEEP"), 40)
        count("locked again", lambda: device.shell("input keyevent KEYCODE_WAKEUP"), 40)
        unlock("stopped")
    good = not any(seen.values()) and all(unlocked[name] <= limits[name] for name in limits) and set(fresh.values()) == {"fresh"} and not slow
    return (good, f"loads {dict.fromkeys(seen, 0)}, the most seconds from the unlock to a load {limits}, fresh minutes, and in a late unlock less than {SLOW_APP} s in the app",
            f"loads {seen}, seconds from the unlock to a load {unlocked}, the minutes {fresh}, late because of the app: {slow or 'none'}")


def unlock_keys(device):
    """The commands that turn the screen on and unlock the phone. They print the time of the phone when the lock screen is gone."""
    return (f"input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; sleep 1; input text {PIN}; input keyevent KEYCODE_ENTER; "
            f"for i in $(seq 1 60); do dumpsys window | grep -E '{locked_line(device)}' > /dev/null || break; done; echo $EPOCHREALTIME")


# Wait until the next alarm of the widget has another time: then one has come 9 seconds before that time. Print this moment, and the one 0.9 seconds later
AFTER_ALARM = f"""now() {{ up=$(cut -d ' ' -f 1 /proc/uptime); echo ${{up%.*}}${{up#*.}}0; }}
planned() {{ dumpsys alarm | grep -B 1 'tag=.*{TICK}' | grep -oE 'whenElapsed [0-9]+' | cut -d ' ' -f 2 | sort -n | tail -1; }}
first=$(planned); end=$(($(now) + 200000))
while [ $(now) -lt $end ]; do
  next=$(planned)
  if [ -n "$first" ] && [ -n "$next" ] && [ "$next" != "$first" ]; then
    came=$((next - 9000)); while [ $(now) -lt $((came + 900)) ]; do :; done
    at=$(now); if [ $at -lt $((came + 1500)) ]; then echo $((came / 1000)).$((came / 100 % 10)) $((at / 1000)).$((at / 100 % 10)); break; fi
    first=$next
  fi
done
"""


def unlock_time(device):
    """Unlock the phone, and say when the lock screen is gone, by the clock of the phone. The emulator needs about 0.1 seconds for each look.

    Android 17 can close the page for the PIN while it is typed: it takes the touches that keep the screen on for touches by mistake ("Falsing detected").
    The phone stays locked then, so the PIN is typed again. The time is always the one of the real unlock.
    """
    for number in range(1, 4):
        text = device.shell(unlock_keys(device))
        if not is_locked(device):
            return float(text)
        pin_again(device, number)
    raise Skip("the emulator does not take the PIN")


def held_locks(said, package, uid):
    """The wake locks in "dumpsys power" that belong to the application, also when Android holds one for it."""
    part = re.search(r"^Wake Locks: size=\d+\n(.*?)(?:\n\s*\n|\Z)", said, re.MULTILINE | re.DOTALL)
    if not part:
        raise Fail("the list of the wake locks in dumpsys power", said[:200] or "nothing")
    return [line.strip() for line in part[1].splitlines() if package.removesuffix(".main") in line or re.search(rf"\b(uid=|WorkSource\{{){uid}\b", line)]


def early_alarm(app, site):
    """The alarm of the widget comes just before the screen is turned on, and the user unlocks the phone at once. The widget has to load at the unlock.

    The alarm finds a dark screen and plans the next one 9 seconds later. Android 14 and newer hold the message for the unlock back, so once the old hour
    stayed for 5 seconds. Android itself holds the alarm back while the screen is off, until another application has one that may wake the phone. So
    this waits for the real alarm: then the time of the next one changes. The screen is turned on 0.9 seconds after it, as in the unlock that failed.
    """
    device = app.device
    if device.api < 34:
        raise Skip("before Android 14 the widget gets the message for the unlock at once")
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    ahead = float(device.shell("echo $EPOCHREALTIME")) - time.time()  # the clock of the phone
    requests, orders, minutes, locks = [], [], [], set()

    def power(name):
        """Keep what Android says about the battery, and the wake locks that the application holds in this moment."""
        said = device.shell("dumpsys power")
        (device.out / f"widget-early-alarm-{name}-power.txt").write_text(said)
        (device.out / f"widget-early-alarm-{name}-battery.txt").write_text(device.shell(f"dumpsys batterystats {PACKAGE}"))
        locks.update(held_locks(said, PACKAGE, uid))

    uid = device.shell(f"run-as {PACKAGE} id -u").strip()
    with on_battery(device), lock_screen(device):
        device.shell("dumpsys batterystats --reset")
        for minute in (9, 8, 7, 5, 4, 3):
            if len(requests) == 3:
                break
            device.shell("input keyevent KEYCODE_SLEEP")
            serve(site, STOP, answer(("4", TROLLEY, minute)))
            known = len(loads(site))
            time.sleep(63)  # the arrivals get old
            if len(loads(site)) > known:
                raise Fail("no load while the screen is off", f"{len(loads(site)) - known} loads")
            power(f"{minute}-dark")
            said = device.run("shell", AFTER_ALARM + unlock_keys(device), timeout=240).stdout.decode("utf-8", "replace").split()
            if len(said) != 3 or is_locked(device):
                raise Skip(f"the alarm of the widget did not come, or the emulator does not take the PIN: {said}")
            alarm, screen_on, unlocked = map(float, said)  # the first two are seconds since the start of the phone
            loaded = device.wait(lambda: len(loads(site)) > known, 40)
            good, now = wait_minutes(app, [("4", minute)], 15)
            power(f"{minute}-after")
            orders.append(round(screen_on - alarm, 1))
            if not 0.5 <= orders[-1] <= 2:  # the phone was too slow, so this unlock shows nothing
                continue
            day = clock(time.strftime("%H:%M:%S", time.localtime(unlocked - ahead))) + (unlocked - ahead) % 1
            requests.append(round(loads(site)[known] - day, 1) if loaded else 40)
            minutes.append("new" if good else now)
    if len(requests) < 3:
        raise Skip(f"the screen was not turned on right after the alarm, only {len(requests)} times of 3: {orders} seconds after it")
    return (max(requests) <= 2 and set(minutes) == {"new"} and not locks,
            "up to 2 seconds from the unlock to the request, 3 times, new minutes, and no wake lock of the application",
            f"{requests}, the minutes {minutes}, the screen was turned on {orders} seconds after the alarm, wake locks {sorted(locks)}")


class Quiet(http.server.BaseHTTPRequestHandler):
    """Answers every question with one word."""

    def do_GET(self):
        self.send_response(200)
        self.end_headers()
        self.wfile.write(b"good")

    def log_message(self, *args):
        pass


SHOTS = "/data/local/tmp/shots"


def start_pictures(device, seconds):
    """The phone takes pictures of its screen and keeps them, with the time of each one. To send one to the computer can take 2 seconds after an unlock.

    The next pictures have the same names, so they take the place of the ones before them.
    """
    return subprocess.Popen([device.adb, "-s", device.serial, "shell", f"mkdir -p {SHOTS}; end=$(($(date +%s) + {seconds})); n=0; "
                             f"while [ $(date +%s) -lt $end ] && [ $n -lt 40 ]; do began=$EPOCHREALTIME; screencap > {SHOTS}/$n; "
                             "echo $n $began $EPOCHREALTIME; n=$((n + 1)); sleep 0.1; done"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)


def around(box):
    """A higher box, for a widget that is not in its place yet."""
    more = (box[3] - box[1]) // 2
    return [box[0], max(0, box[1] - more), box[2], box[3] + more]


def end_pictures(device, taking, box, unlocked, near=None):
    """Return for each picture the seconds from the unlock (by the clock of the phone) to its start and to its end, and the pixels of the box.

    The list "near" gets the pixels around the box, one for each picture.
    """
    said, shots = taking.communicate(timeout=60)[0].decode("utf-8", "replace"), []
    for number, began, ended in re.findall(r"^(\d+) ([0-9.]+) ([0-9.]+)\s*$", said, re.M):
        raw = device.run("exec-out", f"cat {SHOTS}/{number}").stdout
        if is_whole(raw):  # Android can give a part of a picture
            shots.append((float(began) - unlocked, float(ended) - unlocked, cut_out(raw)(box)))
            if near is not None:
                near.append(cut_out(raw)(around(box)))
    if len(shots) < 5:
        raise Fail("pictures of the screen after the unlock", f"{len(shots)}: {said[:200]}")
    return shots


def png(rows):
    """The bytes of a PNG file with these pixels."""
    def part(name, data):
        return len(data).to_bytes(4, "big") + name + data + zlib.crc32(name + data).to_bytes(4, "big")
    size = (len(rows[0]) // 4).to_bytes(4, "big") + len(rows).to_bytes(4, "big")
    return b"\x89PNG\r\n\x1a\n" + part(b"IHDR", size + b"\x08\x06\0\0\0") + part(b"IDAT", zlib.compress(b"".join(b"\0" + row for row in rows))) + part(b"IEND", b"")


def same_picture(one, two, limit=40):
    """Do both show the same? After an unlock Android makes the screen a bit lighter for some seconds: up to 16 of 255. Another digit changes about 150."""
    return all(abs(a - b) <= limit for line, other in zip(one, two) if line != other for a, b in zip(line, other))


def new_hour_at(shots, old, good=None):
    """The seconds of the first picture with the new hour, when it stays until the end. None when the old hour is there at the end.

    good says for each picture if it has the new hour. Without it: if it looks like the last one.
    """
    last = shots[-1][1]
    if same_picture(last, old):
        return None
    good = good or [same_picture(rows, last) for _, rows in shots]
    return next(at for place, (at, _) in enumerate(shots) if all(good[place:]))


def field(rows):
    """The most common colour of these pixels, a bit rounded, and its part of all of them. In the head of the widget this is the colour behind the hour."""
    seen = Counter((row[x] // 8, row[x + 1] // 8, row[x + 2] // 8) for row in rows for x in range(0, len(row), 4))
    (colour, count), = seen.most_common(1)
    return [part * 8 for part in colour], count / sum(seen.values())


def is_on_screen(rows, old):
    """Is the widget there, also when Android makes the screen darker? Its field has one colour. A black screen and the picture behind the icons are not it."""
    (now, part), (known, _) = field(rows), field(old)
    light = max(now) / max(known)
    return part > 0.4 and max(now) >= 40 and all(abs(one - other * light) <= 16 for one, other in zip(now, known))


def has_hour(rows, old):
    """Is there a text of about the same height as the old hour? An empty widget has none. The arrow is in the right half of the box and does not count."""
    def lines(picture):
        return sum(differs(row[:len(row) // 8 * 4]) for row in picture)
    return lines(rows) >= max(1, lines(old) * 0.7)


GRID = 16  # a digit is compared as so many rows and columns


def digits(rows, contrast=None):
    """The four digits of the hour, each brought to the same height, and how much the text differs from its field. None when they are not whole.

    While Android opens the home screen the widget slides and grows, so the hour is not in its place yet, and a part of the picture behind it is seen.
    """
    colour, _ = field(rows)
    width, height = len(rows[0]) // 4, len(rows)
    ink = [[max(abs(row[x * 4 + part] - colour[part]) for part in range(3)) for x in range(width)] for row in rows]
    limit = (contrast or max(map(max, ink))) * 0.5
    left, found = {(x, y) for y in range(height) for x in range(width) if ink[y][x] > limit}, []
    while left:
        waiting, piece = [left.pop()], []
        while waiting:
            x, y = waiting.pop()
            piece.append((x, y))
            for near in ((x + a, y + b) for a in (-1, 0, 1) for b in (-1, 0, 1)):
                if near in left:
                    left.remove(near)
                    waiting.append(near)
        box = [min(x for x, _ in piece), min(y for _, y in piece), max(x for x, _ in piece) + 1, max(y for _, y in piece) + 1]
        if box[0] > 0 and box[1] > 0 and box[2] < width and box[3] < height:  # what touches the edge is cut, or it is not a text
            found.append(box)

    def beside(one, two):
        """Is the second one about as high as the first, and in the same line? The two dots and what is in the lines under the head are not."""
        tall = one[3] - one[1]
        return 0.75 <= (two[3] - two[1]) / tall <= 1.45 and abs(one[1] + one[3] - two[1] - two[3]) / 2 <= tall * 0.3
    lines = [sorted(two for two in found if beside(one, two)) for one in found if one[3] - one[1] >= 8]
    found = next((line for line in lines if len(line) == 5), [])[:4]  # the four digits and the arrow after them
    if not found:
        return None
    dark = max(ink[y][x] for box in found for y in range(box[1], box[3]) for x in range(box[0], box[2]))

    def ink_at(x, y):
        """The ink between four pixels, 0 to 1."""
        x, y = x - 0.5, y - 0.5
        a, b = int(x), int(y)
        if not (0 <= x and 0 <= y and a + 1 < width and b + 1 < height):
            return 0
        x, y = x - a, y - b
        return min(1, ((ink[b][a] * (1 - x) + ink[b][a + 1] * x) * (1 - y) + (ink[b + 1][a] * (1 - x) + ink[b + 1][a + 1] * x) * y) / dark)

    def edges(box):
        """The real edges of the digit, finer than a pixel: a pixel at the edge has only a part of the ink."""
        lines = [max(ink[y][box[0]:box[2]]) / dark for y in range(box[1] - 1, box[3] + 1)]
        columns = [max(ink[y][x] for y in range(box[1], box[3])) / dark for x in range(box[0] - 1, box[2] + 1)]
        def begin(parts):
            return 1 - min(1, parts[1]) - min(1, parts[0])
        return [box[0] + begin(columns), box[1] + begin(lines), box[2] - begin(columns[::-1]), box[3] - begin(lines[::-1])]

    def cells(box):
        """How much ink each part of the digit has. The digit keeps its form: a 1 stays narrow."""
        left, top, right, bottom = edges(box)
        step = (bottom - top) / GRID
        return [ink_at((left + right) / 2 + (column + 0.5 - GRID / 2) * step, top + (row + 0.5) * step) for row in range(GRID) for column in range(GRID)]
    return [cells(box) for box in found], dark


def far(one, two):
    """How different are two digits, 0 to 1: the part of their ink that is not in the same place."""
    return sum(abs(a - b) for a, b in zip(one, two)) / max(1, (sum(one) + sum(two)) / 2)


def reads_new(rows, old, new):
    """Is the hour in this picture clearly the new one, also when the widget still moves? When it is close to both, or to none, it is not."""
    (was, _), (is_now, contrast) = digits(old) or (None, 0), digits(new) or (None, 0)
    seen = digits(rows, contrast * max(field(rows)[0]) / max(1, *field(new)[0]))
    if not was or not is_now or not seen:
        return False
    other = [far(a, b) > SAME for a, b in zip(was, is_now)]  # the digits that tell the two hours apart
    return any(other) and all(far(a, b) <= SAME for a, b in zip(seen[0], is_now)) and all(
        far(a, b) * 2 <= far(a, c) for a, b, c, says in zip(seen[0], is_now, was, other) if says)


SAME = 0.22  # the same digit is at most 0.24 from itself in another size, and the nearest other two, 3 and 8, are 0.24 from each other
LIMIT, LAST_CHANCE = 2.5, 5


def judge_unlock(shots, old, near=None, near_old=None):
    """What the user sees after an unlock. Return the seconds of the first picture with the widget, of the new hour, and what is wrong.

    The seconds count from the unlock. The new hour can come later than the limit only when Android shows no widget at all until then: from the limit on
    every picture with the widget must have the new hour. An old hour, an empty and a half drawn widget are wrong. While the widget still slides into its
    place its hour is read, and one that is not clearly the new one is wrong too. For that near has the pixels around the box of each picture.
    """
    near, near_old = near or [rows for _, rows in shots], near_old or old
    seen = next((at for at, rows in shots if is_on_screen(rows, old)), None)
    last = shots[-1][1]
    if seen is None or seen > LAST_CHANCE:
        return seen, None, f"the widget is not on the screen {LAST_CHANCE} seconds after the unlock"
    if not is_on_screen(last, old):
        return seen, None, "the widget is not on the screen at the end"
    if same_picture(last, old):
        return seen, None, f"the old hour is there at the end, after {shots[-1][0]:.0f} seconds"
    if not has_hour(last, old):
        return seen, None, "the widget has no hour at the end"
    good = [same_picture(rows, last) or is_on_screen(rows, old) and reads_new(more, near_old, near[-1]) for (_, rows), more in zip(shots, near)]
    came = new_hour_at(shots, old, good)
    wrong = [at for (at, rows), right in zip(shots, good) if at >= LIMIT and is_on_screen(rows, old) and not right]
    before = [(at, rows) for at, rows in shots if at < came][-1:]
    if wrong or came > LIMIT and before and is_on_screen(before[0][1], old):  # it was there without the new hour, and the new hour came after the limit
        gap = "" if wrong else f" (no picture was started between {before[0][0]:.2f} and {came:.2f}, so it can also have come before the limit)"
        return seen, came, f"the widget is there without the new hour until {came:.1f} seconds{gap}"
    return seen, came, ""


def longest_stop(log, unlocked):
    """The seconds of the longest time in which a screen of Android stood still around the unlock. Android writes such a line for more than 0.7 seconds."""
    return max((round(int(length) / 1000, 1) for at, length in re.findall(r"^\s*([0-9.]+) .*Davey! duration=(\d+)ms", log, re.M)
                if unlocked - 2 <= float(at) <= unlocked + 9), default=0)


def drawings_and_home(log, unlocked):
    """The seconds from the unlock to every drawing that Android got for the widget, and to every start of the home screen.

    A drawing just before that start can be lost: then the home screen shows the old hour until the next drawing. Seen in the log of Android 16 and 17.
    """
    def seconds(words):
        return [round(float(at) - unlocked, 2) for at in re.findall(rf"^\s*([0-9.]+) .*{words}", log, re.M) if unlocked - 2 <= float(at) <= unlocked + 9]
    return seconds(rf"notify widget update for package {re.escape(PACKAGE)} "), seconds(r"[aw]m_on_start_called: .*[Ll]auncher")


def not_proved(times, pictures):
    """Did only the home screen show an older picture, which the second drawing of the application repaired? Return what the times of this unlock do not prove.

    It changes no result, the late hour is a FAIL also when all of it is proved. times has the seconds from the unlock to the request, the answer, the written file,
    every drawing and every start of the home screen. pictures has the begin of each picture and its hour: old, new or other.
    """
    drawings = times["drawings"]
    pair = next(((one, two) for one, two in zip(drawings, drawings[1:]) if 4.5 <= two - one <= 6), None)
    missing = [] if times["request"] is not None and times["request"] <= 1 else ["a request within 1 second"]
    if not pair:
        return [*missing, "a drawing, and the next one about 5 seconds later"]
    loaded, second = pair
    if times["answer"] is None or times["answer"] > loaded:
        missing.append("the answer of the site is there before the drawing")
    # The application changes the arrivals in the memory, draws them, and Android writes the file on its own. The two clocks can be a bit apart
    if None in (times["file"], times["answer"]) or not times["answer"] - 0.2 <= times["file"] <= loaded + 1:
        missing.append("the new file at most 1 second after the drawing")
    home = [at for at in times["home"] if at < second]
    if not home or home[-1] < loaded:
        missing.append("the drawing is there before the home screen starts")
    if not any(hour == "old" and max([loaded, *home]) <= at < second for at, hour in pictures):
        missing.append("the old hour after both")
    after = [hour for at, hour in pictures if at >= second]
    if set(after) != {"new"}:
        missing.append("the new hour in every picture after the second drawing")
    return missing


def unlock_quickly(app, site):
    """The user looks at the widget right after the unlock. The seconds from the unlock to the first request, and to the new minutes in the widget.

    The phone is awake with the screen off, as with music. After a sleep Android gives the alarm of the widget when the screen is turned on.
    A request can be up to 0.8 seconds before 0: the widget asks Android directly, and this tool sees the unlock a bit later. The same phone needed
    1.1 to 2.5 seconds before the widget waited for the unlock, and up to 9 when the lock screen was on for a longer time.
    """
    device = app.device
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    before = time.time()
    ahead = float(device.shell("echo $EPOCHREALTIME")) - (before + time.time()) / 2  # the clock of the phone
    starts, ends, shown_at, seen_at, problems, speed, folder = [], [], [], [], [], [], app.device.shell(f"run-as {PACKAGE} pwd")

    def saved():
        return clock(device.shell(f"run-as {PACKAGE} stat -c %y {folder}/{WIDGETS}").split()[1])

    def written_at():
        """When the arrivals were saved, by the clock of the phone and with the part of the second."""
        stamp = re.match(r"(\d+) \S+ [\d:]+(\.\d+)", device.shell(f"run-as {PACKAGE} stat -c '%Y %y' {folder}/{WIDGETS}"))
        return int(stamp[1]) + float(stamp[2]) if stamp else 0

    def loads_at(which):
        """When the last question came to the site, or with 1 when it was answered, by the clock of this computer."""
        return float((site.folder / "times.log").read_text().splitlines()[-1].split()[which])

    def slowness():
        """The seconds of the last load: until the site has answered, and from there until the new data is written."""
        came, answered = map(float, (site.folder / "times.log").read_text().splitlines()[-1].split())
        moment = clock(time.strftime("%H:%M:%S", time.localtime(came))) + came % 1
        return f"{answered - came:.1f} + {saved() - ahead - moment - (answered - came):.1f}"
    plain = http.server.ThreadingHTTPServer(("", 0), Quiet)
    threading.Thread(target=plain.serve_forever, daemon=True).start()
    done = len(list(device.out.glob("widget-unlock-ping-*.txt")))  # from the runs of this check before this one, so their files stay
    others = []  # the slowest answer to the other process
    moments = []  # the drawings and the starts of the home screen of each unlock
    after_unlock, unlocked_phone, network = [], [], []  # network: the slowest answer to a ping, in seconds
    with on_battery(device), lock_screen(device):
        # The seconds on the lock screen, and how long the user looked at the clock on it a minute before that
        for minute, locked, looked in ((9, 1, 0), (8, 1, 5), (7, 12, 0), (5, 12, 3), (4, 13, 0)):
            hour = next(node["box"] for node in views(app) if node["id"] == "refresh")
            look = picture(device)
            old_hour, near_old, near = look(hour), look(around(hour)), []
            device.shell("input keyevent KEYCODE_SLEEP")
            if looked:
                device.shell(f"sleep 3; input keyevent KEYCODE_WAKEUP; sleep {looked}; input keyevent KEYCODE_SLEEP")
            serve(site, STOP, answer(("4", TROLLEY, minute)))
            known = len(loads(site))
            time.sleep(63 - locked)  # the arrivals get old
            for _ in range(locked):  # without a touch the lock screen goes off after some seconds
                device.shell("input keyevent KEYCODE_WAKEUP; input tap 540 1500; sleep 1")
            if not is_locked(device):
                raise Skip(f"the emulator shows no lock screen, after {starts}")
            if len(loads(site)) > known:
                raise Fail("no load before the unlock", f"{len(loads(site)) - known} loads")
            # The way to the computer with the fake site, asked at the same time without the app: is it the network that waits?
            pings = subprocess.Popen([device.adb, "-s", device.serial, "shell", "ping -i 0.3 -w 12 10.0.2.2"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            # The same way with TCP, from another process of the phone to another small server on this computer
            other = subprocess.Popen([device.adb, "-s", device.serial, "shell", "for i in $(seq 25); do began=$EPOCHREALTIME; "
                                      f"said=$(printf 'GET / HTTP/1.0\\r\\n\\r\\n' | nc -w 9 10.0.2.2 {plain.server_port} | head -c 12); "
                                      "echo $(date +%T) $began $EPOCHREALTIME $said; sleep 0.3; done"], stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            by_phone = unlock_time(device)
            unlocked, taking = by_phone - ahead, start_pictures(device, 9)
            if not device.wait(lambda: len(loads(site)) > known, 90):
                raise Fail("a load after the unlock", f"no load in 90 seconds, after {starts}")
            day = clock(time.strftime("%H:%M:%S", time.localtime(unlocked))) + unlocked % 1
            starts.append(round(loads(site)[-1] - day, 1))
            time.sleep(max(0, unlocked + 2 - time.time()))
            written = written_at() - by_phone
            # What the threads of the app wait for. Only an emulator without Google Play has "su". There it also says in which line of the code every thread waits
            busy = device.shell("cat /proc/loadavg; date +%T; ps -A -T -o PID,TID,S,WCHAN,CMD,NAME | grep -i sofbus; "
                                f"su 0 debuggerd -j $(pidof {PACKAGE}); su 0 ss -tnoi; su 0 iptables -L -nv | grep -A 12 'Chain fw_'; "
                                "dumpsys netpolicy | grep -iE 'idle|restrict|saver|uid=' | tail -30")
            (device.out / f"widget-unlock-threads-{done + len(starts)}.txt").write_text(busy)
            taken = end_pictures(device, taking, hour, by_phone, near)  # the hour in the head: what the user sees, and when
            shots = [(began, rows) for began, _, rows in taken]
            speed.append((len(shots), longest_stop(device.shell("logcat -d -v epoch | grep 'Davey!'"), by_phone)))
            drawings, home = drawings_and_home(device.shell("logcat -d -b main -b system -b events -v epoch | grep -E 'notify widget update|m_on_start_called'"), by_phone)
            came_at, answered_at = loads_at(0) - unlocked, loads_at(1) - unlocked
            if written < answered_at - 0.2:  # a slow load, the file was still the old one
                written = written_at() - by_phone
            moments.append({"request": round(came_at, 2), "answer": round(answered_at, 2), "file": round(written, 2), "drawings": drawings, "home": home})
            (device.out / f"widget-unlock-pictures-{done + len(starts)}.txt").write_text("\n".join(
                f"{began:.2f} to {ended:.2f} " + ("the last hour" if same_picture(rows, shots[-1][1]) else "the old hour" if same_picture(rows, old_hour) else "other")
                for began, ended, rows in taken))
            answers = other.communicate(timeout=60)[0].decode("utf-8", "replace")
            (device.out / f"widget-unlock-other-{done + len(starts)}.txt").write_text(answers)
            answered = re.findall(r"^\S+ ([0-9.]+) ([0-9.]+) HTTP/1.0 200", answers, re.M)
            others.append(f"{max(float(end) - float(began) for began, end in answered):.1f} s in {len(answered)} answers of 25" if answered
                          else "it did NOT run: " + answers[:120].strip())
            said = pings.communicate(timeout=30)[0].decode("utf-8", "replace")
            (device.out / f"widget-unlock-ping-{done + len(starts)}.txt").write_text(said)
            network.append(round(max(map(float, re.findall(r"time=([0-9.]+)", said)), default=-1000) / 1000, 1))
            for at, rows in shots:
                if LIMIT - 1 <= at <= LIMIT + 1:  # what is on the screen around the limit
                    (device.out / f"widget-unlock-hour-{done + len(starts)}-{at:.2f}.png").write_bytes(png(rows))
            seen, came, bad = judge_unlock(shots, old_hour, near, near_old)
            if bad:  # the whole story of it
                gaps = not_proved(moments[-1], [(began, "new" if same_picture(rows, shots[-1][1]) else "old" if same_picture(rows, old_hour) else "other") for began, rows in shots])
                bad += f". The log does not prove an older picture of the home screen: {gaps}" if gaps else ". The log proves it: the home screen shows an older picture, repaired after 5 seconds"
                (device.out / f"widget-unlock-log-{done + len(starts)}.txt").write_text(
                    f"unlocked at {by_phone:.2f} by the clock of the phone\n" + device.shell("logcat -d -b main -b system -b crash -b events -v epoch"))
            if came is None:
                raise Fail("a new hour in the head of the widget after the unlock", bad)
            shown_at.append(round(seen, 1))
            seen_at.append(round(came, 1))
            if bad:
                problems.append(f"unlock {len(starts)}: {bad}")
            good, seen = wait_minutes(app, [("4", minute)], 10)
            if not good:
                raise Fail(f"the new minutes {minute} after the unlock", seen)
            # The old minutes can look like the new ones, so wait for the new file
            ends.append(-1)
            device.wait(lambda: ends.append(round(saved() - ahead - day, 1)) or ends[-1] >= starts[-1], 10)
            ends = [*ends[:len(starts) - 1], ends[-1]]
            after_unlock.append(slowness())
            # The same load on a phone that is not locked, by the arrow, to compare
            time.sleep(6)
            old, asked = saved(), len(questions(site))
            refresh(app)
            if device.wait(lambda: len(questions(site)) > asked, 10) and device.wait(lambda: saved() > old, 15):
                unlocked_phone.append(slowness())
    late = [start > 1 for start in starts]
    waits = [seen - max(start, 0) > 2.5 for start, seen in zip(starts, seen_at)]  # the request was sent, the new hour came long after it
    show = "seconds from the unlock to the request {}, to the new hour on the screen {}".format
    return max(starts) <= 1 and not problems, show("up to 1", f"up to {LIMIT}, or later when Android shows no widget before it"), (
        f"problems {problems}, the speed of the machine: pictures in 9 seconds and the longest stop of a screen of Android in seconds {speed}, the first picture with the widget {shown_at}, "
        f"late requests {sum(late)}, late after the request {sum(waits)}, of {len(starts)} unlocks: "
        + show(starts, seen_at) + f", to the written file {ends}, the answer of the site + the work until the file: after the unlock {after_unlock}, "
        f"by the arrow {unlocked_phone}, the slowest ping at the unlock {network}, the slowest answer to another process of the phone {others}, "
        f"the seconds after each unlock {moments}")


def slept(app, site):
    """The phone sleeps deeply, in the way it does it by itself on a table: no internet and no alarms. Then the user turns it on and unlocks it.

    Once with the app in the memory, and once after Android removed it. The minutes from before the sleep are wrong, so new ones have to come.
    The emulator is not stopped in this sleep as a real phone is: only the rules of Android for a sleeping phone are the same.
    """
    device = app.device
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    seen = {}

    def state():
        return device.shell("dumpsys deviceidle get deep").strip()

    def sleep(name, minutes, minute):
        device.shell("input keyevent KEYCODE_SLEEP; sleep 3")
        # The next step each time, as the hours do it. "force-idle" would stay on after the screen is turned on
        if not device.wait(lambda: state() == "IDLE" or device.shell("dumpsys deviceidle step deep; sleep 1") == "never", 60):
            raise Skip(f"the emulator does not fall asleep, it is {state()}")
        serve(site, STOP, answer(("4", TROLLEY, minute)))
        known = len(loads(site))
        time.sleep(60 * minutes)
        if name == "removed":  # at the end, because an alarm before the sleep starts the app again
            close(app)
        asleep, running, during = state(), bool(device.shell(f"pidof {PACKAGE}")), len(loads(site)) - known
        before = time.time()
        ahead = float(device.shell("echo $EPOCHREALTIME")) - (before + time.time()) / 2
        unlocked = unlock_time(device) - ahead
        asked = device.wait(lambda: len(loads(site)) > known + during, 90)
        day = clock(time.strftime("%H:%M:%S", time.localtime(unlocked))) + unlocked % 1
        good, now = wait_minutes(app, [("4", minute)], 20)
        shown = time.time() - unlocked
        seen[name] = {"asleep at the end": asleep, "the app was in the memory": running, "loads in the sleep": during,
                      "seconds to the request": round(loads(site)[-1] - day, 1) if asked else None, "new minutes": good or now,
                      "seen after at most": round(shown, 1), "awake after": state()}
    with on_battery(device), lock_screen(device):
        sleep("in the memory", 6, 9)
        sleep("removed", 4, 7)
    good = all(one["asleep at the end"] == "IDLE" and one["the app was in the memory"] == (name == "in the memory") and not one["loads in the sleep"] and one["new minutes"] is True
               and one["seconds to the request"] is not None and one["seconds to the request"] <= 6 for name, one in seen.items())
    return good, "asleep until the end, no load in the sleep, a request up to 6 seconds after the unlock, and new minutes", str(seen)


def saver(app, site):
    """The battery saver stops the alarms and the internet of the widget. It shows hours, because minutes would soon be wrong, asks the site for
    nothing, has no sign "На живо", and its arrow opens the arrivals in the app. After the saver it works again without a tap.

    Android stopped the app before the saver is turned on and before it is turned off, so only the alarms can start it. Android 9 to 11 hold
    back every alarm during the saver, so a stopped app cannot draw the hours there. That is a known limit (v4/4.4.4/fixes.md, W2), and on these
    versions the app still runs when the saver is turned on.
    """
    device, steps = app.device, {}
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")

    def shown():
        return next((str(now) for _, now in minutes(app)), "nothing")
    with on_battery(device):
        if not 28 <= int(device.api) <= 30:
            close(app)
        with battery_saver(device):
            began = time.time()
            hours = device.wait(lambda: re.fullmatch(r"\d\d:\d\d", shown()), 90)
            steps["with the saver"] = "an hour" if hours else f"{shown()} after {time.time() - began:.0f} seconds"
            steps["the sign"] = live(app)
            known = len(loads(site))
            time.sleep(200)  # the time between two loads is 180 seconds
            steps["200 seconds later"] = "an hour" if re.fullmatch(r"\d\d:\d\d", shown()) else shown()
            steps["loads"] = len(loads(site)) - known
            refresh(app)
            steps["a tap on the arrow"] = "the arrivals" if device.wait(lambda: device.screen().endswith("VirtualBoardsTime")
                                                                         or "StationActivity" in device.screen(), 15) else f"{device.screen()}, {read(app)}"
            to_home(app)
            close(app)
            # Every question counts here: the arrivals in the app asked the site a moment ago, and loads() would take both for one load
            known = len(questions(site, STOP))
        loaded = device.wait(lambda: len(questions(site, STOP)) > known, 90)
        good, now = wait_minutes(app, [("4", 6)], 15)
        steps["after the saver"] = ("a load" if loaded else "no load"), ("minutes" if good else now), live(app)
    expected = {"with the saver": "an hour", "the sign": "no sign", "200 seconds later": "an hour", "loads": 0, "a tap on the arrow": "the arrivals",
                "after the saver": ("a load", "minutes", "off")}
    return steps == expected, expected, steps


def closed(app, site):
    """Android stopped the app in the background to get memory. The phone is unlocked, and the widget still loads by itself."""
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    close(app)
    last = loads(site)[-1]
    serve(site, STOP, answer(("4", TROLLEY, 3)))
    with on_battery(app.device):
        app.device.wait(lambda: loads(site)[-1] > last, 180 + LATE)
    after = loads(site)[-1] - last
    good, seen = wait_minutes(app, [("4", 3)], 10)
    show = "a load after {} seconds, then {}".format
    return good and after >= 178, show(f"180 to {180 + LATE}", [("4", 3)]), show(after or "no", seen)


def force_stop(app, site):
    """The user stops the app in the settings of Android. The widget works again when the app is opened, and its button too."""
    device = app.device
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    app.stop()
    before = len(loads(site))
    time.sleep(185)  # the arrivals get old
    stopped = len(loads(site)) - before
    serve(site, STOP, answer(("4", TROLLEY, 9)))
    device.shell(ICON)
    device.wait_screen("Sofbus24")
    began = time.time()
    to_home(app)
    if not device.wait(lambda: len(loads(site)) > before, 15):  # what Android has in its queues in this moment
        (device.out / "widget-force-stop-queues.txt").write_text(device.shell(f"dumpsys activity broadcasts; dumpsys alarm | grep -B 3 -A 6 {PACKAGE}"))
        device.wait(lambda: len(loads(site)) > before, 60)
    after = round(time.time() - began)
    good = wait_minutes(app, [("4", 9)], 10)[0]
    time.sleep(6)
    serve(site, STOP, answer(("4", TROLLEY, 7)))
    refresh(app)
    button = wait_minutes(app, [("4", 7)], 15)[0]
    show = "loads while it is stopped {}, new arrivals after the start {}, the button works {}".format
    return (not stopped and good and after <= 15 and button, show(0, "in 15 seconds", True),
            show(stopped, f"after {after} seconds" if good else f"no, in {after} seconds", button))


@contextlib.contextmanager
def home_rotates(app):
    """The home screen of Google turns with the phone only when its setting is on."""
    device = app.device

    def switch(on):
        to_home(app)
        home = device.shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME").split()[-1].split("/")[0]
        device.shell(f"am start -W -a android.intent.action.APPLICATION_PREFERENCES -p {home}")
        for _ in range(3):
            raw = device.shell(f"uiautomator dump {SCREEN_FILE} > /dev/null 2>&1; cat {SCREEN_FILE}")
            row = re.search(r'text="(?i:Allow home screen rotation)".*?resource-id="android:id/switch_widget".*?checked="(\w+)".*?bounds="(.*?)"', raw, re.DOTALL)
            if row:
                break
            device.swipe_up([0, 500, 1000, 2000])
            time.sleep(1)
        else:
            raise Skip("the home screen of Android has no setting for the rotation")
        if (row[1] == "true") != on:
            device.tap_box([int(number) for number in re.findall(r"\d+", row[2])])
        device.shell("input keyevent KEYCODE_BACK")
        to_home(app)
    switch(True)
    try:
        yield
    finally:
        switch(False)


def rotate(app, site):
    """The home screen of Android turns with the phone. The widget shows the same arrivals, and its button works in landscape."""
    device, seen = app.device, {}
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")

    def first_line(name, expected):
        """In landscape there is space for fewer or for more lines, so only the first one is compared. No text may be cut."""
        device.wait(lambda: minutes(app)[:1] in ([expected], [(expected[0], expected[1] - 1)]), 20)
        shown = minutes(app)[:1]
        seen[name] = "right" if shown in ([expected], [(expected[0], expected[1] - 1)]) else shown or read(app)["message"] or "nothing"
        seen[name] += "".join(f", cut: {text}" for text in cut(app, f"widget-rotate-{name.replace(' ', '-')}"))
    with home_rotates(app), device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 1)
        first_line("landscape", ("76", 4))
        serve(site, STOP, answer(("84", BUS, 3), ("5", TROLLEY, 7)))
        refresh(app)
        first_line("landscape after a refresh", ("84", 3))
        turn(device, 0)
        first_line("portrait", ("84", 3))
    expected = dict.fromkeys(seen, "right")
    return seen == expected, expected, seen


# How the widget looks

def picture(device):
    """Take a picture of the screen. Return a function that cuts out the pixels of a box, in rows, 4 bytes for a pixel."""
    return cut_out(whole_screen(device))


def whole_screen(device):
    """The bytes of "screencap" with all pixels of the screen."""
    for _ in range(3):  # now and then Android gives nothing, or only a part of the picture
        raw = device.run("exec-out", "screencap").stdout
        if is_whole(raw):
            return raw
        print(f"NOTE  Android gave no whole picture of the screen, only {len(raw)} bytes", flush=True)
    raise Fail("a picture of the screen", f"{len(raw)} bytes")


def is_whole(raw):
    """Do the bytes of "screencap" have all pixels that their head promises?"""
    pixels = int.from_bytes(raw[0:4], "little") * int.from_bytes(raw[4:8], "little")
    return pixels > 0 and len(raw) >= pixels * 4 + 12


def cut_out(raw):
    """The bytes of "screencap". Return a function that cuts out the pixels of a box."""
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    pixels = raw[len(raw) - width * height * 4:]
    return lambda box: [pixels[(y * width + box[0]) * 4:(y * width + box[2]) * 4] for y in range(box[1], box[3])]


def save_picture(path, raw):
    """Write the bytes of "screencap" as a PNG. A new picture for the user would show another moment than the one that was judged."""
    width, height = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    rows = cut_out(raw)([0, 0, width, height])

    def part(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    path.write_bytes(b"\x89PNG\r\n\x1a\n" + part(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
                     + part(b"IDAT", zlib.compress(b"".join(b"\0" + row for row in rows), 1)) + part(b"IEND", b""))


def wait_new_picture(device):
    """With a new font or a turned phone Android holds the old picture on the screen until the home screen is ready: 5 seconds on a slow Android 7.
    The views are already the new ones then, so the picture would show other places."""
    def is_held():
        return "mDisplayFrozen=true" in device.shell("dumpsys window | grep mDisplayFrozen")
    if is_held():
        if not device.wait(lambda: not is_held(), 20):
            raise Fail("Android shows the new picture of the home screen", "it holds the old one for 20 seconds")
        time.sleep(1.5)  # the old picture goes away slowly


def one_moment(app, name, found=None):
    """The views of the widget and a picture of the same moment. Return the views and the bytes of the picture.

    A load or the next minute can draw the widget between the two. Then a number stands at another place, and a whole one looks cut. So the views are
    read again after the picture. When they are not the same, all is taken again, 3 times in all.
    """
    for look in range(1, 4):
        wait_new_picture(app.device)
        found, raw = found or views(app), whole_screen(app.device)
        before, after = ([f"{node['id']} {node['text']!r} {node['box']}" for node in reading] for reading in (found, views(app)))
        if before == after:
            if look > 1:
                print(f"NOTE  {name}: the texts and the picture are from the same moment at look {look} of 3", flush=True)
            return found, raw
        changed = [text for text in before if text not in after] or [text for text in after if text not in before] or ["the order"]
        print(f"NOTE  {name}: the widget changed during look {look} of 3, before: {', '.join(changed[:3])}", flush=True)
        found = None
    save_picture(app.device.out / f"{name}.png", raw)
    raise Fail(f"{name}: the widget stays the same while a picture is taken", f"it changed in 3 looks of 3, the last time: {', '.join(changed[:3])}")


def strength(line):
    """The biggest difference between two pixels of this line: 0 is one colour, 255 is black on white."""
    return max(max(line[colour::4]) - min(line[colour::4]) for colour in range(3))


def differs(line):
    """Is there text in this row of pixels? The background has one colour there."""
    return strength(line) > 60


NAMES = "station", "direction", MESSAGE  # not numbers. A long name of a stop ends with three dots, and this is right
DIGIT = 0.475  # the width of a digit, when the height of a line of text is 1


def is_narrow(node):
    """Has the view less space than its digits need?"""
    left, top, right, bottom = node["box"]
    lines = node["text"].split("\n")
    return right - left < max(len(re.findall(r"\d", line)) for line in lines) * DIGIT * 0.95 * (bottom - top) / len(lines)


def is_centred(rows):
    """A message that is whole has the same free space above and below. When it is too long, it begins at the top and its end is missing."""
    drawn = [place for place, row in enumerate(rows) if differs(row)]
    return bool(drawn) and abs(drawn[0] - (len(rows) - 1 - drawn[-1])) <= 15


def without_corner(row):
    """A row of pixels without its ends, when an end is the picture behind the round corner of the widget and not the ground of the widget."""
    pixels = [row[start:start + 4] for start in range(0, len(row), 4)]
    ground = Counter(pixels).most_common(1)[0][0]
    while pixels and max(abs(one - two) for one, two in zip(pixels[-1], ground)) > 4:
        pixels.pop()
    start = next((place for place, pixel in enumerate(pixels) if max(abs(one - two) for one, two in zip(pixel, ground)) <= 4), 0)
    return b"".join(pixels[start:])


def fill_corner(rows):
    """The rows of a view that ends in the upper right corner of the widget, with the ground of the widget in place of the picture behind the round corner.

    From the top down each row has less of that picture. So a row that has more of it than the one above it has something else too, for example a
    sign that is cut by the edge. From there on nothing is filled.
    """
    ground, filled, before = Counter(row[start:start + 4] for row in rows for start in range(0, len(row), 4)).most_common(1)[0][0], list(rows), len(rows[0])
    for place, row in enumerate(rows):
        start = len(row)
        while start and max(abs(one - two) for one, two in zip(row[start - 4:start], ground)) > 4:
            start -= 4
        behind = len(row) - start
        if not behind or behind > before:
            break
        filled[place], before = row[:start] + ground * (behind // 4), behind
    return filled


def touches(rows, id):
    """Does something in the view touch its edge? Then it is not whole. The field of the refresh sign is higher than its text and ends in the round
    corner of the widget, so above and below it is looked at without the corner, and at the sides only in the middle of the height."""
    if id == "refresh":
        rows = fill_corner(rows)
    edges, middle = [rows[0], rows[-1]], rows
    if id in ("refresh", MESSAGE):
        edges, middle = [without_corner(row) for row in edges], rows[len(rows) // 4:len(rows) * 3 // 4]
    if id in ("minutes", "refresh"):
        size = len(rows[0])
        for side, inner in ((0, 4), (size - 4, size - 8)):
            edge, beside = (b"".join(row[start:start + 4] for row in middle) for start in (side, inner))
            # A whole letter can end exactly here. Its last pixels are pale then, and those of a letter that is cut are as dark as the ones beside them
            if strength(edge) > strength(beside) * 0.75:
                edges.append(edge)
    return any(edge and differs(edge) for edge in edges)


def cut(app, name, found=None):
    """The texts of the widget that are not whole or that cover each other.

    Letters that are cut touch the upper or the lower edge of their view. The left and the right edge can be touched by a whole number too, but
    not in the view with the minutes, which has free space there. When something is wrong, the judged picture is saved with this name.
    """
    found, raw = one_moment(app, name, found)
    crop, bad = cut_out(raw), []
    if not found:
        raise Fail("the widget is on the home screen", "it is not there")
    texts = [node for node in found if node["text"]]
    for node in texts:
        rows = crop(node["box"])
        if not rows or not rows[0]:
            continue  # not visible
        if (touches(rows, node["id"]) or node["id"] not in (*NAMES, "minutes", "refresh") and is_narrow(node)
                or node["id"] == MESSAGE and not is_centred([without_corner(row) for row in rows])):
            bad.append(f"{node['id']} {node['text']!r} {node['box']}")
    for place, one in enumerate(texts):
        bad += [f"{one['text']!r} over {two['text']!r}" for two in texts[place + 1:] if cross(one["box"], two["box"])]
    if bad:
        save_picture(app.device.out / f"{name}.png", raw)
    return bad


def luminance(colour):
    parts = [part / 255 / 12.92 if part <= 10 else ((part / 255 + 0.055) / 1.055) ** 2.4 for part in colour[:3]]
    return 0.2126 * parts[0] + 0.7152 * parts[1] + 0.0722 * parts[2]


def contrast(rows):
    """The light of the ground from 0 to 1, and how well the text can be read: 1 is not at all, 21 is black on white, and 4.5 is the least for small text."""
    colours = Counter(row[start:start + 4] for row in rows for start in range(0, len(row), 4))
    ground = luminance(colours.most_common(1)[0][0])
    return ground, max((max(ground, text) + 0.05) / (min(ground, text) + 0.05) for text in map(luminance, colours))


def dark(app, site):
    """Android changes to the dark theme and back. The ground of every text changes too, and every text can be read."""
    device = app.device
    serve(site, STOP, answer(*LINES))
    before = device.night()
    seen = {}
    try:
        device.shell("cmd uimode night no")
        add(app)
        expect_minutes(app, SHOWN, "when it is new")
        for theme, night in (("light", "no"), ("dark", "yes"), ("light again", "no")):
            # The shell of Android 10 may not change the theme ("Night mode locked"), and only root may
            device.shell(f"{'su 0 ' if device.api == 29 else ''}cmd uimode night {night}")
            if device.night() != night:
                raise Skip(f"Android did not change its theme to {theme}")
            time.sleep(3)
            if device.api < 31:  # the colours change with the next drawing of the widget, in up to a minute
                name = next(node["box"] for node in views(app) if node["text"])
                device.wait(lambda: (contrast(picture(device)(name))[0] < 0.15) == (night == "yes"), 75)
            shot = f"widget-dark-{theme.replace(' ', '-')}"
            found, raw = one_moment(app, shot)
            crop = cut_out(raw)
            save_picture(device.out / f"{shot}.png", raw)
            rows = {f"{node['id']} {node['text']!r}": contrast(crop(node["box"])) for node in found if node["text"]}
            ground = {name: "dark" if light < 0.15 else "light" if light > 0.5 else round(light, 2) for name, (light, _) in rows.items()}
            same = set(ground.values())
            seen[theme] = same.pop() if len(same) == 1 else ground, len(rows) > 8, {name: round(value, 1) for name, (_, value) in rows.items() if value < 4.5}
    finally:
        device.shell(f"{'su 0 ' if device.api == 29 else ''}cmd uimode night {before}")
    expected = {"light": ("light", True, {}), "dark": ("dark", True, {}), "light again": ("light", True, {})}
    return seen == expected, f"theme: (background, has texts, texts that are hard to read) {expected}", seen


def words(app):
    """All that the widget shows and says."""
    return " ".join(f"{node['text']} {node['name']}" for node in views(app))


def language(app, site):
    """The user changes the language of the app in its settings. The widget changes too: the stop, the messages and the names for TalkBack."""
    device = app.device
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    seen = {}

    def look(name, title, cyrillic):
        to_home(app)
        device.wait(lambda: read(app)["stop"] == title, 20)
        seen[name] = read(app)["stop"], bool(re.search("[а-яА-Я]", words(app))), len(minutes(app)) in (3, 4)
        serve(site, STOP, "[]")
        time.sleep(6)
        refresh(app)
        device.wait(lambda: read(app)["message"], 20)
        message = read(app)["message"]
        seen[f"{name}, no vehicles"] = "a message" if message and bool(re.search("[а-яА-Я]", message)) == cyrillic else repr(message)
        serve(site, STOP, answer(*LINES))
        time.sleep(6)
        refresh(app)
        expect_minutes(app, SHOWN, f"in {name}")

    def choose_language(value):
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        change(app, open_settings(app, [LANGUAGE]), LANGUAGE, value)
        leave_settings(app)
    choose_language(LANGUAGE[3])
    look("English", "PL. ORLOV MOST", False)
    choose_language(LANGUAGE[2])
    look("Bulgarian", "ПЛ. ОРЛОВ МОСТ", True)
    expected = {"English": ("PL. ORLOV MOST", False, True), "English, no vehicles": "a message",
                "Bulgarian": ("ПЛ. ОРЛОВ МОСТ", True, True), "Bulgarian, no vehicles": "a message"}
    return seen == expected, f"language: (stop, Cyrillic letters, all lines that fit) {expected}", seen


# The size

def first_size(app):
    """The columns and the rows of a new widget. The home screen of Android 7 has five narrow columns, and the widget needs four of them."""
    return (4, 2) if app.device.api < 26 else (3, 2)


SIZES = {"smallest": (2, 1), "wide": (4, 1), "narrow and tall": (2, 3), "largest": (4, 3)}  # columns and rows on the first page
MANY = (("76", BUS, 4, 16, 31), ("4", TROLLEY, 6, 18, 27), ("11", TROLLEY, 9, 10), ("204", BUS, 12, 25), ("N1", BUS, 44, 104), ("11", TRAM, 57, 88),
        ("M1", METRO, 101, 115), ("184", BUS, 120))
TIMES = {"timeRemaining": SIZES, "timeBoth": ("smallest", "largest"), "timeArrival": ("wide", "smallest", "largest")}  # each one has its own look


def gets_wider_to_the_left(box, wanted, screen, step):
    """Has the widget no place on its right side for this width, and more place on its left side?

    The step is rounded, so a widget that just fits can seem some pixels too wide. The left side of a widget at the left end can not go anywhere.
    """
    return box[0] + wanted > screen + step // 2 and box[0] > screen - box[2]


def resize(app, box, now, new):
    """Press long on the widget with this box and pull its frame. The sizes are in columns and rows. The home screen takes the nearest size.

    Return the views of the widget.
    """
    device, found = app.device, []

    def drawn():
        found[:] = views(app)
        return any(node["id"] in ("item", MESSAGE) for node in found)
    for side, handles in enumerate((("widget_resize_right_handle", "widget_resize_left_handle"), ("widget_resize_bottom_handle", "widget_resize_top_handle"))):
        if now[side] == new[side]:
            continue
        length = box[side + 2] - box[side]
        step = (length + 40) // now[side]
        wanted = length + (new[side] - now[side]) * step
        # On Android 7 the widget is at the right end of the screen
        backwards = side == 0 and gets_wider_to_the_left(box, wanted, max(node["box"][2] for node in nodes(device)), step)
        for _ in range(3):  # the home screen can miss a long press while it is busy
            middle = [(box[0] + box[2]) // 2, (box[1] + box[3]) // 2]
            device.shell("input swipe {0} {1} {0} {1} 900; sleep 0.8".format(*middle))
            grip = next((node["box"] for node in nodes(device) if node["id"] == handles[backwards]), None)
            start = [(grip[0] + grip[2]) // 2, (grip[1] + grip[3]) // 2] if grip else [*middle[:side], box[side + (0 if backwards else 2)], *middle[side + 1:]]
            end = list(start)
            end[side] += (wanted - (box[side + 2] - box[side])) * (-1 if backwards else 1)
            if not grip:
                device.screenshot("widget-no-handle")
            how = "draganddrop" if 26 <= device.api < 37 else "swipe"  # with a long press Android 7 lifts the whole widget
            device.shell(f"input {how} {start[0]} {start[1]} {end[0]} {end[1]} 700; sleep 0.8")
            close_frame(device)
            device.shell("input keyevent KEYCODE_HOME; sleep 0.8")
            if not device.wait(drawn, 15):
                raise Fail(f"the widget is there after its size is changed to {new}", device.screen())
            box = found[0]["box"]
            if abs(box[side + 2] - box[side] - wanted) < step / 2:
                break
            print(f"NOTE  the widget did not get its size {new}, handle seen: {bool(grip)}", flush=True)
            if grip and box[side + 2] - box[side] == length:  # no room there, for example the widget is in the last row. So pull its other end
                backwards = not backwards
        if box[side + 2] - box[side] == length:
            device.screenshot("widget-no-new-size")
            raise Fail(f"the home screen changes the size of the widget from {now} to {new}", f"it stays {length} pixels, the frame has a handle: {bool(grip)}")
    if not found and not device.wait(drawn, 15):
        raise Fail(f"the widget is there after its size is changed to {new}", device.screen())
    return found


def use_settings(app, **values):
    """Write the settings of the app while it is not running."""
    close(app)
    app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" />' + "".join(
        f'<string name="{name}">{value}</string>' for name, value in values.items())))


def sizes(app, site):
    """The user makes the widget small, wide, tall and large. The lines come in the right order, and no text is cut or covered."""
    serve(site, STOP, answer(*MANY))
    add(app)
    app.device.wait(lambda: minutes(app), 20)
    problems, boxes, now, box = {}, {}, first_size(app), views(app)[0]["box"]
    for kind, names in TIMES.items():
        use_settings(app, timeType=kind)
        for name in names:
            found = resize(app, box, now, SIZES[name])
            now, box = SIZES[name], found[0]["box"]
            boxes[name] = box[2] - box[0], box[3] - box[1]
            lines = [line for line, *_ in read(app, found)["lines"]]
            # The lines that come first are in it, and they are by number
            wrong = [] if lines and lines == [line for line, *_ in by_number(MANY[:len(lines)])] else [f"lines {lines}"]
            if wrong:
                app.device.screenshot(f"widget-sizes-{name}-{kind}-lines")
            bad = cut(app, f"widget-sizes-{name}-{kind}", found) + wrong
            if bad:
                problems[f"{name}, {kind}"] = bad
    show = "{} different sizes, problems {}".format
    return not problems and len(set(boxes.values())) == len(SIZES), show(len(SIZES), {}), f"{show(len(set(boxes.values())), problems)} (width and height: {boxes})"


def message_sizes(app, site):
    """There is no internet. The message about it is whole also in the small sizes, in both languages."""
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    seen, now, box = {}, first_size(app), views(app)[0]["box"]
    with offline(app.device):
        for code in ("en", "bg"):
            use_settings(app, appLanguage=code)
            found = resize(app, box, now, (3, 2))
            refresh(app)
            if not app.device.wait(lambda: re.search("(?i)internet|интернет", read(app)["message"]), 20):
                raise Fail("a message about the internet", read(app))
            now, box = (3, 2), found[0]["box"]
            for name in ("wide", "smallest"):
                found = resize(app, box, now, SIZES[name])
                now, box = SIZES[name], found[0]["box"]
                bad = cut(app, f"widget-sizes-message-{name}-{code}-judged", found)
                seen[f"{name}, {code}"] = f"cut {bad}" if bad else "whole", read(app, found)["message"]
                app.device.screenshot(f"widget-sizes-message-{name}-{code}")
    good = {whole for whole, _ in seen.values()} == {"whole"}
    good &= (seen["smallest, en"][1], seen["smallest, bg"][1]) == ("No internet", "Няма интернет")
    return good, "every message is whole, and the smallest size has No internet and Няма интернет", seen


def error_sign(app, site):
    """A load by itself fails. In landscape the smallest widget has no title and no time, so a sign says that the arrivals are old."""
    device = app.device
    serve(site, STOP, PACE["one line, near"][2])
    add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    device.tap(id="arrivals_widget_live")  # it loads each minute
    resize(app, views(app)[0]["box"], first_size(app), SIZES["smallest"])

    def sign():
        found = views(app)
        if any(node["id"] == "header" for node in found):
            raise Skip("the smallest widget has a title in landscape, so it needs no sign")
        return [node["name"] for node in found if node["id"] == "error"], minutes(app), cut(app, "widget-sizes-error-judged", found)
    with home_rotates(app), device.kept("system accelerometer_rotation", "system user_rotation"):
        with offline(device):
            if not device.wait(lambda: '"errors":1' in app.read(WIDGETS).decode().replace("&quot;", '"'), 60 + LATE):
                raise Fail("a load without internet fails", app.read(WIDGETS).decode()[-300:])
            turn(device, 1)
            time.sleep(3)
            device.screenshot("widget-sizes-error")
            old, lines, bad = sign()
            turn(device, 0)
            time.sleep(3)
        refresh(app)
        expect_minutes(app, [("4", 6)], "when the internet is back")
        turn(device, 1)
        time.sleep(3)
        new = sign()[0]
        turn(device, 0)
    show = "the sign {}, line {}, cut {}, the sign after a good load {}".format
    good = len(old) == 1 and re.fullmatch(r"Няма интернет, Информация към \d\d:\d\d", old[0]) and [line for line, _ in lines] == ["4"] and not bad and not new
    return bool(good), show(["Няма интернет, Информация към HH:MM"], ["4"], [], []), show(old, [line for line, _ in lines], bad, new)


TALK = {"bg": ("Автобус", "Трамвай", "Метро", "Тролейбус", "минут", "идва най-скоро"), "en": ("Bus", "Tram", "Metro", "Trolleybus", "minute", "comes first")}


def talkback(app, site):
    """TalkBack says the type, the number and the minutes of every line, and which one comes first, in both languages, also in the narrow widget that has no pictures."""
    rows = by_number([("11", BUS, 6, 16), ("11", TRAM, 4), ("4", TROLLEY, 9, 12), ("M1", METRO, 11)])
    serve(site, STOP, answer(*rows))
    add(app)
    app.device.wait(lambda: minutes(app), 20)
    seen, now, box = {}, first_size(app), views(app)[0]["box"]
    for name, size in (("normal", (4, 3)), ("narrow", (2, 3))):
        for code, (*types, word, soonest) in TALK.items():
            use_settings(app, appLanguage=code)
            refresh(app)
            time.sleep(3)
            found = resize(app, box, now, size)
            now, box, said = size, found[0]["box"], []
            for item in (node for node in found if node["id"] == "item" and node["box"][2] > node["box"][0]):
                parts = [node["name"] or node["text"] for node in found if node["id"] != "item" and inside(node["box"], item["box"])]
                said.append(item["name"] or " ".join(part for part in parts if part))
            said = [text for text in said if text]
            good = [re.search(rf"(?i)^{types[kind - 1]} {number}\b.*\b({next_one}|{next_one - 1})\b[\d, ]* {word}", text)
                    for (number, kind, next_one, *_), text in zip(rows, said)]
            if len(said) < len(rows) or not all(good) or [text.endswith(soonest) for text in said] != [row[2] == 4 for row in rows]:
                seen[f"{name}, {code}"] = said
            time.sleep(4)
    return not seen, "every line has its type, its number and its minutes, and the soonest one is said", f"widgets with other descriptions: {seen}"


# The app

def has_task(device):
    """True when Android keeps a screen of the app, open or only written down. The next start then opens this screen and not the start screen."""
    return bool(re.search(rf"Hist\s+#\d+: ActivityRecord\{{\S+ u0 {re.escape(PACKAGE)}/", device.shell("dumpsys activity activities")))


def forget_task(app):
    """The user closes the app in the list of the open apps.

    In this order: Android starts the app again for an update of its widget. When the task goes away 0.1 s after that, this new process ends before
    it is ready, and Android 15 still waited 10 s for it: 2 of 15 taps on the widget opened nothing in that time
    """
    device = app.device
    app.leave()
    for number in re.findall(rf"taskId=(\d+): {re.escape(PACKAGE)}/", device.shell("am stack list")):
        device.shell(f"am stack remove {number}")
    # Android 7 has no such command, and Android 8 wants the number of a stack with more apps in it. There the user goes back until the app is closed
    if not device.wait(lambda: not has_task(device), 3):
        device.shell(ICON)
        device.wait(lambda: PACKAGE in device.focus(), 20)
        for _ in range(6):
            time.sleep(3)  # the home screen opens over the start screen
            device.shell("input keyevent KEYCODE_BACK")
            if device.wait(lambda: not has_task(device), 3):
                break
        else:
            raise Fail("Android keeps no screen of the app after it was closed", device.shell("dumpsys activity activities | grep Hist")[:600])
    app.stop_in_background()


ARRIVALS = "ArrivalsWidgetStationActivity"  # the arrivals that are opened from the widget


def open_stop(app, site):
    """A tap on the widget opens the arrivals of its stop, also the next one a moment after the first. "Back" and a tap on the icon of the app lead to a
    home screen, never to an empty one.

    The icon opens the home screen, and not the arrivals that the user opened from the widget before.
    """
    device, seen = app.device, {}
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")

    def tap_widget():
        device.tap(id="arrivals_widget_line")
        device.wait_screen(ARRIVALS, 20)

    def where():
        """The name of the screen, when it has something on it."""
        time.sleep(2)
        device.wait(lambda: PACKAGE in device.focus() and device.screen() == "Sofbus24", 15)  # on a slow machine the app comes after some seconds
        if PACKAGE not in device.focus():
            return "Android"
        return device.screen() if device.screen() != "Sofbus24" or app.tabs() else "an empty screen"
    forget_task(app)
    tap_widget()
    seen["the stop"] = " ".join(device.texts("vb_time_station_caption")).startswith("ПЛ. ОРЛОВ МОСТ")
    seen["its vehicles"] = len(device.texts("vb_time_item_vehicle_caption"))
    device.shell("input keyevent KEYCODE_BACK")
    seen["back"] = where()
    forget_task(app)
    tap_widget()
    app.leave()
    device.shell(ICON)
    seen["the icon after the widget"] = where()
    to_home(app)
    tap_widget()
    device.shell("input keyevent KEYCODE_BACK")
    seen["back when the app was open"] = where()
    # The first tap starts the app and the screen under the arrivals. Its loading may not open a home screen over the arrivals of the second tap
    seen["the next tap"] = {}
    for pause in (0, 0.3, 0.6, 1, 1.5, 2.5, 4, 6):
        to_home(app)
        forget_task(app)
        device.tap(id="arrivals_widget_line")
        time.sleep(pause)
        device.shell("input keyevent KEYCODE_HOME")
        device.tap(id="arrivals_widget_line")
        device.wait(lambda: device.screen() == ARRIVALS, 20)
        time.sleep(4)  # a home screen would come over them in this time
        seen["the next tap"][pause] = device.screen()
    expected = {"the stop": True, "its vehicles": 4, "back": "Sofbus24", "the icon after the widget": "Sofbus24",
                "back when the app was open": "Sofbus24", "the next tap": dict.fromkeys(seen["the next tap"], ARRIVALS)}
    return seen == expected, expected, seen


def old_number(app, site):
    """The new stations have another number for the stop. The widget and the app say so. When the site still has vehicles, they are shown."""
    device, seen = app.device, {}
    serve(site, STOP, answer(*LINES))
    add(app)
    expect_minutes(app, SHOWN, "when it is new")
    close(app)
    app.write(STATIONS, app.change(app.read(STATIONS), [("update SOF_STAT set STAT_NUMBER = 9876 where STAT_NUMBER = ?", (STOP,))]))
    refresh(app)
    time.sleep(2)
    seen["with vehicles"] = wait_minutes(app, SHOWN)[0]
    serve(site, STOP, "[]")
    time.sleep(6)
    refresh(app)
    device.wait(lambda: read(app)["message"], 20)
    seen["the widget"] = all(part in read(app)["message"] for part in ("ПЛ. ОРЛОВ МОСТ", STOP, "е променен")) or read(app)["message"]
    device.tap(id="arrivals_widget_text")
    device.wait_screen(ARRIVALS)
    device.wait(lambda: any(STOP in view["text"] and "е променен" in view["text"] for view in device.views()), 15)
    texts = [view["text"] for view in device.views() if STOP in view["text"] and len(view["text"]) > 40]
    seen["the app"] = any("е променен" in text for text in texts) or texts
    expected = dict.fromkeys(seen, True)
    return seen == expected, f"the number is changed: {expected}", seen


FAVOURITES = [(STOP, "HOME"), ("682", "WORK")]


def backup(app, site):
    """A backup in English is restored in the Bulgarian app, and then the settings are reset. The widget follows, and the favourites stay."""
    device, seen = app.device, {}
    serve(site, STOP, answer(*LINES))
    app.start()
    app.set_favourites(FAVOURITES)
    add(app)
    expect_minutes(app, SHOWN, "when it is new")

    def look(name, title):
        device.wait_screen("Sofbus24")
        time.sleep(SETTLE)
        to_home(app)
        device.wait(lambda: read(app)["stop"] == title, 15)
        shown = read(app)["stop"]
        time.sleep(6)
        refresh(app)
        time.sleep(2)
        seen[name] = shown, wait_minutes(app, SHOWN)[0], app.favourites()
    try:
        use_settings(app, appLanguage="en")
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        app.export()
        use_settings(app, appLanguage="bg")
        refresh(app)
        if not device.wait(lambda: read(app)["stop"] == "ПЛ. ОРЛОВ МОСТ", 15):
            raise Fail("the widget is in Bulgarian before the restore", read(app))
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        app.restore("sofbus24_backup.sofbus24")
        device.wait(lambda: device.screen() != "Sofbus24", 10)  # the restart
        look("the English backup", "PL. ORLOV MOST")
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        app.menu(MENU_SETTINGS)
        device.wait_screen("Preferences")
        device.tap(id="action_pref_reset")
        device.tap(id="android:id/button1")
        if not device.find(text="(?s).*(restart|рестарт).*"):
            raise Fail("the app asks for a restart after the reset", device.screen())
        device.tap(id="android:id/button1")
        device.wait(lambda: device.screen() != "Preferences", 10)
        look("the reset", "ПЛ. ОРЛОВ МОСТ")
    finally:
        device.shell(f"rm -f {DOWNLOADS}/sofbus24_backup*")
    expected = {"the English backup": ("PL. ORLOV MOST", True, FAVOURITES), "the reset": ("ПЛ. ОРЛОВ МОСТ", True, FAVOURITES)}
    return seen == expected, f"after: (stop, arrivals, favourites) {expected}", seen


def update(app, options):
    """The live version has favourites. The new version is installed over it, and the user adds a widget before he opens the app."""
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    device = app.device
    with fake_site(app, options) as site:
        serve(site, STOP, answer(*LINES))
        app.fresh(apk=options.old_apk, auto_update=False)
        app.start()
        time.sleep(SETTLE)
        app.set_favourites(FAVOURITES)
        app.start()
        time.sleep(SETTLE)
        app.leave()
        if 31 <= device.api <= 33:
            # A user installed the live version long ago, and the home screen was started since then. Not after the update: is the widget there then?
            restart_home(device)
            time.sleep(5)
        device.install(options.fake_apk)
        open_setup(app)
        offered = device.texts("arrivals_widget_setup_number")
        device.tap(id="arrivals_widget_setup_number", text=STOP)
        device.tap(id="arrivals_widget_setup_save")
        app.wait_left()
        close_frame(device)
        to_home(app)
        good = wait_minutes(app, SHOWN)[0]
        device.screenshot("widget-update-added")
        after = [app.favourites()]
        device.shell(ICON)
        device.wait_screen("Sofbus24")
        time.sleep(SETTLE)
        after.append([(number, name) for (number, name) in app.favourites()])
        shown = device.texts("favourites_item_station_name")
    show = "the settings of the widget offer {}, arrivals {}, favourites after the widget and after a start {}, on the screen {}".format
    expected = show(["1287", "0682"], True, [FAVOURITES] * 2, [name for _, name in FAVOURITES])
    actual = show(offered, good, after, shown)
    return actual == expected, expected, actual


def next_update(options):
    """The widget is on the home screen already, and the next version of the app is installed over this one. It still shows arrivals."""
    def check(app, site):
        serve(site, STOP, answer(*LINES))
        add(app)
        expect_minutes(app, SHOWN, "when it is new")
        old = app.device.shell(f"pm path {PACKAGE}")
        serve(site, STOP, answer(("84", BUS, 3), ("5", TROLLEY, 7)))
        app.device.install(options.fake_apk)  # the same APK, but Android puts it in a new folder, as it does with every update
        moved = app.device.shell(f"pm path {PACKAGE}") != old
        time.sleep(10)
        to_home(app)
        app.device.screenshot("widget-next-update-after")
        shown = bool(read(app)["lines"])
        if shown:
            refresh(app)
        good, seen = wait_minutes(app, [("84", 3), ("5", 7)])
        show = "the app is in a new folder {}, the widget shows lines after the update {}, after its button {}".format
        return moved and shown and good, show(True, True, [("84", 3), ("5", 7)]), show(moved, shown, seen)
    return check


def remove(app):
    """The user removes the widget."""
    pull_away(app, lambda: views(app)[0]["box"])


def pull_away(app, place):
    """Pull the thing at this place of the home screen to the word "Remove" at the top. "place" gives its box."""
    device = app.device
    to_home(app)
    box = place()
    x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2

    def finger(what, right, down, pause):
        if device.api < 30:  # these versions have no command for one part of a gesture, but the emulator has
            device.run("emu", "event", "mouse", str(right), str(down), "0", "0" if what == "UP" else "1")
        else:
            device.shell(f"input motionevent {what} {right} {down}")
        time.sleep(pause)
    for number in range(1, 4):  # the home screen can miss a long press, or give no look at the screen while the finger is down
        for what, down, pause in (("DOWN", y, 1.2), ("MOVE", y - 60, 0.3), ("MOVE", y - 200, 0.5)):
            finger(what, x, down, pause)
        target = device.find(id="delete_target_text", limit=5)
        if target:
            break
        finger("UP", x, y - 200, 1)
        if number == 3:
            raise Fail("the launcher shows Remove", "it does not")
        print(f"NOTE  the home screen did not show Remove, try {number}", flush=True)
        to_home(app)
        box = place()  # the finger can have moved it
        x, y = (box[0] + box[2]) // 2, (box[1] + box[3]) // 2
    end = (target[0] + target[2]) // 2, (target[1] + target[3]) // 2
    for part in (0.3, 0.6, 0.9, 1):
        finger("MOVE", round(x + (end[0] - x) * part), round(y - 200 + (end[1] - y + 200) * part), 0.2)
    time.sleep(0.5)
    finger("UP", *end, 0)


def remove_widget(app, site):
    """The user removes the widget. Then the site gets no more questions, and no alarm of the widget waits."""
    serve(site, STOP, PACE["one line, near"][2])
    number = add(app, STOP, "Тролейбус 4")
    expect_minutes(app, [("4", 6)], "when it is new")
    app.device.tap(id="arrivals_widget_live")  # it loads each minute
    waiting = app.device.wait(lambda: alarms(app), 10)
    remove(app)
    if not app.device.wait(lambda: not widgets(app), 10):
        raise Fail("the widget is removed", f"Android still has the widgets {widgets(app)}")
    time.sleep(3)
    left, asked = alarms(app), len(questions(site))
    time.sleep(95)
    kept = bool(re.search(rf'name="(live_\w+_)?{number}"', app.read(WIDGETS).decode()))
    show = "an alarm before {}, alarms after {}, questions in 95 seconds {}, saved data {}".format
    expected, actual = show(True, 0, 0, False), show(waiting, left, len(questions(site)) - asked, kept)
    return actual == expected, expected, actual


with_old = functools.partial(with_site, oldest=24)  # the messages of the widget are its own views, so adb can read them on every version
ALL = {"widget-add": with_old(add_widget), "widget-lines": with_old(several_lines), "widget-order": with_old(order), "widget-dash": with_old(dash), "widget-live-dot": with_old(live_dot), "widget-choose-later": with_old(choose_later), "widget-refresh": with_old(refresh_button),
       "widget-countdown": with_old(countdown), "widget-network": with_old(network), "widget-network-two": with_old(network_two),
       "widget-network-alone": with_old(network_alone),
       "widget-live": with_old(live_mode), "widget-pace": with_old(pace_of(PACE_OFF, False)),
       "widget-pace-live": with_old(pace_of(PACE, True)), "live-hour": with_old(live_hour), "widget-pace-locked": with_old(pace_locked), "widget-slept": with_old(slept), "widget-early-alarm": with_old(early_alarm), "widget-unlock": with_old(unlock_quickly), "widget-closed": with_old(closed), "widget-saver": with_old(saver),
       "widget-force-stop": with_old(force_stop), "widget-rotate": with_old(rotate), "widget-dark": with_old(dark),
       "widget-language": with_old(language), "widget-sizes": with_old(sizes), "widget-sizes-message": with_old(message_sizes),
       "widget-sizes-error": with_old(error_sign), "widget-talkback": with_old(talkback), "widget-open": with_old(open_stop),
       "widget-old-number": with_old(old_number), "widget-backup": with_old(backup), "widget-update": update,
       "widget-next-update": lambda app, options: with_old(next_update(options))(app, options),
       "widget-remove": with_old(remove_widget)}
