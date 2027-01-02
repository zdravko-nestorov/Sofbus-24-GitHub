"""The checks of single screens: the restart, a start during a backup, the rotation of the nearby lines, the side menu of a tablet, the largest font, long names,
the names for TalkBack, and the lines with more or fewer than two routes.

A dump lists two views that cover each other by their left edge, so every box is compared with every other one.
"""
import contextlib
import json
import re
import time
import xml.etree.ElementTree as ET

from app import DOWNLOADS, HOME_VEHICLES, ICON, PACKAGE, SETTINGS, SETTLE, TAB_FAVOURITES, TAB_SCHEDULE, TAB_SEARCH, WAITING_STATIONS, preferences
from closest import turn
from daily import MENU_CLOSEST, go_to_sofia, number_of
from device import SCREEN_FILE, Fail, Skip
from fakesite import FAVOURITE, with_site
from pages import LARGEST, MENU_INFORMATION, boxes, cross
from start import START, steps

STOP = "1287"
LONGEST_STOP = "2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"
VEHICLES_IN_MENU = "Линии на ЦГМ"  # not in the menu of a tablet
LINE_TABS = {"BUS": "schedule_bus_tab", "TROLLEY": "schedule_trolley_tab", "TRAM": "schedule_tram_tab"}
WHEELS = "droidtrans_vehicle_types", "droidtrans_vehicle_numbers", "droidtrans_directions", "droidtrans_stations"
SMALL_PHONE, TABLET, SMALL_TABLET = ("720x1280", 320), ("1600x2560", 320), ("1200x1920", 320)  # 360, 800 and 600 dp wide


# The screen

def restart_home(device):
    """Start the home screen of Android again."""
    device.shell("am force-stop $(cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME "
                 "| tail -1 | cut -d/ -f1); input keyevent KEYCODE_HOME")


def nodes(device):
    """All views with their class, the mark "chosen" and the box of their parent. device.views() does not give these."""
    raw = device.shell(f"rm -f {SCREEN_FILE}; uiautomator dump {SCREEN_FILE} > /dev/null 2>&1; cat {SCREEN_FILE}")
    if not raw.endswith("</hierarchy>"):
        return []
    return [{"id": node.get("resource-id", "").split("/")[-1], "text": node.get("text", ""), "name": node.get("content-desc", ""),
             "class": node.get("class", "").split(".")[-1], "box": [int(number) for number in re.findall(r"\d+", node.get("bounds"))],
             "clickable": node.get("clickable") == "true", "chosen": node.get("selected") == "true", "checked": node.get("checked") == "true", "leaf": len(node) == 0}
            for node in ET.fromstring(raw).iter("node")]


def inside(box, frame):
    return frame[0] <= box[0] and frame[1] <= box[1] and box[2] <= frame[2] and box[3] <= frame[3]


def wait_nodes(device, id, limit=20):
    """The views of the screen, when a view with this id is there."""
    found = []

    def look():
        found[:] = nodes(device)
        return any(node["id"] == id for node in found)
    if not device.wait(look, limit):
        raise Fail(f"{id} is on the screen", f"it is not there, the screen is {device.screen()}")
    return found


def covers(found):
    """The pairs of texts and buttons that cover each other, by their ids."""
    seen = [node for node in found if node["leaf"] and (node["text"] or node["clickable"])]
    return {tuple(sorted((one["id"], two["id"]))) for i, one in enumerate(seen) for two in seen[i + 1:] if cross(one["box"], two["box"])}


@contextlib.contextmanager
def screen_size(app, size, density):
    """The screen of another device. At the end the emulator has the size and the rotation that it had before.

    Android remembers a rotation for every size and writes it in user_rotation some time after a change of the size.
    """
    device = app.device
    rotation = device.shell("settings get system user_rotation")

    def stays():
        device.shell(f"settings put system user_rotation {rotation}")
        time.sleep(2)
        return device.shell("settings get system user_rotation") == rotation
    before = {kind: re.search(r"Override \w+: (\S+)", device.shell(f"wm {kind}")) for kind in ("size", "density")}
    device.shell(f"wm size {size}; wm density {density}")
    device.wait(stays, 20)
    try:
        yield
    finally:
        app.stop()
        for kind, old in before.items():
            device.shell(f"wm {kind} {old[1] if old else 'reset'}")
        restart_home(device)  # it keeps the grid of the other size until it is started again
        if not device.wait(lambda: stays() and stays(), 30):
            raise Fail(f"user_rotation is {rotation} again", device.shell("settings get system user_rotation"))


