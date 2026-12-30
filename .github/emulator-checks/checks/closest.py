"""The checks of the closest stops: the refresh, a missing position, a rotation, the map and a refused location.

Test providers of Android take the place of the GPS and of the network, so a position comes exactly when a check sends it.
"""
import re
import time

from app import ICON, MAP_VIEW, PACKAGE, SETTINGS, preferences
from daily import MENU_CLOSEST, RADIUS, first_in_list, metres
from device import Fail, Skip

ORLOV, OVCHA = "42.689337378,23.3389001392", "42.6826621079,23.2436037379"  # the places of the stops 1287 and 682
PROVIDERS = "gps", "network"
REFUSED = {"bg": "няма разрешение", "en": "does not have a permission"}


def with_positions(check, silence=False):
    """Make a check that sends its own positions. At the end the emulator has its real GPS again.

    Android has a command for it from API 31 on. Before that the GPS of the emulator gives the position, and it repeats the last one all the
    time. So a check that needs silence, that is a time without a position, cannot run there.
    """
    def run(app, options):
        device = app.device
        if device.api < 31:
            if silence:
                raise Skip(f"API {device.api} takes no test positions from adb, and the GPS of the emulator is never silent")
            device.shell("settings put secure location_mode 3")
            return check(app)
        location = device.shell("cmd location is-location-enabled")
        try:
            device.shell("appops set com.android.shell android:mock_location allow")
            # Off and on: Android forgets the last known positions
            device.shell("cmd location set-location-enabled false; cmd location set-location-enabled true")
            for provider in PROVIDERS:
                answer = device.shell(f"cmd location providers add-test-provider {provider}")
                if answer:
                    raise Skip(f"Android makes no test provider {provider}: {answer[-200:]}")
                device.shell(f"cmd location providers set-test-provider-enabled {provider} true")
            return check(app)
        finally:
            for provider in PROVIDERS:
                device.shell(f"cmd location providers remove-test-provider {provider}")
            device.shell(f"appops set com.android.shell android:mock_location default; cmd location set-location-enabled {location}")
    return run


def put(app, place):
    """Send one position of the GPS."""
    if app.device.api < 31:
        if getattr(app.device, "place", None) != place:
            app.device.run("emu", "geo", "fix", *reversed(place.split(",")))
            app.device.place = place
            time.sleep(8)  # the app takes a position from the last 6 seconds for the real one, and the old one must not be so new
        return
    answer = app.device.shell(f"cmd location providers set-test-provider-location gps --location {place} --accuracy 5")
    if answer:
        raise Skip(f"the test provider takes no position: {answer[-200:]}")


def list_is_open(app):
    return app.device.screen().startswith("ClosestStationsList")  # a tablet has ClosestStationsListDialog


def before_request(app, place):
    """Before Android 12 the GPS of the emulator answers at once, so it must have the new position before the app asks."""
    if app.device.api < 31:
        put(app, place)


def open_list(app, place):
    """Open the list from the side menu and send the position while the app waits for it."""
    before_request(app, place)
    app.menu(MENU_CLOSEST)
    if not app.device.wait(lambda: put(app, place) or list_is_open(app), 20):
        raise Fail("the list with the closest stops opens", f"the screen is {app.device.screen()}")


def waits_for_position(app):
    """True when Android has an open request for a position from the app."""
    now = app.device.shell("dumpsys location").split("Historical", 1)[0]
    now = re.split(r"\n\s*(?:Event Log|Location Events|events?):", now, maxsplit=1)[0]
    return any("Request[" in line and PACKAGE in line for line in now.splitlines())


def map_requests(app):
    """The open requests for a position that the map made in Google Play services. Android itself does not show them."""
    text = app.device.shell("dumpsys activity service com.google.android.gms/com.google.android.location.internal.GoogleLocationManagerService")
    if "Request[" not in text:
        raise Skip("Google Play services do not show their requests for a position")
    return re.findall(rf"\d+/{re.escape(PACKAGE)}/\w+ \(\w+\) Request\[@\S+ BALANCED", text)


def processor_time(app):
    """The seconds of processor time of the background tasks of the app."""
    lines = app.device.shell(f"run-as {PACKAGE} sh -c 'cat /proc/$(pidof {PACKAGE})/task/*/stat'").splitlines()
    fields = [line.rsplit(")", 1)[1].split() for line in lines if "(AsyncTask" in line]
    return sum(int(field[11]) + int(field[12]) for field in fields) / 100


