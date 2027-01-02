"""The checks of the closest stops: the refresh, a missing position, a rotation, the map and a refused location.

Test providers of Android take the place of the GPS and of the network, so a position comes exactly when a check sends it.
"""
import re
import time
from pathlib import Path

from app import ICON, MAP_VIEW, PACKAGE, SETTINGS, preferences
from daily import MENU_CLOSEST, RADIUS, first_in_list, metres
from device import Fail, Skip

ORLOV, OVCHA = "42.689337378,23.3389001392", "42.6826621079,23.2436037379"  # the places of the stops 1287 and 682
PROVIDERS = "gps", "network"
STANDING_LIMIT = 4  # seconds. The shortest loading without an answer takes 6
APPROXIMATE_LIMIT = 4000  # metres. The other place of this check is 7800 away
REFUSED = {"bg": "няма разрешение", "en": "does not have a permission"}
PLACES = "/data/local/tmp/places.dex"  # from Places.java, which says how it is built


def test_provider(device, action, provider, *words):
    """Add, set or remove a test provider of Android. Return what went wrong. Android has a command for it from API 31 on. Before that our own small
    program asks Android, as the user "shell", because only that user has the right."""
    if device.api < 31:
        command = f"CLASSPATH={PLACES} app_process / Places {' '.join((action, provider, *words))}"
        said = device.shell(f"su shell sh -c '{command}'" if device.shell("id -u").strip() == "0" else command).strip()
        return "" if said.endswith("done") else said or "no answer"
    if action == "add":
        return (device.shell(f"cmd location providers add-test-provider {provider}")
                or device.shell(f"cmd location providers set-test-provider-enabled {provider} true"))
    if action == "set":
        return device.shell(f"cmd location providers set-test-provider-location {provider} --location {words[0]} --accuracy {words[1]}")
    if action == "off":
        return device.shell(f"cmd location providers set-test-provider-enabled {provider} false")
    return device.shell(f"cmd location providers remove-test-provider {provider}")


def switch_location(device, on):
    if device.api < 31:
        device.shell(f"settings put secure location_mode {3 if on else 0}")
    else:
        device.shell(f"cmd location set-location-enabled {str(on).lower()}")


def with_positions(check):
    """Make a check that sends its own positions. At the end the emulator has its real GPS again."""
    def run(app, options):
        device = app.device
        before = device.shell("settings get secure location_mode").strip() != "0"
        try:
            device.shell("appops set com.android.shell android:mock_location allow")
            if device.api < 31:
                device.run("push", str(Path(__file__).with_name("places.dex")), PLACES)
            # Off and on: Android forgets the last known positions
            switch_location(device, False)
            switch_location(device, True)
            for provider in PROVIDERS:
                answer = test_provider(device, "add", provider)
                if answer:
                    raise Skip(f"Android makes no test provider {provider}: {answer[-200:]}")
            return check(app)
        finally:
            for provider in PROVIDERS:
                test_provider(device, "remove", provider)
            device.shell("appops set com.android.shell android:mock_location default")
            switch_location(device, before)
    return run


def put(app, place, provider="gps", accuracy=5):
    """Send one position, from the GPS if nothing else is said."""
    answer = test_provider(app.device, "set", provider, place, str(accuracy))
    if answer:
        raise Skip(f"the test provider takes no position: {answer[-200:]}")


def list_is_open(app):
    return app.device.screen().startswith("ClosestStationsList")  # a tablet has ClosestStationsListDialog


def open_list(app, place):
    """Open the list from the side menu and send the position while the app waits for it."""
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
    test_provider(app.device, "off", "gps")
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


def never_asks(app, *names):
    """The user refused these permissions for ever. Return False when this Android has no command for it. Then the command says something."""
    return not any([app.device.shell(f"pm set-permission-flags {PACKAGE} android.permission.ACCESS_{name}_LOCATION user-set user-fixed") for name in names])


def refuse(app):
    """The user says "no" until Android does not ask any more. With the approximate location allowed, the same button is to keep only that one."""
    device = app.device
    for _ in range(4):
        app.start()
        if device.screen() != "GrantPermissionsActivity":
            app.menu(MENU_CLOSEST)
            time.sleep(3)
        asked = device.screen() == "GrantPermissionsActivity"
        if asked:
            if device.find(id="do_not_ask_checkbox", limit=1):
                device.tap(id="do_not_ask_checkbox")
            # Android 10 has both buttons in its second question, and the plain one lets it ask again
            for_ever = device.find(id="permission_deny_and_dont_ask_again_button", limit=1)
            device.tap(id="permission_deny_and_dont_ask_again_button" if for_ever else "permission_deny_button")
            time.sleep(2)
        # The app shows its message, and the user closes it. Android 10 can hide the whole app when it is stopped by force while a message is open
        # and started again at once: 4 of 30 such starts on GitHub, with the version before this one too. In all other cases 0 of 120
        if device.find(id="message", limit=3):
            device.shell("input keyevent KEYCODE_BACK")
            time.sleep(1)
        if not asked:
            return


def seconds_to(app, start, ends, place=None, accuracy=20):
    """The seconds from the tap to the end of the loading. The network gives the same position all the time, as for a user who stands still."""
    start()
    began = time.time()
    if not app.device.wait(lambda: (place and put(app, place, "network", accuracy)) or ends(), 20):
        raise Fail("the loading ends in 20 seconds", f"the screen is {app.device.screen()}")
    return time.time() - began