def lines_drawn(device, box, gap=5):
    """The number of lines of text in a view. The little sign over Й is nearer to its letter than two lines are."""
    rows = [any(max(row[colour::4]) - min(row[colour::4]) > 40 for colour in range(3)) for row in device.pixels(box, border=0)]
    text = [y for y, drawn in enumerate(rows) if drawn]
    return bool(text) + sum(after - before > gap for before, after in zip(text, text[1:]))


# The restart

def process(app):
    return app.device.shell(f"pidof {PACKAGE}")


def restarted(app, old):
    """Is the old process gone, and which screens did the app open after that? One restart opens the start screen and the home screen.

    The old version used an alarm: Android 16 opened the home screen by itself with the old data, and the alarm opened all again 5 seconds later.
    """
    app.device.wait(lambda: process(app) not in ("", old) and app.device.screen() == "Sofbus24", 30)
    time.sleep(2 * SETTLE)
    created = "wm_on_create_called" if app.device.api > 28 else "wm_create_activity"  # the older versions do not write the first one
    return old not in process(app).split() and app.device.screen() == "Sofbus24", [screen for event, screen in steps(app) if event == created]


def wait_message(app, *parts):
    """Wait for a message with one of these parts. Return the part."""
    found = []

    def look():
        text = " ".join(app.device.texts("message", limit=0))
        found.extend(part for part in parts if part in text)
        return found
    if not app.device.wait(look, 90):
        if not app.device.has_network():
            raise Skip("the emulator has no network")
        raise Fail(f"a message with '{parts[0]}'", f"no message, the screen is {app.device.screen()}")
    return found[0]


def restart_update(app, options):
    """The user takes the newer stops in the screen "Information" and says yes to the restart. The app starts one time and has them."""
    from fakesite import newer_stations  # fakesite needs start, and look needs it too
    with newer_stations(app, options):
        return restart_with_new_stops(app, options)


def restart_with_new_stops(app, options):
    device = app.device
    app.fresh(apk=options.fake_apk, auto_update=False)
    app.start()
    app.menu(MENU_INFORMATION["bg"])
    device.wait_screen("About")
    device.tap(id="action_about_update_db")
    if wait_message(app, "добавите новите спирки", "няма налично обновление") != "добавите новите спирки":
        raise Skip("the server has no newer stops")
    device.tap(id="android:id/button1")
    wait_message(app, "да рестартирате")
    new, old = app.read(WAITING_STATIONS), process(app)
    device.shell("logcat -b events -c")
    device.tap(id="android:id/button1")
    running, opened = restarted(app, old)
    installed = app.stations() == app.stations(new)
    show = "a new process shows the home screen {}, opened screens {}, with the new stops {}".format
    return running and installed and opened == [START, "Sofbus24"], show(True, [START, "Sofbus24"], True), show(running, opened, installed)


def restart_restore(app, options):
    """The backup has the English language, and the app is Bulgarian. After the restore it starts one time and stays English."""
    device = app.device

    def use(language):
        app.stop()
        app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'))
        app.start()
        time.sleep(SETTLE)
    app.fresh(auto_update=False)
    try:
        use("en")
        app.export()
        use("bg")
        old = process(app)
        device.shell("logcat -b events -c")
        app.restore("sofbus24_backup.sofbus24")
        running, opened = restarted(app, old)
        languages = [app.saved(SETTINGS).get("appLanguage")]
        app.start()
        time.sleep(SETTLE)
        languages.append(app.saved(SETTINGS).get("appLanguage"))
    finally:
        device.shell(f"rm -f {DOWNLOADS}/sofbus24_backup*")
    show = "a new process shows the home screen {}, opened screens {}, its language {}, after one more start {}".format
    expected = True, [START, "Sofbus24"], "en", "en"
    return (running, opened, *languages) == expected, show(*expected), show(running, opened, *languages)


