"""The checks. Every check returns (passed, expected, actual) or raises Fail or Skip."""
import base64
import io
import re
import time
import urllib.request
import zipfile

import closest
import cutout
import daily
import data
import fakesite
import keep
import lines
import look
import names
import oldbackup
import pages
import permission
import routes
import settings
import small
import start
import themes
import walk
import widget
from app import CONFIGURATION, FAVOURITES, HOME_VEHICLES, SETTINGS, SETTLE, STATIONS, WAITING_STATIONS
from device import Fail, Skip

STARTS = 4
CLOSEST_STOPS = "Най-близки спирки|Nearest stops"


def location(app, options):
    """The start asks nothing. The user says no on the list of the closest stops, and the app must stay open."""
    app.fresh(location=False)
    app.start()
    app.menu(CLOSEST_STOPS)
    app.device.tap(id="permission_deny_(and_dont_ask_again_)?button")
    if not app.device.find(text="(?i)Настройки|Settings", id="android:id/button1"):
        raise Fail("a message with a button for the settings", f"no message, the screen is {app.device.screen()}")
    if app.granted("FINE") or app.granted("COARSE"):
        raise Fail("the answer for the location is no", "the location is allowed")
    screens = []
    for _ in range(STARTS):
        app.start()
        time.sleep(SETTLE)
        screens.append(app.device.screen())
    return screens == ["Sofbus24"] * STARTS, f"screen Sofbus24 after {STARTS} starts, no question", ", ".join(screens)


def approximate(app, options):
    """The start asks nothing. The user allows only the approximate location on the list of the closest stops."""
    if app.device.api < 31:
        raise Skip(f"API {app.device.api} has no approximate location, it is new in API 31")
    app.fresh(location=False)
    app.start()
    app.menu(CLOSEST_STOPS)
    app.device.tap(id="permission_location_accuracy_radio_coarse")
    app.device.tap(id="permission_allow_foreground_only_button")
    time.sleep(SETTLE)
    screens = []
    for _ in range(2):
        app.start()
        time.sleep(SETTLE)
        screens.append(app.device.screen())
    allowed = f"precise {app.granted('FINE')}, approximate {app.granted('COARSE')}"
    return ((screens, allowed) == (["Sofbus24"] * 2, "precise False, approximate True"),
            "screen Sofbus24 after 2 starts, no question, precise False, approximate True", f"{', '.join(screens)}, {allowed}")


def name_stations(app, new, found):
    """Say in words which database this is."""
    names = {app.stations(app.bundled): "bundled", app.stations(new): "downloaded"}
    return f"{names.get(found, 'other')} {found[0]}" if found[0] else found[1]


def stations(app, options):
    """The downloaded stations are installed on the next start and stay there."""
    with fakesite.newer_stations(app, options):
        app.fresh(apk=options.fake_apk)
        app.start()
        new = app.download_stations()
        seen = []
        for _ in range(STARTS):
            app.start()
            time.sleep(SETTLE)
            seen.append(name_stations(app, new, app.stations()))
    expected = name_stations(app, new, app.stations(new))
    return (seen == [expected] * STARTS,
            f"{expected} after each of {STARTS} starts (in the APK: {app.stations(app.bundled)[0]})", ", ".join(seen))


def server_files(apk):
    """The addresses of the two files of the real server, as they are in the code of the APK."""
    found = {}
    with zipfile.ZipFile(apk) as files:
        for name in files.namelist():
            if name.endswith(".dex"):
                for address, file in re.findall(rb"(https://raw\.githubusercontent\.com/[\w./-]+/(configuration\.xml|sofbus24\.db))", files.read(name)):
                    found[file.decode()] = address.decode()
    return found


