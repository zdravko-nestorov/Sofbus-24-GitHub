"""The checks of the data that must stay: the favourites in English, the time of the arrivals, the saved timetables of the old versions, many favourites.

Also the work in the background that ends too late: a check for a new version and the pages of the closest stops.
"""
import math
import re
import time

from app import CONFIGURATION, DOWNLOADS, FAVOURITES, ICON, MENU_BACKUP, MENU_EXPORT, MENU_RESTORE, PACKAGE, SETTINGS, SETTLE, TAB_FAVOURITES, TAB_SCHEDULE, TAB_SEARCH, preferences
from closest import ORLOV, open_list, with_positions
from daily import MOVE_DOWN, RENAME, STOP, number_of, stop_names
from device import Fail, Skip
from fakesite import FAVOURITE, FOUND, LINE_94, NEW_VERSION, with_site

MENU_INFO = "Информация|Information"
UPDATES = {"new version": "action_about_update_app", "new stops": "action_about_update_db"}
SLOW = 6  # seconds before the site answers, enough to leave the screen

# A stop with its own name, with letters that do not come back from Latin, a Latin name and a name with both
NAMES = [("1287", "ПЛ. ОРЛОВ МОСТ"), ("29", "36-ТИ ПОЩЕНСКИ КЛОН"), ("9998", "При Кръстьо, ъгъла"), ("9999", "Home sweet home 5")]

VERSION = "CurrentSofbus24DBVersion"
SCHEDULE = "databases/schedule.db"

MANY = 100
SQL_LOG = "log.tag.SQLiteStatements"  # with VERBOSE Android writes every SQL command of an app that starts after it in the log


def start_with_icon(app):
    """Start the app as the user does. Then a new tap on the icon brings back the screen that was left."""
    app.stop()
    app.device.shell(ICON)
    app.device.wait_screen("Sofbus24")


# A manual check for a new version or for new stops

def update(during):
    """Make a check: the user asks for an update, and the answer comes when the screen Information is not active any more."""
    def check(app, site):
        device = app.device
        site.write("configuration.xml", NEW_VERSION)
        good, seen = "works, the next try has an answer", {}
        for name, button in UPDATES.items():
            site.write("slow-db", str(SLOW))
            start_with_icon(app)
            app.menu(MENU_INFO)
            device.wait_screen("About")
            crashes, asked = len(device.crashes(PACKAGE)), site.asked("configuration.xml")
            device.tap(id=button)
            during(app)
            if site.asked("configuration.xml") > asked:
                raise Skip("the fake site answered before the screen was left")
            if not device.wait(lambda: site.asked("configuration.xml") > asked, 20):
                raise Skip("the app did not ask the fake site")
            time.sleep(3)
            if len(device.crashes(PACKAGE)) > crashes:
                seen[name] = "the app crashed"
                continue
            site.write("slow-db", "0")
            device.shell(ICON)
            device.wait_screen("About")
            device.tap(id=button)
            seen[name] = good if device.find(id="android:id/button[13]", limit=15) else "works, but the next try has no answer"
            # The user closes the message. Android 10 can hide the whole app when it is stopped by force while a message is open and started again at
            # once, as the next round does it. See refuse() in closest.py, no way of a user gives it
            device.shell("input keyevent KEYCODE_BACK")
            time.sleep(1)
        expected = dict.fromkeys(UPDATES, good)
        return seen == expected, expected, seen
    return check


def update_dark(app, site):
    """The theme of Android changes during the check, so Android makes a new screen."""
    device = app.device
    before = device.night()

    def during(_):
        now = device.night()
        device.set_night("no" if now == "yes" else "yes")
    try:
        return update(during)(app, site)
    finally:
        device.set_night(before)


# Favourites

def start_in(app, language):
    app.stop()
    app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'))
    app.start()
    return app.device.texts("favourites_item_station_name")


def button_of(app, number, id):
    """The box of a button of the favourite with this place in the list (from 0)."""
    app.device.texts(id)  # wait for the list
    boxes = [view["box"] for view in app.device.views() if view["id"].endswith(f"/{id}")]
    if len(boxes) <= number:
        raise Fail(f"favourite number {number + 1} is in the list", f"{len(boxes)} favourites on the screen {app.device.screen()}")
    return boxes[number]


