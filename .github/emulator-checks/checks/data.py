"""The checks of the favourites with unusual names, their order, Street View without its application, the blind view and a closed start screen."""
import re
import time

from app import MAP_VIEW, FAVOURITES, HOME_VEHICLES, ICON, PACKAGE, SETTINGS, preferences
from closest import waits_for_position, with_positions
from daily import MAP, RENAME, STOP
from device import Fail, Skip
from start import no_kept_activities

PERCENT, TAG = "100% PARK", "HOME <to the park> 5"
MISSING = "9999"  # no stop has this number, so the app shows the name that the user gave
MAPS = "com.google.android.apps.maps"
ORDER = "shared_prefs/favourites_order.xml"
STREET_VIEW = "Street View"

# name, added, last used. Every order below is different, also from the order in which they are saved
SORTED = [("ВИТОША", "02.03.2026, 10:00", "28.11.2025, 10:00"), ("гара Искър", "10.02.2024, 10:00", "01.01.2026, 10:00"),
          ("БОРОВО", "15.06.2025, 10:00", "20.01.2026, 10:00"), ("алея Яворов", "31.01.2025, 10:00", "05.12.2025, 10:00")]
ORDERS = {"DATE_ADDED_ASC": ["гара Искър", "алея Яворов", "БОРОВО", "ВИТОША"],
          "DATE_LAST_ACCESS_DESC": ["БОРОВО", "гара Искър", "алея Яворов", "ВИТОША"],
          "ALPHABETICAL_ASC": ["алея Яворов", "БОРОВО", "ВИТОША", "гара Искър"]}


def open_favourites(app, rows):
    """A new installation with these favourites (number, name). The app makes its database on the first start."""
    app.fresh(auto_update=False)
    app.start()
    app.set_favourites(rows)
    app.start()


def shown(app):
    return app.device.texts("favourites_item_station_name")


def choose(app, number, item):
    """Choose a line from the menu of the favourite with this place in the list (from 0)."""
    app.device.texts("favourites_item_settings")  # wait for the list
    buttons = [view["box"] for view in app.device.views() if view["id"].endswith("/favourites_item_settings")]
    if len(buttons) <= number:
        raise Fail(f"favourite number {number + 1} is in the list", f"{len(buttons)} favourites on the screen {app.device.screen()}")
    app.device.tap_box(buttons[number])
    app.device.tap(text=item)


def names(app, options):
    """A favourite has < or % in its name. The list, the rename window and the map show the name. A name of spaces is not accepted."""
    device = app.device
    open_favourites(app, [(STOP, TAG), (MISSING, PERCENT)])
    in_list = shown(app)
    choose(app, 0, RENAME)
    message = "".join(device.texts("message"))
    device.type("%s%s")  # two spaces
    button = next((view for view in device.views() if view["id"] == "android:id/button1"), {})
    device.tap(id="android:id/button2")

    choose(app, 1, MAP)
    opened = device.wait(lambda: device.screen() == "StationMap", 10)
    title = "".join(device.texts("action_bar_subtitle", limit=10)) if opened else f"the screen {device.screen()}"
    show = "the list {}, the rename window has the name {}, accepts spaces {}, the map {}".format
    expected = show([TAG, PERCENT], True, False, PERCENT)
    actual = show(in_list, TAG in message, button.get("enabled"), title)
    return actual == expected, expected, actual


def message(app, options):
    """The site has nothing for a favourite with an old number. The message has the whole name of the favourite."""
    device = app.device
    if device.api < 24:
        raise Skip(f"the short messages are not tried below API 30, this is API {device.api}")
    app.fresh(auto_update=False)
    app.start()
    expected, actual = [f"{name} ({MISSING})" for name in (TAG, PERCENT)], []
    for name in (TAG, PERCENT):
        app.set_favourites([(MISSING, name)])
        app.start()
        box = device.box(id="favourites_item_bar")
        with device.messages() as messages:
            device.tap_box(box)
            device.wait(lambda: messages() or not device.shell(f"pidof {PACKAGE}"), 30)
            seen = (messages() or [""])[0]
        if seen and MISSING not in seen:
            app.vehicles_now(MISSING)  # Skip when the site does not answer
        found = re.search(rf"спирка (.*\({MISSING}\))", seen)
        actual.append(found[1] if found else seen or "no message")
    return actual == expected, expected, actual


def order(app, options):
    """The favourites are sorted by date and by name, with small and capital letters."""
    app.fresh(auto_update=False)
    app.start()
    numbers = [str(number) for number, in app.query(app.bundled, "select STAT_NUMBER from SOF_STAT where STAT_NUMBER > 1000 limit 4")]
    app.set_favourites([(number, name) for number, (name, _, _) in zip(numbers, SORTED)])
    app.write(FAVOURITES, app.change(app.read(FAVOURITES), [
        ("update favourites set date_added = ?, date_last_access = ? where name = ?", (added, used, name)) for name, added, used in SORTED]))
    actual = {}
    for kind in ORDERS:
        app.stop()
        app.write(ORDER, preferences(f'<string name="type">{kind}</string>'))
        app.start()
        actual[kind] = shown(app)
    return actual == ORDERS, ORDERS, actual