def stations_server(app, options):
    """The real server, not the fake one: the app reads its configuration, and both addresses in the APK give good files."""
    app.fresh()
    app.start()
    checked = app.device.wait(lambda: b'name="db_last' in app.read("shared_prefs/application_update.xml"), 60)
    files = {}
    for name, address in server_files(app.apk).items():
        try:
            with urllib.request.urlopen(address, timeout=60) as answer:
                files[name] = answer.read()
        except OSError as error:
            raise Fail(f"the server gives {address}", str(error))
    version = re.search(rb"<NewSofbus24DBVersion>(\d+)<", files.get("configuration.xml", b""))
    count = app.stations(files.get("sofbus24.db", b""))[0]
    show = "the app has read the configuration {}, a version of the stops {}, more than 2000 stops {}".format
    actual = checked, bool(version), count > 2000
    return all(actual), show(True, True, True), show(*actual) + f" ({count})"


def prepare_backup(app):
    """A started app without updates, with one favourite that no older backup file has."""
    app.fresh(auto_update=False)
    app.start()
    time.sleep(SETTLE)
    rows = [("1287", f"TEST {time.strftime('%H%M%S')}")]
    app.set_favourites(rows)
    return rows, app.full_stations()


def restored(app, name, rows, before):
    """Restore the file on a phone without favourites and compare."""
    app.set_favourites([])
    app.start()
    time.sleep(SETTLE)
    app.restore(name)
    app.device.wait(lambda: app.favourites() == rows, 20)
    time.sleep(SETTLE)  # the app starts again by itself
    app.start()
    time.sleep(SETTLE)
    result = app.favourites(), app.stations()[0], app.device.screen()
    expected = rows, before[0], "Sofbus24"
    show = "favourites {}, stations {}, screen {}".format
    return result == expected and app.stations() == before, show(*expected), show(*result)


def backup(app, options):
    """Save a backup and restore it, both with the system file picker."""
    rows, before = prepare_backup(app)
    app.start()
    time.sleep(SETTLE)
    saved = app.export()
    try:
        names = zipfile.ZipFile(io.BytesIO(base64.b64decode(saved))).namelist()
    except (ValueError, zipfile.BadZipFile) as error:
        raise Fail("the backup is a ZIP in Base64", str(error))
    if FAVOURITES not in names or STATIONS in names:
        raise Fail("the backup has the favourites and not the stations", ", ".join(names))
    return restored(app, "sofbus24_backup.sofbus24", rows, before)


def old_backup(app, options):
    """Restore a backup of an old version. It has all the folders of the app, also cache and files."""
    rows, before = prepare_backup(app)
    files = {f"shared_prefs/{name}": app.read(f"shared_prefs/{name}") for name in app.files("shared_prefs")}
    files.update({FAVOURITES: app.favourites_file(rows), "files/old.txt": b"old", "cache/images/old.tmp": b"old"})
    app.upload("old_format.sofbus24", oldbackup.make(files, options.app_repo))
    return restored(app, "old_format.sofbus24", rows, before)


def wrong_file(app, options):
    """A file that is not a backup must change nothing."""
    rows, before = prepare_backup(app)
    settings = app.read(SETTINGS)
    app.upload("wrong_file.sofbus24", b"This is not a backup of the app.\n")
    app.start()
    time.sleep(SETTLE)
    app.restore("wrong_file.sofbus24")
    time.sleep(SETTLE)
    screen = app.device.screen()
    app.start()
    time.sleep(SETTLE)
    result = app.favourites(), app.stations()[0], app.read(SETTINGS) == settings, screen
    expected = rows, before[0], True, "Sofbus24"
    show = "favourites {}, stations {}, same settings {}, screen {}".format
    return result == expected and app.stations() == before, show(*expected), show(*result)


def update(app, options):
    """Install the new APK over the old one. The favourites stay. The new stations are there from the second start.

    The first start is only reported: 4.4.2 saves a wrong version of its stations, so the new APK has to download them again.
    """
    if not options.old_fake_apk:
        raise Skip("it needs --old-fake-apk")
    with fakesite.newer_stations(app, options):
        return update_over(app, options)