def english(app, site):
    """In English the names are shown with Latin letters. A rename, a new order, an open and a restart change no other name in the database."""
    device = app.device
    app.start()
    app.set_favourites(NAMES)
    shown = start_in(app, "en")
    latin = len(shown) == len(NAMES) and not re.search("[а-яА-Я]", "".join(shown))
    rows, steps = [(int(number), name) for number, name in NAMES], {}

    def step(name):
        time.sleep(2)
        now = app.favourite_stops()
        steps[name] = "the same" if now == rows else now

    device.tap_box(button_of(app, 1, "favourites_item_settings"))
    device.tap(text=RENAME)
    device.tap(id="android:id/button1")
    step("OK without a new name")
    device.tap_box(button_of(app, 0, "favourites_item_settings"))
    device.tap(text=RENAME)
    device.type("My%sjob")
    device.tap(id="android:id/button1")
    rows[0] = rows[0][0], "My job"
    step("a new name")
    for number in (1, 2):
        device.tap_box(button_of(app, number, "favourites_item_reorder"))
        device.tap(text=MOVE_DOWN)
        rows[number], rows[number + 1] = rows[number + 1], rows[number]
        step(f"move number {number + 1} down")
    device.tap(**FAVOURITE)
    device.wait_screen("VirtualBoardsTime")
    step("open")
    start_in(app, "en")
    step("a restart")
    bulgarian = start_in(app, "bg")
    step("Bulgarian again")
    show = "Latin letters in English {}, names in the database {}, names in Bulgarian {}".format
    expected = show(True, dict.fromkeys(steps, "the same"), [name for _, name in rows])
    actual = show(latin, steps, bulgarian)
    return actual == expected, expected, actual


TYPED = {"Home%ssweet%shome": "Home sweet home", "'HOME%s<to%sthe%spark>%s5'": "HOME <to the park> 5", "100%%sPARK": "100% PARK"}
SMALL = "При Кръстьо, ъгъла"  # adb cannot type Cyrillic
MOVE_UP = "Нагоре|Up"
BACKUP = "live_names.sofbus24"


def everything(app):
    """The version, the table and all columns of all rows of the favourites."""
    data = app.read(FAVOURITES)
    return [app.query(data, sql) for sql in ("pragma user_version", "select sql from sqlite_master order by name", "select * from favourites order by id")]


def make_live(app, options):
    """The version that the users have now makes five favourites in Bulgarian, gives names to them and saves a backup. Return the names."""
    device = app.device
    app.fresh(apk=options.old_apk, auto_update=False)
    for name in ("READ", "WRITE"):  # the live version asks for it before a backup, up to Android 12
        device.shell(f"pm grant {PACKAGE} android.permission.{name}_EXTERNAL_STORAGE")
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search("128")
    device.texts("vb_item_favourite")  # wait for the list
    views = device.views()
    stars = [view["box"] for view in views if view["id"].endswith("/vb_item_favourite")][:5]
    numbers = [number_of(view["text"]) for view in views if view["id"].endswith("/vb_item_station_number")][:5]
    for star in stars:
        device.tap_box(star)
    app.open_tab(TAB_FAVOURITES)
    for place, text in enumerate(TYPED):
        device.tap_box(button_of(app, place, "favourites_item_settings"))
        device.tap(text=RENAME)
        device.type(text)
        device.tap(id="android:id/button1")
    app.stop()
    app.write(FAVOURITES, app.change(app.read(FAVOURITES), [("update favourites set name = ? where id = ?", (SMALL, numbers[3]))]))
    app.start()
    rows = list(zip(numbers, [*TYPED.values(), SMALL, stop_names(app)[numbers[4]]]))
    if app.favourite_stops() != rows:
        raise Fail(f"the live version has the favourites {rows}", app.favourite_stops())
    save_live(app)
    return [name for _, name in rows]


def save_live(app):
    """Save a backup in the Download folder with the live version. It has its own list of files, not the one of Android."""
    device, path = app.device, f"{DOWNLOADS}/{BACKUP}"
    device.tap(id="android:id/home")
    device.tap(text=MENU_BACKUP)
    device.tap(text=MENU_EXPORT)
    device.tap(text="Download")
    device.tap(id="file_explorer_backup_name")
    device.type(BACKUP.split(".")[0])
    device.shell("input keyevent KEYCODE_BACK")  # the keyboard covers the button. This also goes one folder up
    time.sleep(1)
    if not "".join(device.texts("file_explorer_path")).endswith("/Download"):
        device.tap(text="Download")
    device.tap(text="Запази|Save")
    began, sizes = time.time(), []

    def is_whole():
        """The live version writes a ZIP file here first, then takes the stops out of it, and only then makes the backup from it, as text (Base64)."""
        size, start = (device.shell(f"stat -c %s {path}; head -c 2 {path}").split("\n") + [""])[:2]
        sizes.append((size, start))
        time.sleep(1)
        return start == "UE" and len(sizes) > 1 and sizes[-2] == sizes[-1]  # "UE" is "PK", the start of a ZIP file, in Base64
    if not device.wait(is_whole, 40):
        raise Fail(f"the whole backup is in {path}", f"its sizes and first letters, once in a second: {sizes}")
    print(f"NOTE  the backup of the live version is whole after {time.time() - began:.0f} s: {sizes}", flush=True)
    (device.out / BACKUP).write_bytes(device.file(path))