def backup_mode(app, options):
    """The user opens the app while Android makes a backup of it. Then the app has no application object of its own.

    The process of the backup stands still for 2 seconds, because a backup of this app ends in less than one.
    """
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    time.sleep(SETTLE)
    app.leave()  # Android makes no backup of an app that was stopped by force
    time.sleep(3)
    app.stop_in_background()
    transport = re.search(r"\* (\S+)", device.shell("bmgr list transports"))
    enabled = "currently enabled" in device.shell("bmgr enabled")
    if not transport:
        raise Skip("Android has no place for a backup")
    try:
        local = "com.android.localtransport/.LocalTransport" if device.api >= 26 else "android/com.android.internal.backup.LocalTransport"
        device.shell(f"bmgr enable true; bmgr transport {local}; logcat -b events -c")
        if device.api < 26:  # Android 7 first makes the new place for backups ready, and takes no backup during that
            time.sleep(10)
        device.shell(f"(bmgr backupnow {PACKAGE} > /data/local/tmp/bmgr.txt 2>&1 &); for i in $(seq 200); do p=$(pidof {PACKAGE}) && break; sleep 0.02; done; "
                     f"run-as {PACKAGE} kill -STOP $p; {ICON}; sleep 2; run-as {PACKAGE} kill -CONT $p; sleep 6")
        log = device.shell("logcat -d -b events -v brief")
    finally:
        device.shell(f"bmgr transport {transport[1]}; bmgr enable {str(enabled).lower()}")
    started = re.search(rf"am_proc_start.*?\[0,(\d+),\d+,{re.escape(PACKAGE)},backup,", log)
    if device.api >= 28:
        opened = started and re.search(rf"wm_on_create_called\(\s*{started[1]}\)", log)
    else:  # Android 7 writes only that the screen was sent to a process. The process of the backup must still be the last one that was started
        until = re.split(rf"am_restart_activity.*{re.escape(PACKAGE)}", log)
        processes = re.findall(rf"am_proc_start.*{re.escape(PACKAGE)},(\w+),", until[0])
        opened = len(until) > 1 and processes[-1:] == ["backup"]
    if not opened:
        raise Skip(f"the backup ended before the app was opened, or did not start. bmgr says: {device.shell('cat /data/local/tmp/bmgr.txt')[-200:]}")
    crash = re.search(rf"am_crash.*{re.escape(PACKAGE)}.*", log)
    show = "opened during a backup: crash {}, screen {}".format
    return not crash and device.screen() == "Sofbus24", show("none", "Sofbus24"), show(crash[0][-120:] if crash else "none", device.screen())


# The nearby lines

def wheels(device):
    """The pictures of the four wheels. They do not give their text to adb. The search for the position covers them for some seconds."""
    found = {}

    def look():
        found.update(boxes(device))
        return all(id in found for id in WHEELS)
    if not device.wait(look, 20):
        raise Fail("the four wheels are on the screen", f"they are not there, the screen is {device.screen()}")
    return [b"".join(device.pixels(found[id][0])) for id in WHEELS]


def still(device, limit=20):
    """The pictures of the wheels when they do not move any more: two times the same."""
    seen = [wheels(device)]

    def stands():
        seen.append(wheels(device))
        return same(seen[-1], seen[-2])
    if not device.wait(stands, limit):
        raise Fail(f"the wheels stand still after {limit} seconds", "they still move")
    return seen[-1]


def same(one, two):
    """The pictures are the same: less than 1 of 100 bytes is different. Without a graphics card the same background can be drawn
    with a difference of 4 of 255, which nobody sees. Another text makes a difference of more than 200."""
    return all(len(a) == len(b) and (a == b or sum(abs(x - y) > 16 for x, y in zip(a, b)) < len(a) / 100) for a, b in zip(one, two))