def street_view(app, options):
    """Google Maps is installed, but it is disabled. Street View from a favourite and from the map of a stop shows a message."""
    device = app.device
    if f"package:{MAPS}" not in device.shell(f"pm list packages {MAPS}").splitlines():
        raise Skip("the emulator has no Google Maps, so the app does not try to open it")
    disabled = f"package:{MAPS}" in device.shell(f"pm list packages -d {MAPS}").splitlines()
    device.shell(f"pm disable-user --user 0 {MAPS}")
    try:
        if f"package:{MAPS}" not in device.shell(f"pm list packages -d {MAPS}").splitlines():
            raise Skip("Android does not disable Google Maps")
        open_favourites(app, [(STOP, "TEST")])
        choose(app, 0, STREET_VIEW)
        seen = [message_or_screen(device)]
        app.start()
        choose(app, 0, MAP)
        device.wait_screen("StationMap")
        device.find(description=MAP_VIEW)
        device.tap(id="action_sm_google_street_view")
        seen.append(message_or_screen(device))
    finally:
        if not disabled:
            device.shell(f"pm default-state --user 0 {MAPS}")
    if not disabled and f"package:{MAPS}" in device.shell(f"pm list packages -d {MAPS}").splitlines():
        raise Fail("Google Maps is enabled again after the check", "it is still disabled")
    show = "from a favourite: {}, from the map of a stop: {}".format
    return seen == ["a message"] * 2, show(*["a message"] * 2), show(*seen)


def message_or_screen(device):
    if device.find(text="Google Street View", id="alertTitle", limit=8):
        return "a message"
    return f"the screen {device.screen()}"


def blind(app, options):
    """The favourites are always expanded. They have a picture, but not in the blind view."""
    open_favourites(app, [(STOP, "TEST")])
    seen = []
    for blind_view in (False, True):
        app.stop()
        app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" /><boolean name="favouritesExpanded" value="true" />'
                                        f'<boolean name="blindView" value="{str(blind_view).lower()}" />'))
        app.start()
        if shown(app) != ["TEST"]:
            raise Fail("the list has the favourite TEST", f"{shown(app)} on the screen {app.device.screen()}")
        seen.append(bool(app.device.texts("favourites_item_bg_image", limit=0)))
    show = "a picture in the normal view {}, in the blind view {}".format
    return seen == [True, False], show(True, False), show(*seen)


def ends_of_process(events):
    """What ended the process of the app, or started it once more. From the events of Android, because pidof gives an empty answer at times."""
    lines = [line for line in events.splitlines() if PACKAGE in line]
    ends = [line for line in lines if re.search(r"\bam_(proc_died|kill|crash)\b", line)]
    return ends + [line for line in lines if re.search(r"\bam_proc_start\b", line)][1:]


def closed(app):
    """The start waits for a position. The user leaves, and Android closes the start screen before the end of the wait."""
    device = app.device
    with no_kept_activities(device):
        app.fresh(auto_update=False, home=HOME_VEHICLES)
        for _ in range(3):
            app.stop()
            device.shell("logcat -b events -c")
            device.shell(ICON)
            if device.wait(lambda: waits_for_position(app), 20):
                device.shell("input keyevent KEYCODE_HOME")
                process = device.shell(f"pidof {PACKAGE}")
                app.wait_left()
                time.sleep(5)  # the start waits 3 seconds for a position
                closed_by_android = "m_on_destroy_called" if device.api >= 28 else "always-finish"  # Android 7 has another line for it
                if closed_by_android in device.shell("logcat -d -b events -v brief | grep HomeScreenSelect"):
                    break
        else:
            raise Skip("Android did not close the start screen during the wait in 3 tries")
        later = device.shell(f"pidof {PACKAGE}")
        device.shell(ICON)
        opened = device.wait(lambda: device.screen() == "DroidTrans", 20)
        events = device.shell("logcat -d -b events -v brief | grep -E 'am_(proc_start|proc_died|kill|crash)'")
        ends = ends_of_process(events)
        if "am_proc_start" not in events:
            raise Fail("the events of Android have the start of the app", "they do not have it, so nothing says if the app lived")
    show = "the app works after the wait {}, the user comes back and the vehicles open {}".format
    return not ends and opened, show(True, True), show(not ends, opened) + f" || NOTE  pidof said {process!r} and after the wait {later!r}, the ends of the process: {ends}"


ALL = {"data-names": names, "data-message": message, "data-order": order, "data-street-view": street_view,
       "data-blind": blind, "data-closed": with_positions(closed)}