def live(app, options):
    """The user updates from the live version. All columns of the favourites stay the same: after the update, in both languages, after a restore."""
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    device = app.device
    try:
        names = make_live(app, options)
        app.stop()
        before, seen = everything(app), {}

        def step(name):
            now = everything(app)
            seen[name] = "the same" if now == before else [row for row in now[2] if row not in before[2]] or "different"

        device.install(app.apk)
        step("the update")
        start_in(app, "en")
        step("English")
        for item, place in ((MOVE_DOWN, 3), (MOVE_UP, 4)):
            device.tap_box(button_of(app, place, "favourites_item_reorder"))
            device.tap(text=item)
        time.sleep(2)
        step("moved down and up in English")
        bulgarian = start_in(app, "bg")
        step("Bulgarian")
        app.set_favourites([])
        start_in(app, "en")
        app.list_download(BACKUP)  # only now: Android 7 cleans this list when its program for downloads starts
        app.restore(BACKUP)
        device.wait(lambda: everything(app) == before, 20)
        time.sleep(SETTLE)  # the app starts again by itself
        step("the restore")
        for language in ("en", "bg"):
            restored = start_in(app, language)
            step(f"{language} after the restore")
    finally:
        device.shell(f"rm -f {DOWNLOADS}/{BACKUP}")
    show = "favourites after {}, names in Bulgarian {}, after the restore {}".format
    expected, actual = show(dict.fromkeys(seen, "the same"), names, names), show(seen, bulgarian, restored)
    return actual == expected, expected, actual


def openings(app):
    """How many times the app opens the database with the stops until the favourites are on the screen."""
    device = app.device
    device.shell("logcat -b main -c")
    app.start()
    if not device.texts("favourites_item_station_name"):
        raise Fail("the favourites are on the screen", f"no favourites, the screen is {device.screen()}")
    # Only the lines of this start: Android 11 can keep the old ones after "logcat -c"
    log = device.shell(f"logcat -d -b main -v brief | grep \"SQLiteStatements( *$(pidof {PACKAGE}))\"")
    count = log.count('sofbus24.db: "PRAGMA user_version;"')  # one in every opening
    if not count:
        raise Skip("Android does not write the SQL commands of the app in its log")
    return count