def droidtrans_rotate(app, options):
    """The user chooses another line and turns the phone twice. The choice stays, and the refresh finds the closest line again."""
    device = app.device
    app.fresh(auto_update=False, home=HOME_VEHICLES)
    go_to_sofia(app)
    app.start()
    device.wait_screen("DroidTrans")
    time.sleep(SETTLE)
    device.tap(id="action_droidtrans_reset")  # the first line can be from the position before
    time.sleep(2)
    closest = still(device)
    device.screenshot("look-droidtrans-rotate-step-1-closest")
    for id in WHEELS[:2]:
        device.swipe_up(device.find(id=id))
        still(device)
    chosen = still(device)
    device.screenshot("look-droidtrans-rotate-step-2-chosen")
    if same(chosen, closest):
        raise Fail("a swipe chooses another line", "the wheels show the same line")
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 1)
        device.screenshot("look-droidtrans-rotate-step-3-landscape")
        turn(device, 0)
        time.sleep(2)
        kept = same(still(device), chosen)
        device.screenshot("look-droidtrans-rotate-step-4-portrait")
        device.tap(id="action_droidtrans_reset")
        time.sleep(2)
        again = same(still(device), closest)
    show = "the chosen line after two rotations {}, the closest line after a refresh {}".format
    return kept and again, show(True, True), show(kept, again)


# The side menu

def menu_rows(device):
    return [text for text in device.texts("navigation_drawer_list_text") if text]