def refresh(app):
    """The user refreshes the list and no position comes. The refresh must end, and the list stays."""
    app.fresh(auto_update=False)
    app.start()
    open_list(app, ORLOV)
    app.device.shell("cmd location providers set-test-provider-enabled gps false")
    app.device.tap(id="action_cs_list_refresh")
    waits, before = waits_for_position(app), processor_time(app)
    time.sleep(4)
    busy = processor_time(app) - before > 1
    ends = app.device.wait(lambda: not waits_for_position(app), 15)
    first = first_in_list(app)
    show = "the refresh waits {}, keeps the processor busy {}, ends {}, first stop {}".format
    expected, actual = show(True, False, True, 1287), show(waits, busy, ends, first)
    return actual == expected, expected, actual


def cancel(app):
    """Android knows the last position and no new one comes. "Back" on the loading window opens the list for the last position."""
    app.fresh(auto_update=False)
    app.start()
    put(app, ORLOV)
    time.sleep(6)  # the app does not take a position from the last seconds for the last known one
    app.menu(MENU_CLOSEST)
    app.device.shell("input keyevent KEYCODE_BACK")
    opened = app.device.wait(lambda: list_is_open(app), 15)
    first = first_in_list(app) if opened else None
    show = "the list opens {}, first stop {}".format
    return (opened, first) == (True, 1287), show(True, 1287), show(opened, first)


def turn(device, rotation):
    """Turn the screen (1 is landscape, 0 is portrait) and wait until the app has its new screen.

    Android 11 can put its setting back by itself, for example while its buttons change. Then it is set again. An app that holds the screen does not
    change the setting, so that stays a fault, and the text says what the app asks for.
    """
    device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")
    again = []

    def turned():
        now = device.shell("settings get system user_rotation")
        if now != str(rotation):
            again.append(now)
            device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {rotation}")
            return False
        size = re.search(r"cur=(\d+)x(\d+)", device.shell("dumpsys window displays"))
        return size and (int(size[1]) > int(size[2])) == bool(rotation)
    if not device.wait(turned, 10):
        raise Fail(f"the screen turns to {'landscape' if rotation else 'portrait'}", "it did not turn. " + " ".join(
            re.findall(r"mCurrentAppOrientation=\S+|mLastOrientation=\S+|mUserRotation=\S+", device.shell("dumpsys window"))) + f", the setting was put back {len(again)} times")
    if again:
        print(f"NOTE  Android put the rotation back {len(again)} times", flush=True)
    time.sleep(3)


def rotate(app):
    """The user refreshes the list in a new place, turns the phone, and comes back after Android has stopped the app."""
    device = app.device
    app.fresh(auto_update=False)
    app.stop()
    device.shell(ICON)
    device.wait_screen("Sofbus24")
    open_list(app, ORLOV)
    seen = [first_in_list(app)]
    before_request(app, OVCHA)
    device.tap(id="action_cs_list_refresh")
    device.wait(lambda: put(app, OVCHA) or first_in_list(app) == 682, 15)
    seen.append(first_in_list(app))
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        for rotation in (1, 0):
            turn(device, rotation)
            seen.append(first_in_list(app))
        app.leave_and_return()
        seen.append(first_in_list(app) if device.wait(lambda: list_is_open(app), 20) else device.screen())
    show = "first stop {}, after a refresh in a new place {}, landscape {}, portrait {}, after Android stopped the app {}".format
    return seen == [1287, 682, 682, 682, 682], show(1287, 682, 682, 682, 682), show(*seen)


def tablet(app):
    """The same on the screen of a tablet, where the list is a window over the home screen."""
    app.device.shell("wm size 1600x2560; wm density 320")
    try:
        return rotate(app)
    finally:
        app.stop()
        app.device.shell("wm size reset; wm density reset")