def hundred(app, options):
    """The start with many favourites opens the database with the stops as many times as the start with one."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    stops = app.query(app.bundled, f"select cast(STAT_NUMBER as text), STAT_NAME from SOF_STAT order by STAT_NUMBER limit {MANY}")
    counts = {}
    device.shell(f"setprop {SQL_LOG} VERBOSE")
    try:
        for count in (1, MANY):
            app.set_favourites(stops[:count])
            counts[count] = openings(app)
    finally:
        device.shell(f"setprop {SQL_LOG} ''")
    kept = app.favourites() == stops
    show = f"{MANY} favourites are kept {{}}, the stops are opened {{}} times, with one favourite {{}} times".format
    return (kept, counts[MANY]) == (True, counts[1]), show(True, counts[1], counts[1]), show(kept, counts[MANY], counts[1])


# The arrivals of a stop

def data_time(app, site):
    """The user refreshes the arrivals, and Android stops the app in the background. The screen comes back with the time of the last data."""
    device = app.device
    start_with_icon(app)
    app.open_tab(TAB_SEARCH)
    app.search(STOP)
    device.tap(**FOUND)
    device.wait_screen("VirtualBoardsTime")

    def shown():
        return "".join(device.texts("vb_time_current_time"))
    first, minute = shown(), device.shell("date +%M")
    device.wait(lambda: device.shell("date +%M") != minute, 65)  # the time has no seconds
    device.tap(id="action_vb_time_refresh")
    if not device.wait(lambda: shown() not in ("", first), 20):
        raise Fail("a new time after the refresh", f"still {first}")
    second = shown()
    app.leave_and_return()
    device.wait_screen("VirtualBoardsTime")
    show = "after the app was stopped: {}, vehicles {}".format
    expected, actual = show(second, LINE_94), show(shown(), device.texts("vb_time_item_vehicle_caption"))
    return actual == expected, f"{expected} (the first data: {first})", actual


# The closest stops

def in_order(app, text):
    """The numbers of the stops with this text, the closest first, as the app sorts them."""
    latitude, longitude = map(float, ORLOV.split(","))
    narrower = math.cos(math.radians(latitude)) ** 2  # a degree to the east is shorter than a degree to the north
    return [number for number, in app.query(app.bundled, f"""select STAT_NUMBER from SOF_STAT
        where cast(STAT_NUMBER as text) like '%{text}%' or STAT_NAME like '%{text}%'
        order by (STAT_LATITUDE - {latitude}) * (STAT_LATITUDE - {latitude}) + (STAT_LONGITUDE - {longitude}) * (STAT_LONGITUDE - {longitude})
        * {narrower}""")]


def typing(app):
    """The user types fast in the list of the closest stops. The list has only the stops for the last text, every one once, in order.

    The keys come as from a real keyboard. The one on the screen stays away, because a swipe over it types a letter.
    """
    with app.device.kept("secure show_ime_with_hard_keyboard"):
        app.device.shell("settings put secure show_ime_with_hard_keyboard 0")
        return typed(app)


def typed(app):
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    open_list(app, ORLOV)
    device.tap(id="cs_list_search")
    good, seen = "in order", {}
    texts = "12", "71", "28"
    for text in texts:
        # One command for all keys, so the next key comes while the stops for the first one still load
        first, second = text
        device.shell(f"input keyevent KEYCODE_MOVE_END KEYCODE_DEL KEYCODE_DEL KEYCODE_{first} KEYCODE_{second} KEYCODE_DEL KEYCODE_{second}")
        time.sleep(2)
        stops, seen[text] = in_order(app, text), good
        device.wait(lambda: [number_of(caption) for caption in device.texts("cs_list_item_station_distance", limit=0)][:3] == stops[:3], 10)  # a slow phone
        for _ in range(4):
            shown = [number_of(line) for line in device.texts("cs_list_item_station_distance")]
            start = stops.index(shown[0]) if shown and shown[0] in stops else 0
            if not shown or shown != stops[start:start + len(shown)]:
                seen[text] = f"{shown}, not {stops[start:start + max(len(shown), 5)]}, the field has {device.texts('cs_list_search', limit=0)}"
                break
            left, top, right, bottom = device.find(id="android:id/list")
            height = bottom - top
            device.shell(f"input swipe {(left + right) // 2} {top + height * 3 // 4} {(left + right) // 2} {top + height // 4} 400")
            time.sleep(1)
    expected = dict.fromkeys(texts, good)
    return seen == expected, expected, seen


# The saved timetables of the old versions

HISTORY = "shared_prefs/search_history.xml"


def timetables(app, options):
    """The user updates from the live version, with the setting for the saved timetables on and off. Only their file is deleted, all other data stays."""
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    device, seen = app.device, {}
    for state in ("true", "false"):
        app.fresh(apk=options.old_apk, auto_update=False)
        values = f'<boolean name="automaticUpdate" value="false" /><boolean name="cacheState" value="{state}" /><string name="numberOfDays">60</string>'
        app.write(SETTINGS, preferences(values))
        app.start()
        app.set_favourites(NAMES)
        app.start()
        app.open_tab(TAB_SCHEDULE)
        device.tap(id="schedule_metro_tab")
        device.tap(id="schedule_item_vehicle_caption")
        device.tap(id="android:id/text1")
        device.wait_screen("PublicTransport")
        app.stop()
        if not app.read(SCHEDULE).startswith(b"SQLite"):
            raise Fail(f"the live version makes {SCHEDULE}", "no such database")
        before = everything(app), app.read(HISTORY), app.full_stations()
        device.install(app.apk)
        for _ in range(2):
            app.start()
            time.sleep(2)
        now = everything(app), app.read(HISTORY), app.stations()
        names = "favourites", "history", "stops"
        seen[state] = [name for name, old, new in zip(names, before, now) if old != new], "schedule.db" in app.files("databases"), device.screen()
        if seen[state][0] == ["stops"] and now[2] == app.stations(app.bundled):  # the update can bring newer stops
            seen[state] = [], *seen[state][1:]
    expected = dict.fromkeys(seen, ([], False, "Sofbus24"))
    show = "changed data, the old file is there, screen: {}".format
    return seen == expected, show(expected), show(seen)


def old_stops(app, options):
    """The old version saved the number of the new stops, but their download failed. The update brings the new stops once, and the favourites stay."""
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    app.fresh(auto_update=False)
    app.start()
    version = app.saved(CONFIGURATION)[VERSION]
    app.fresh(apk=options.old_apk, auto_update=False)
    app.start()
    time.sleep(SETTLE)
    if app.stations() == app.stations(app.bundled):
        raise Skip("both versions have the same stops")
    rows = [("1287", f"TEST {time.strftime('%H%M%S')}")]
    app.set_favourites(rows)
    saved = app.read(CONFIGURATION).decode()
    app.write(CONFIGURATION, re.sub(rf'(name="{VERSION}">)\d+', rf"\g<1>{version}", saved).encode())
    app.device.install(app.apk)
    seen, files = [], []
    for _ in range(3):
        app.start()
        time.sleep(SETTLE)
        seen.append(app.stations() == app.stations(app.bundled))
        files.append(app.device.shell(f"run-as {PACKAGE} stat -c '%i %Y' databases/sofbus24.db"))
    show = "new stops after each start {}, the file is copied again {}, favourites {}, saved version {}".format
    result = seen, len(set(files)) > 1, app.favourites(), app.saved(CONFIGURATION)[VERSION]
    expected = [True] * 3, False, rows, version
    return result == expected, show(*expected), show(*result)


def picker_storage(app, options):
    """The live version saves its backup in Download by itself. After the update the user finds the file in the storage of the phone, and gets all favourites back.

    Android 7 does not show such a file under "Downloads", and before Android 10 the picker hides the storage of the phone, if the app does not ask for it.
    """
    if not options.old_apk:
        raise Skip("it needs --old-apk")
    if app.device.api >= 29:
        raise Skip("from Android 10 on the picker shows this file under Downloads, and keep-live restores it from there")
    device, by_touch = app.device, app.device.api == 24  # the picker of Android 7 takes no taps of adb for a file or a folder
    try:
        make_live(app, options)
        app.stop()
        before = everything(app)
        device.install(app.apk)
        app.set_favourites([])
        device.shell("am force-stop com.android.documentsui; pm clear com.android.documentsui")  # it remembers the menu "Show internal storage"
        app.start()
        device.tap(id="android:id/home")
        device.tap(text=MENU_BACKUP)
        device.tap(text=MENU_RESTORE)
        if not device.wait(lambda: "documentsui" in device.focus(), 15):
            raise Fail("the picker opens", device.screen())
        time.sleep(2)
        if not device.find(id="roots_list", limit=2):
            device.tap(description="Show roots")
            time.sleep(2)
        device.screenshot("picker-1-side-menu")
        places = device.texts("title")
        storage = next((place for place in places if re.search(r"SDK|Android|storage", place)), None)
        if not storage:
            raise Fail("the storage of the phone is in the side menu", places)
        device.tap(text=re.escape(storage), id="android:id/title")
        time.sleep(2)
        if device.find(id="roots_list", limit=1):  # on Android 7 the side menu stays open over the files, and Back would close the whole picker
            right, bottom = (max(view["box"][side] for view in device.views()) for side in (2, 3))
            device.shell(f"input tap {right - 40} {bottom // 3}; sleep 1")
        device.tap(text="Download", touch=by_touch)
        time.sleep(2)
        device.screenshot("picker-2-download")
        device.tap(text=re.escape(BACKUP), touch=by_touch)
        app.wait_picker_closed()
        question = " ".join(device.texts("message"))
        device.screenshot("picker-3-question")
        empty = everything(app)[2]
        device.tap(id="android:id/button1")
        device.wait(lambda: everything(app) == before, 20)
        time.sleep(SETTLE)  # the app starts again by itself
        after = everything(app)
        app.start()
        names = device.texts("favourites_item_station_name")
        device.screenshot("picker-4-favourites")
    finally:
        device.shell(f"rm -f {DOWNLOADS}/{BACKUP}; am force-stop com.android.documentsui")
    show = "the question names the file {}, favourites before the restore {}, after it the same as in the live version {}, on the screen {}".format
    expected = show(True, 0, True, [row for row in names if row] if len(names) == len(before[2]) else f"{len(before[2])} names")
    return (BACKUP in question and not empty and after == before and len(names) == len(before[2]), expected, show(BACKUP in question, len(empty), after == before, names))


ALL = {"picker-storage": picker_storage, "keep-old-stops": old_stops, "keep-update-leave": with_site(update(lambda app: app.leave())), "keep-update-dark": with_site(update_dark),
       "keep-english": with_site(english), "keep-live": live, "keep-hundred": hundred, "keep-data-time": with_site(data_time),
       "keep-typing": with_positions(typing), "keep-timetables": timetables}