def menu_tablet(app, options):
    """The menu of a small tablet with the largest font in a small part of the screen, so the user has to scroll it. Every row has its text."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    device.tap(id="android:id/home")
    phone = []
    for _ in range(4):
        phone += [row for row in menu_rows(device) if row not in phone]
        app.swipe_menu(up=True)
    expected = [row for row in phone if row != VEHICLES_IN_MENU]
    if len(expected) != len(phone) - 1:
        raise Fail(f"the menu of a phone has the row {VEHICLES_IN_MENU}", phone)

    wrong, seen = [], []
    with screen_size(app, *SMALL_TABLET), device.kept("system font_scale"):
        device.shell(f"settings put system font_scale {LARGEST}")
        app.start()
        device.shell("wm size 1200x700")  # the running app knows that it is on a tablet
        time.sleep(SETTLE)
        device.tap(id="android:id/home")
        for up in (True, True, True, False, False, False):
            rows = menu_rows(device)
            seen += [row for row in rows if row not in seen]
            first = expected.index(rows[0]) if rows and rows[0] in expected else 0
            if not rows or rows != expected[first:first + len(rows)]:
                wrong.append(rows)
            app.swipe_menu(up)
    missing = [row for row in expected if row not in seen]
    return (not wrong and not missing, f"every row of {expected}",
            f"rows that are never there: {missing}, screens with a missing row: {wrong[:1]}" if wrong or missing else "every row")


# The largest font

def compare_fonts(app, show_screen, text, *sizes):
    """Open the screen with the normal and with the largest font. Only the texts are bigger.

    text is the id of a text that must grow. sizes are (id, side): the margins and the pictures that stay as they are.
    """
    device = app.device
    sides = {"left": lambda box: box[0], "right": lambda box: box[2], "width": lambda box: box[2] - box[0], "height": lambda box: box[3] - box[1]}
    seen = []
    with device.kept("system font_scale"):
        for scale in ("1.0", LARGEST):
            app.stop()
            device.shell(f"settings put system font_scale {scale}")
            show_screen(app)
            found = wait_nodes(device, text)
            first = {node["id"]: node["box"] for node in reversed(found)}
            missing = [id for id, _ in sizes if id not in first]
            if missing:
                raise Fail(f"{', '.join(missing)} on the screen", f"not there with the font {scale}")
            # The height of one line, because a long text fills the screen with both fonts
            seen.append(([sides[side](first[id]) for id, side in sizes], sides["height"](first[text]) / max(1, lines_drawn(device, first[text])), covers(found)))
        app.stop()
    (normal, small, before), (large, big, after) = seen
    show = "the texts are bigger {}, " + ", ".join(f"{id} {side} {{}}" for id, side in sizes) + ", texts and buttons that cover each other: {}"
    return (big > small and large == normal and not after - before,
            show.format(True, *normal, "none"), show.format(big > small, *large, sorted(after - before) or "none"))


def font(show_screen, text, *sizes):
    def check(app, options):
        app.fresh(auto_update=False)
        return compare_fonts(app, show_screen, text, *sizes)
    return check


def show_lines(app):
    app.start()
    app.open_tab(TAB_SCHEDULE)


def show_search(app):
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search(STOP)


def show_closest(app):
    go_to_sofia(app)
    app.start()
    app.menu(MENU_CLOSEST)


def show_information(app):
    app.start()
    app.menu(MENU_INFORMATION["bg"])


def show_arrivals(app):
    app.start()
    app.open_tab(TAB_FAVOURITES)
    app.device.tap(**FAVOURITE)
    app.device.wait_screen("VirtualBoardsTime")


def with_long_name(app, site):
    """The site has one vehicle that goes to the stop with the longest name."""
    number, name = LONGEST_STOP
    site.write("good.json", json.dumps({"1": {"id": 1, "name": "94", "ext_id": "A94", "type": 1, "route_name": name, "last_stop": f"TB{number}",
                                              "details": [{"t": 5, "ac": True, "wheelchairs": True, "bikes": False}]}}))
    app.start()
    app.set_favourites([(STOP, "TEST")])


def font_arrivals(app, site):
    with_long_name(app, site)
    return compare_fonts(app, show_arrivals, "vb_time_item_vehicle_caption", ("vb_time_item_image_vehicle", "width"),
                         ("vb_time_item_image_vehicle", "height"), ("vb_time_station_caption", "left"))


# Long names

def picture_size(device):
    """The width and the height of a screenshot."""
    for _ in range(3):  # now and then Android gives nothing
        raw = device.run("exec-out", "screencap").stdout[:8]
        if len(raw) == 8 and any(raw):
            return int.from_bytes(raw[:4], "little"), int.from_bytes(raw[4:], "little")
        time.sleep(1)
    raise Fail("a picture of the screen", f"{len(raw)} bytes")


def on_picture(device, box):
    """The place of a view on the screenshot. Android 7 and 8 draw a changed screen in the middle of the real one, as large as it fits, and the
    screenshot has the size of the real one. Also returns how much smaller it is."""
    sizes = [tuple(map(int, size)) for size in re.findall(r"size: (\d+)x(\d+)", device.shell("wm size"))]
    if len(sizes) < 2 or sorted(picture_size(device)) != sorted(sizes[0]):
        return box, 1
    (width, height), (wide, high) = sizes
    scale = min(width / wide, height / high)
    left, top = (width - wide * scale) / 2, (height - high * scale) / 2
    return [round(edge * scale + start) for edge, start in zip(box, (left, top, left, top))], scale


def lines_of_name(app, id, text):
    """The number of lines that the first view with this id and text has on the screen."""
    box = app.device.find(id=id, text=f"(?i).*{re.escape(text)}.*")
    if not box:
        raise Fail(f"'{text}' is on the screen", f"it is not there, the screen has {app.device.texts(id, limit=0)[:3]}")
    app.device.screenshot(f"look-names-{id}")
    place, scale = on_picture(app.device, box)
    return lines_drawn(app.device, place, 5 * scale)


def names_lines(app, options):
    """The longest direction of all lines, on a small phone and on a tablet. It has up to 3 lines, so it is whole."""
    app.fresh(auto_update=False)
    kind, line, name = app.query(app.bundled, "select VEHI_TYPE, VEHI_NUMBER, VEHI_DIRECTION from SOF_VEHI order by length(VEHI_DIRECTION) desc")[0]
    seen = []
    for size in (SMALL_PHONE, TABLET):
        with screen_size(app, *size):
            show_lines(app)
            find_line(app, kind, line)
            seen.append(lines_of_name(app, "schedule_item_vehicle_direction", name))
    show = f"the direction of {kind} {line} ({len(name)} letters) has {{}} lines on a small phone and {{}} on a tablet".format
    # 3 on the tablet: it shows the lines in columns, a column is narrower than the small phone, and the app gives a direction up to 3 lines
    return seen == [2, 3], show(2, 3), show(*seen)


def names_arrivals(app, site):
    """The longest name of a last stop in the arrivals, on a small phone."""
    with_long_name(app, site)
    with screen_size(app, *SMALL_PHONE):
        show_arrivals(app)
        seen = lines_of_name(app, "vb_time_item_vehicle_direction", LONGEST_STOP[1])
    show = "the longest name has {} lines in the arrivals".format
    return seen == 2, show(2), show(seen)


# TalkBack

def talkback_names(app, options):
    """The pictures that can be tapped have a name, in both languages. The menu says which home screen is chosen."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    app.set_favourites([(STOP, "TEST"), LONGEST_STOP])  # one stop alone has no button for the order
    expected = {"bg": ["Превключване", "Сортиране", "Настройки", "Избран"], "en": ["Toggle", "Sort", "Settings", "Selected"]}
    seen, nameless = {}, set()
    for language in expected:
        app.stop()
        app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'))
        app.start()
        app.open_tab(TAB_FAVOURITES)
        found = wait_nodes(device, "favourites_item_settings")
        nameless |= {node["id"] for node in found if node["clickable"] and node["leaf"] and node["class"].startswith("Image") and not node["name"]}
        names = {node["id"]: node["name"] for node in found}
        device.tap(id="android:id/home")
        menu = wait_nodes(device, "navigation_drawer_list_text")
        chosen = [node["name"] for node in menu if node["id"] == "navigation_drawer_list_home_img" and node["name"]]
        seen[language] = [names.get(f"favourites_item_{button}", "") for button in ("expand", "reorder", "settings")] + (chosen or [""])
    show = "names {}, buttons without a name: {}".format
    return seen == expected and not nameless, show(expected, "none"), show(seen, sorted(nameless) or "none")