def closed_map(app):
    """The map asks for the position only while it is open."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    open_list(app, ORLOV)
    before = bool(map_requests(app))
    device.tap(id="action_cs_list_map")
    device.wait_screen("ClosestStationsMap")
    during = device.wait(lambda: map_requests(app), 30)
    device.back("ClosestStationsList")
    after = not device.wait(lambda: not map_requests(app), 15)
    show = "the map asks for the position: before {}, open {}, closed {}".format
    return (before, during, after) == (False, True, False), show(False, True, False), show(before, during, after)


def moving_map(app):
    """The user opens the map with a position from half a minute ago, and then the real one comes. The map and the stops move to it."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    rows = app.query(app.bundled, "select STAT_LATITUDE, STAT_LONGITUDE from SOF_STAT")
    put(app, OVCHA)
    time.sleep(35)  # the app takes a position from the last 30 seconds for the real one
    device.tap(id="action_closest_stations_map")
    device.wait_screen("ClosestStationsMap")

    def shows(place):
        """The number of stops in the title is the one for this place. The app and this tool can disagree about a stop on the edge."""
        here = [float(part) for part in place.split(",")]
        away = [metres([float(part) for part in row], here) for row in rows if row[0] and row[1]]
        found = re.search(r": (\d+)$", "".join(device.texts("action_bar_subtitle", limit=1)))
        return bool(found) and sum(a <= RADIUS - 5 for a in away) <= int(found[1]) <= sum(a <= RADIUS + 5 for a in away)

    def dot_in_the_middle():
        """The blue dot of the user is in the middle of the map."""
        box = device.find(description=MAP_VIEW)
        rows = device.pixels(box, border=0.45) if box else []
        blue = sum(abs(row[i] - 66) < 25 and abs(row[i + 1] - 133) < 25 and row[i + 2] > 220 for row in rows for i in range(0, len(row), 4))
        return blue > 100
    old = device.wait(lambda: shows(OVCHA), 20)
    new = device.wait(lambda: put(app, ORLOV) or shows(ORLOV), 40)
    time.sleep(3)  # the map moves slowly to the new place
    middle = device.wait(dot_in_the_middle, 10)
    device.screenshot("closest-map-moves-step-1-map")
    if old and new and not middle and "Authorization failure" in device.shell("logcat -d | grep -m 1 'Authorization failure'"):
        raise Skip("the stops of both places are good. The picture of the map needs an APK with a map key, so it is checked only on the Mac")
    show = "stops of the old place {}, then of the real one {}, the user is in the middle of the map {}".format
    return (old, new, middle) == (True, True, True), show(True, True, True), show(old, new, middle)


def refused(app):
    """The user refused the location for ever. The app names the reason and opens its own page in the settings of Android."""
    device = app.device
    app.fresh(auto_update=False, location=False)
    if device.api < 31:  # no command for it, so the user answers "no" until Android does not ask any more
        for _ in range(4):
            app.start()
            if device.screen() != "GrantPermissionsActivity":
                app.menu(MENU_CLOSEST)
                time.sleep(3)
            if device.screen() != "GrantPermissionsActivity":
                break
            if device.find(id="do_not_ask_checkbox", limit=1):
                device.tap(id="do_not_ask_checkbox")
            device.tap(id="permission_deny_(and_dont_ask_again_)?button")
            time.sleep(2)
    for name in ("FINE", "COARSE") if device.api >= 31 else ():  # without the question, because the app can ask at different moments
        device.shell(f"pm set-permission-flags {PACKAGE} android.permission.ACCESS_{name}_LOCATION user-set user-fixed")
    seen = []
    for language, text in REFUSED.items():
        app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'))
        app.start()
        app.menu(MENU_CLOSEST)
        message = "".join(device.texts("message", limit=15))
        if not message:
            raise Fail("a message that the location is refused", f"no message, the screen is {device.screen()}")
        named = text in message
        device.tap(id="android:id/button1")
        device.wait(lambda: "com.android.settings" in device.focus(), 10)
        page = bool(device.find(text="Sofbus 24|Софбус 24", limit=10)) and "com.android.settings" in device.focus()
        device.shell("am force-stop com.android.settings")  # else its page covers the next start
        seen += [named, page]
    for name in ("FINE", "COARSE"):
        device.shell(f"pm grant {PACKAGE} android.permission.ACCESS_{name}_LOCATION")
    app.start()
    open_list(app, ORLOV)
    seen.append(first_in_list(app))
    show = ("Bulgarian: the text names the permission {}, the button opens the page of the app {}; English: {}, {}; "
            "first stop after the user allows it {}").format
    return seen == [True] * 4 + [1287], show(*[True] * 4, 1287), show(*seen)


ALL = {f"closest-{name}": with_positions(check, silence=name in ("refresh", "cancel")) for name, check in (
    ("refresh", refresh), ("cancel", cancel), ("rotate", rotate), ("tablet", tablet), ("map", closed_map), ("map-moves", moving_map), ("refused", refused))}