def standing(app):
    """The user stands still in a building: only the network knows the position, and the GPS has one from another place before. The list, its
    refresh and the lines take the position of the network, and they do not wait for the whole time of the loading (8 and 6 seconds).
    The same with the approximate location only: Android moves it by up to 2 km, so the first stop is one of those around. Android 12.0 never answers
    such an app, so the app takes the last known place at once. Without a new position the newest one is used, also when it is not from the GPS."""
    device, seen, wait, far = app.device, [], [], []
    here = tuple(map(float, ORLOV.split(",")))
    places = {number: place for number, *place in app.query(app.bundled, "select STAT_NUMBER, STAT_LATITUDE, STAT_LONGITUDE from SOF_STAT")}

    def loaded():
        return not waits_for_position(app)

    def measure(name, start, ends, place=ORLOV, accuracy=20):
        wait.append((name, seconds_to(app, start, ends, place, accuracy)))
        if wait[-1][1] > STANDING_LIMIT:  # the events there say which positions Android gave to the app, and when
            (device.out / f"closest-standing-{len(wait)}-{name}-location.txt").write_text(
                device.shell("date; cat /proc/uptime; dumpsys location") + "\n" + device.shell("logcat -d -b main -b system | grep -i 'location' | tail -60"))
    for precise in (True, False) if device.api >= 31 else (True,):  # before Android 12 the user cannot choose the approximate location only
        app.fresh(auto_update=False)
        if not precise:
            device.shell(f"pm revoke {PACKAGE} android.permission.ACCESS_FINE_LOCATION")
            if not never_asks(app, "FINE"):
                refuse(app)
            if app.granted("FINE") or not app.granted("COARSE"):
                raise Fail("only the approximate location is allowed", f"precise {app.granted('FINE')}, approximate {app.granted('COARSE')}")
        app.start()
        put(app, OVCHA)
        time.sleep(6)  # the app must not get it as a new one
        accuracy = 20 if precise else 2000
        measure("list", lambda: app.menu(MENU_CLOSEST), lambda: list_is_open(app), accuracy=accuracy)
        if precise:
            seen.append(first_in_list(app))
        else:
            first = first_in_list(app)
            far.append(round(metres(places[first], here)))
            print(f"NOTE  with the approximate location the first stop is {first}, {far[0]} m from the right place", flush=True)
        time.sleep(3)
        measure("refresh", lambda: device.tap(id="action_cs_list_refresh"), loaded, accuracy=accuracy)
        device.back("Sofbus24")
        time.sleep(3)
        measure("lines", lambda: device.tap(id="action_droidtrans"), lambda: device.screen() == "DroidTrans", accuracy=accuracy)
        device.back("Sofbus24")
    app.fresh(auto_update=False)
    app.start()
    put(app, OVCHA)
    time.sleep(2)
    put(app, ORLOV, "network", 20)
    time.sleep(6)
    last = seconds_to(app, lambda: app.menu(MENU_CLOSEST), lambda: list_is_open(app))
    seen.append(first_in_list(app))
    # A position with an error of 400 m, and a good one after a second. The list has the stops for the good one
    app.fresh(auto_update=False)
    app.start()
    app.menu(MENU_CLOSEST)
    put(app, OVCHA, "network", 400)
    time.sleep(1.2)
    put(app, ORLOV, "network", 20)
    if not device.wait(lambda: list_is_open(app), 20):
        raise Fail("the list with the closest stops opens", f"the screen is {device.screen()}")
    seen.append(first_in_list(app))
    # Only the bad one: the list opens after the short wait of 3 seconds
    app.start()
    app.menu(MENU_CLOSEST)
    put(app, OVCHA, "network", 400)
    short = seconds_to(app, lambda: None, lambda: list_is_open(app))
    seen.append(first_in_list(app))
    wait.append(("only a position with an error of 400 m", short))
    print("NOTE  seconds: " + ", ".join(f"{name} {took:.1f}" for name, took in wait) + f", without a new position {last:.1f}", flush=True)
    slow = [f"{name} {took:.1f} s" for name, took in wait if took > (STANDING_LIMIT + 2 if "error" in name else STANDING_LIMIT)]
    far = [metre for metre in far if metre > APPROXIMATE_LIMIT]
    show = "first stop {}, slower than {} s {}, too far with the approximate location {}".format
    return ((seen, slow, far) == ([1287, 1287, 1287, 682], [], []), show([1287, 1287, 1287, 682], STANDING_LIMIT, [], []),
            show(seen, STANDING_LIMIT, slow, far))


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
    if not during:  # an old Google Play services can write its requests in another way
        text = device.shell("dumpsys activity service com.google.android.gms/com.google.android.location.internal.GoogleLocationManagerService")
        print("NOTE  the map is closed again, and these lines name the app:", [line.strip()[:200] for line in text.splitlines() if PACKAGE in line][-6:], flush=True)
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
    if not never_asks(app, "FINE", "COARSE"):  # the command is better, because the app can ask at different moments
        refuse(app)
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


ALL = {f"closest-{name}": with_positions(check) for name, check in (
    ("refresh", refresh), ("cancel", cancel), ("standing", standing), ("rotate", rotate), ("tablet", tablet), ("map", closed_map), ("map-moves", moving_map), ("refused", refused))}