def talkback_tabs(app, options):
    """The inner tabs of the timetables say which one is chosen."""
    device = app.device
    app.fresh(auto_update=False)
    show_lines(app)

    def chosen():
        time.sleep(1.5)
        return [node["id"] for node in wait_nodes(device, "schedule_bus_tab") if node["chosen"] and re.match(r"schedule_\w+_tab$", node["id"])]
    seen, tabs = [chosen()], ("trolley", "tram", "metro", "bus")
    for tab in tabs:
        device.tap(id=f"schedule_{tab}_tab")
        seen.append(chosen())
    expected = [[f"schedule_{tab}_tab"] for tab in ("bus", *tabs)]
    return seen == expected, expected, seen


# The routes of a line

def find_line(app, kind, line):
    """Search for a line in the timetables. Return the box of its name."""
    device = app.device
    device.tap(id=LINE_TABS[kind])
    device.tap(id="schedule_vehicle_search")
    device.type(line)
    row = device.find(text=rf"\D+ {line}", id="schedule_item_vehicle_caption")
    if not row:
        raise Fail(f"{kind} {line} is in the list", f"the list has {device.texts('schedule_item_vehicle_caption', limit=0)[:3]}")
    return row


def is_part(one, two):
    """All stops of the first route are in the second one, in the same order."""
    rest = iter(two)
    return all(stop in rest for stop in one)


def routes(app, kind, line):
    """The different routes of a line in the APK. A route that is a part of another one is left out."""
    found = {}
    for direction, stop in app.query(app.bundled, f"""select v.VEST_DIRECTION, s.STAT_NUMBER from SOF_VEST v
            join SOF_VEHI h on h.PK_VEHI_ID = v.FK_VEST_VEHI_ID join SOF_STAT s on s.PK_STAT_ID = v.FK_VEST_STAT_ID
            where h.VEHI_TYPE = '{kind}' and h.VEHI_NUMBER = '{line}' order by v.VEST_DIRECTION, v.PK_VEST_ID"""):
        found.setdefault(direction, []).append(stop)
    every = list(found.values())
    return [one for i, one in enumerate(every)
            if not any(is_part(one, two) and (one != two or j < i) for j, two in enumerate(every) if i != j)]