def update_over(app, options):
    app.fresh(apk=options.old_fake_apk)
    app.start()
    problem = None
    try:
        new = app.download_stations()
    except Skip as skip:
        new, problem = app.bundled, skip
    app.start()
    time.sleep(SETTLE)
    rows = [("1287", f"TEST {time.strftime('%H%M%S')}")]
    app.set_favourites(rows)
    app.device.install(options.fake_apk)
    seen = []
    for _ in range(STARTS):
        app.start()
        if not problem:  # the new version may download the stations again
            app.device.wait(lambda: app.stations() == app.stations(new) or "sofbus24.db" in app.files("files"), 20)
        time.sleep(SETTLE)
        seen.append(name_stations(app, new, app.stations()))
        if problem and app.device.wait(lambda: "sofbus24.db" in app.files("files"), 20):  # 4.4.2 downloads nothing on Android 7, the new version does
            new, problem = app.read(WAITING_STATIONS), None
    show = "favourites {}, stations from the second start {}, screen {}".format
    expected = show(rows, ", ".join([name_stations(app, new, app.stations(new))] * (STARTS - 1)), "Sofbus24")
    actual = show(app.favourites(), ", ".join(seen[1:]), app.device.screen())
    if problem and actual == expected:
        raise Skip(f"the favourites are kept, but the stations are not checked: {problem}")
    return actual == expected, expected, f"{actual} (first start: {seen[0]})"


def vehicles(app, options):
    """Every line has stops only in its first direction. The screen with the vehicles (DroidTrans) offers no empty direction."""
    app.fresh(auto_update=False, home=HOME_VEHICLES)
    app.start()
    time.sleep(SETTLE)
    app.stop()
    app.write(STATIONS, app.change(app.bundled, [("delete from SOF_VEST where VEST_DIRECTION <> 1", ())]))
    # Without the Metro settings 4.4.2 forgets the version of its stations and copies the bundled ones again
    metro = b'<boolean name="MetroTabVisibility" value="true" /><int name="MetroTabPosition" value="3" /></map>'
    app.write(CONFIGURATION, app.read(CONFIGURATION).replace(b"</map>", metro))
    app.start()
    time.sleep(SETTLE)
    if app.query(app.read(STATIONS), "select count(*) from SOF_VEST where VEST_DIRECTION <> 1") != [(0,)]:
        raise Fail("the test database is still installed", "the app replaced it")
    directions = app.device.find(id="droidtrans_directions")
    stops = app.device.find(id="droidtrans_stations")
    if not directions or not stops or not app.device.has_text_drawn(stops):
        raise Fail("the first direction has stops on the screen", f"no stops, the screen is {app.device.screen()}")
    empty = False
    for _ in range(3):  # a swipe can miss
        app.device.swipe_up(directions)
        time.sleep(3)
        if app.device.screen() != "DroidTrans":
            break
        empty = not app.device.has_text_drawn(stops)
        if empty:
            break
    actual = f"screen {app.device.screen()}, empty direction shown {empty}"
    expected = "screen DroidTrans, empty direction shown False"
    return actual == expected, expected, actual


ALL = {"location": location, "approximate": approximate, "stations": stations, "stations-server": stations_server, "backup": backup,
       "old-backup": old_backup, "wrong-file": wrong_file, "update": update, "vehicles": vehicles,
       "arrivals": daily.arrivals, "favourites": daily.favourites, "schedule": daily.schedule, "search": daily.search,
       "maps": daily.maps, "home-screens": daily.home_screens, "tram8": daily.tram8, "offline": daily.offline,
       "settings-common": settings.part(settings.COMMON, settings.look), "settings-view": settings.part(settings.VIEW, settings.tab_names),
       "settings-stops": settings.part(settings.STOPS, None), "settings-map": settings.part(settings.MAP, settings.radius),
       "settings-markers": settings.part(settings.MARKERS, None), "settings-tabs": settings.tabs, "settings-reset": settings.reset, **closest.ALL, **start.ALL, **permission.ALL,
       **pages.ALL, **data.ALL, **small.ALL, **keep.ALL, **look.ALL, **names.ALL, **cutout.ALL, **fakesite.ALL, **routes.ALL, **lines.ALL, **themes.ALL, **walk.ALL, **widget.ALL}