def still_page(device, good, limit=30):
    """(the tabs in the bar, the first stops of the page), when the title of the chosen tab is good and two reads in a row are the same, else None.

    A tab is its title, its box and the mark that it is chosen.
    """
    last = [None, None]

    def read():
        found = nodes(device)
        bar = [(next((node["text"] for node in found if node["text"] and inside(node["box"], tab["box"])), tab["name"]), tab["box"], tab["chosen"])
               for tab in sorted((node for node in found if node["class"].endswith("Tab")), key=lambda node: node["box"][0])]
        stops = [number_of(node["text"]) for node in found if node["id"] == "pt_item_station_number" and node["text"]][:3]
        chosen = [title for title, _, mark in bar if mark]
        return (bar, stops) if stops and len(chosen) == 1 and good(chosen[0]) else None

    def still():
        last[:] = last[1], read()
        return last[1] is not None and last[0] == last[1]
    return last[1] if device.wait(still, limit) else None


def open_line(app, kind, line):
    """Open the stops of a line on its first route. Gives the number of its routes."""
    app.fresh(auto_update=False)
    show_lines(app)
    app.device.tap_box(find_line(app, kind, line))
    tabs = len(app.device.texts("text1"))
    app.device.tap(id="android:id/text1")
    app.device.wait_screen("PublicTransport")
    time.sleep(2)
    return tabs


def swipe_routes(app, options):
    """A swipe with the finger to the left opens another route of the line, and a swipe back opens the one before it. Each has its own stops.

    A slow computer can miss a swipe or make it late, so there are up to 3 tries. Their number is in the result.
    """
    device = app.device
    known = routes(app, "TRAM", "22")
    open_line(app, "TRAM", "22")
    width, height = (max(box[side] for view in boxes(device).values() for box in view) for side in (2, 3))
    page, tries, right = still_page(device, lambda title: True), [], []
    if not page:
        raise Fail("the first route is open", "it is not, or the page does not stand still")
    for start, end in ((88, 12), (12, 88)):
        before, page = next(title for title, _, mark in page[0] if mark), None
        for number in range(1, 4):
            # 0.8 seconds over 76% of the screen: Android turns the page after 60%, also without speed. In a quick swipe a slow computer makes
            # only a few steps, the last one too early, and the page goes back
            device.shell(f"input swipe {width * start // 100} {height * 2 // 3} {width * end // 100} {height * 2 // 3} 800")
            page = still_page(device, lambda title: title != before, 10)
            if page:
                break
        if not page:
            raise Fail("another route after a swipe", f"still {before} after 3 swipes, tries before: {tries}")
        tries.append(number)
        right.append(page[1] in [route[:len(page[1])] for route in known])
    show = "the page changes after a swipe and after a swipe back, with the stops of a route: {}".format
    return right == [True, True], show([True, True]), show(right) + f" (tries: {tries})"


def line_routes(kind, line):
    """Make a check: the line has one tab for each of its routes, and every tab starts with the stops of its route."""
    def check(app, options):
        device = app.device
        expected = routes(app, kind, line)
        tabs = open_line(app, kind, line)
        shown, titles, wanted = [], [], None
        for tab in range(tabs):
            found = still_page(device, lambda title: wanted in (None, title))
            if not found:
                raise Fail(f"the tab {wanted or 'of the first page'} is chosen", "it is not, or the page does not stand still")
            bar, stops = found
            place = next(i for i, (_, _, mark) in enumerate(bar) if mark)
            device.screenshot(f"look-routes-{kind.lower()}{line}-step-{tab + 1}")
            shown.append(stops)
            titles.append(bar[place][0])
            if tab == tabs - 1:
                if place != len(bar) - 1:
                    raise Fail(f"{tabs} tabs", f"there is one more after {titles}")
                break
            if place == len(bar) - 1:
                raise Fail(f"{tabs} tabs", f"no tab after {titles}")
            wanted = bar[place + 1][0]
            device.tap_box(bar[place + 1][1])
        good = len(shown) == len(expected) and all(page and page == route[:len(page)] for page, route in zip(shown, expected))
        show = f"{kind} {line} has {{}} tabs, their first stops are {{}}".format
        return good, show(len(expected), [route[:2] for route in expected]), show(tabs, [page[:2] for page in shown]) + f" (the chosen tabs: {titles})"
    return check


def directions_landscape(app, options):
    """A phone in landscape has no place for the 6 directions of tram 22, so Android shows them as a list. The bar keeps the
    name of the chosen direction after a swipe, after the list was open, and after another direction was chosen in it."""
    device = app.device
    app.fresh(auto_update=False)
    show_lines(app)
    device.tap_box(find_line(app, "TRAM", "22"))
    device.tap(id="android:id/text1")
    device.wait_screen("PublicTransport")
    shown = []

    def bar(step):
        """The direction in the bar. The bar is over the search field."""
        time.sleep(1.5)
        device.screenshot(f"look-directions-{step}")
        found = nodes(device)
        search = next((node["box"][1] for node in found if node["id"] == "pt_search"), 0)
        names = [node for node in found if node["text"].startswith("\u2b95 ") and node["box"][3] <= search]
        shown.append(f"{step}: {' and '.join(node['text'] for node in names) or 'no name'}")
        return names[0]["box"] if names else None

    turn(device, 1)
    try:
        width, height = (max(box[side] for view in boxes(device).values() for box in view) for side in (2, 3))
        bar("start")
        device.shell(f"input swipe {width * 88 // 100} {height * 2 // 3} {width * 12 // 100} {height * 2 // 3} 800")  # see swipe_routes()
        place = bar("swipe")
        if place:
            device.tap_box(place)
            time.sleep(1.5)
            device.screenshot("look-directions-list")
            # The list is a window of its own, so the second row of it is found by its place
            device.shell(f"input tap {(place[0] + place[2]) // 2} {place[3] + (place[3] - place[1]) * 2}")
            place = bar("choice")
        if place:
            device.tap_box(place)
            time.sleep(1.5)
            device.shell("input keyevent KEYCODE_BACK")
            bar("list-closed")
    finally:
        turn(device, 0)
    good = len(shown) == 4 and not any(step.endswith("no name") for step in shown)
    return good, "the bar has the name of the direction after every step", shown


ALL = {"look-restart-update": restart_update, "look-restart-restore": restart_restore, "look-backup-mode": backup_mode, "look-droidtrans-rotate": droidtrans_rotate, "look-menu-tablet": menu_tablet,
       "look-font-lines": font(show_lines, "schedule_item_vehicle_caption", ("schedule_layout", "left"), ("schedule_layout", "right"),
                          ("schedule_item_vehicle_type", "width"), ("schedule_item_vehicle_type", "height")),
       "look-font-search": font(show_search, "vb_item_station_number", ("vb_item_favourite", "width"), ("vb_item_favourite", "height")),
       "look-font-closest": font(show_closest, "cs_list_item_station_caption", ("cs_list_item_favourite", "width"), ("cs_list_item_favourite", "height")),
       "look-font-information": font(show_information, "about_information", ("about_information", "left"), ("about_information", "right")),
       "look-font-arrivals": with_site(font_arrivals),
       "look-names-lines": names_lines, "look-names-arrivals": with_site(names_arrivals),
       "look-talkback-names": talkback_names, "look-talkback-tabs": talkback_tabs,
       "look-directions-landscape": directions_landscape,
       "look-routes-tram22": line_routes("TRAM", "22"), "look-routes-bus802": line_routes("BUS", "802"), "look-routes-swipe": swipe_routes}
