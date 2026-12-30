"""The checks for what people do every day: stops, favourites, lines, maps and the home screen."""
import math
import re

from app import (MAP_VIEW, HOME, HOME_MAP, HOME_SCREENS, HOME_STANDARD, HOME_VEHICLES, PACKAGE, TAB_FAVOURITES,
                 TAB_SCHEDULE, TAB_SEARCH)
from device import Fail, Skip

STOP = "1287"
NAME = "orlov"  # adb types only Latin letters, and the app changes them to Cyrillic
HERE = 42.6977, 23.3219  # the middle of Sofia
RADIUS = 600  # metres, the default of the app

MENU_HOME = {HOME_STANDARD: "Стандартен|Standard", HOME_MAP: "Карта|Map", HOME_VEHICLES: "Линии на ЦГМ|CGM lines"}
MENU_CLOSEST = "Най-близки спирки|Nearest stops"
RENAME, REMOVE, MAP = "Преименувай|Rename", "Премахни|Remove", "Карта|Map"
MOVE_DOWN = "Надолу|Down"


def number_of(text):
    """'Спирка номер: 0011 · ~15км 107м' is 11, 'ПЛ. ОРЛОВ МОСТ (1287)' is 1287."""
    after_colon = re.search(r": (\d+)", text)
    return int(after_colon[1] if after_colon else re.findall(r"\d+", text)[-1])


def stop_names(app):
    """All stops in the APK: number and name. The app shows every name in capital letters."""
    return {number: name.upper() for number, name in app.query(app.bundled, "select STAT_NUMBER, STAT_NAME from SOF_STAT")}


def arrivals(app, options):
    """Open a stop by its number, see vehicles with times, refresh."""
    device = app.device
    known = app.vehicles_now(STOP)
    if not known:
        raise Skip(f"the site has no vehicles for stop {STOP} now, this is normal between 00:00 and 05:00")
    app.fresh(auto_update=False)
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search(STOP)
    app.open_stop(STOP, text=f".*: {STOP}", id="vb_item_station_number")
    title = device.texts("vb_time_station_caption")
    seen = {text.split()[-1] for text in device.texts("vb_time_item_vehicle_caption")}
    times = device.texts("cs_list_item_vehicle_time")
    known |= app.vehicles_now(STOP)  # a new vehicle can come between the two questions

    # The screen shows the time of the information in minutes, so a refresh is visible only in the next minute
    before, minute = device.texts("vb_time_current_time"), device.shell("date +%M")
    device.wait(lambda: device.shell("date +%M") != minute, 65)
    device.tap(id="action_vb_time_refresh")
    refreshed = device.wait(lambda: device.texts("vb_time_current_time", limit=0) not in ([], before), 40)
    again = device.texts("vb_time_item_vehicle_caption")
    if not refreshed or not again:
        app.vehicles_now(STOP)  # Skip when the site stopped to answer
    result = (STOP in "".join(title), bool(seen) and seen <= known, bool(times) and all(re.search(r"\d", text) for text in times),
              refreshed and bool(again))
    show = f"stop {STOP} {{}}, vehicles that the site also has {{}}, every one with a time {{}}, new information after a refresh {{}}".format
    return all(result), show(*[True] * 4), f"{show(*result)} (seen: {', '.join(sorted(seen))})"


def favourites(app, options):
    """Add three stops, rename one, move one, remove one, start again."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search(NAME)
    app.open_stop(STOP, text=f".*: {STOP}", id="vb_item_station_number")
    device.tap(id="action_vb_time_favourites")
    device.back("Sofbus24")
    device.texts("vb_item_favourite")  # wait for the list
    views = device.views()
    stars = [view["box"] for view in views if view["id"].endswith("/vb_item_favourite")]
    numbers = [number_of(view["text"]) for view in views if view["id"].endswith("/vb_item_station_number")]
    others = [(number, box) for number, box in zip(numbers, stars) if number != int(STOP)][:2]
    for _, box in others:
        device.tap_box(box)
    names = stop_names(app)
    rows = [(number, names[number]) for number in (int(STOP), *(number for number, _ in others))]
    if len(rows) != 3:
        raise Fail(f"3 stops with the name {NAME} on the screen", rows)
    expect_favourites(app, rows, "adding 3 stops")

    app.open_tab(TAB_FAVOURITES)
    device.tap(id="favourites_item_settings")
    device.tap(text=RENAME)
    device.type("HOME")
    device.tap(id="android:id/button1")
    rows[0] = rows[0][0], "HOME"
    expect_favourites(app, rows, "rename")
    device.tap(id="favourites_item_reorder")
    device.tap(text=MOVE_DOWN)
    rows[0], rows[1] = rows[1], rows[0]
    expect_favourites(app, rows, "move down")
    device.tap(id="favourites_item_settings")
    device.tap(text=REMOVE)
    device.tap(id="android:id/button1")
    del rows[0]
    expect_favourites(app, rows, "remove")

    app.start()
    app.open_tab(TAB_FAVOURITES)
    shown = list(zip(map(number_of, device.texts("favourites_item_station_number")), device.texts("favourites_item_station_name")))
    show = "after a restart on the screen {}, in the database {}".format
    return shown == app.favourite_stops() == rows, show(rows, rows), show(shown, app.favourite_stops())


def expect_favourites(app, rows, step):
    if not app.device.wait(lambda: app.favourite_stops() == rows, 15):
        raise Fail(f"favourites after {step}: {rows}", app.favourite_stops())


def line_stops(app, data, kind, line):
    """The stops of the first direction of a line, in the order of the app."""
    rows = app.query(data, f"""select s.STAT_NUMBER, s.STAT_NAME from SOF_VEST v join SOF_VEHI h on h.PK_VEHI_ID = v.FK_VEST_VEHI_ID
        join SOF_STAT s on s.PK_STAT_ID = v.FK_VEST_STAT_ID
        where h.VEHI_TYPE like '{kind}%' and h.VEHI_NUMBER = '{line}' and v.VEST_DIRECTION = 1 order by v.PK_VEST_ID""")
    if not rows:
        raise Fail(f"{kind} {line} has stops in the database", "no stops")
    return [(number, name.upper()) for number, name in rows]


def open_line(app, tab, line):
    """Open a line from the tab Schedule. Return the stops on the screen (number, name) of its first direction."""
    device = app.device
    device.tap(id=tab)
    row = device.find(text=rf"\D+ {line}", id="schedule_item_vehicle_caption")
    if not row:
        raise Fail(f"line {line} is in the list {tab}", f"it is not there, the list starts with {device.texts('schedule_item_vehicle_caption')[:3]}")
    device.tap_box(row)
    device.tap(id="android:id/text1")
    device.wait_screen("PublicTransport")
    numbers, names = device.texts("pt_item_station_number"), device.texts("pt_item_station_name")
    return list(zip(map(number_of, numbers), names))  # the last row can be cut, then it has only a name


def schedule(app, options):
    """Open one bus, one tram and one metro line from the tab Schedule. Each shows its stops."""
    app.fresh(auto_update=False)
    app.start()
    app.open_tab(TAB_SCHEDULE)
    expected, actual = [], []
    for tab, kind, line in (("schedule_bus_tab", "BUS", "11"), ("schedule_tram_tab", "TRAM", "5"), ("schedule_metro_tab", "METRO", "M1")):
        shown = open_line(app, tab, line)
        stops = line_stops(app, app.bundled, kind, line)[:len(shown)]
        expected.append(f"{kind} {line} {stops or 'has stops'}")
        actual.append(f"{kind} {line} {shown}")
        app.device.back("Sofbus24")
    if expected == actual:
        return True, "BUS 11, TRAM 5 and METRO M1 show the stops from the database", "the same stops in the same order"
    return False, "; ".join(expected), "; ".join(actual)


def search(app, options):
    """Search for stops and for lines, by number and by name."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    app.open_tab(TAB_SEARCH)
    names = stop_names(app)
    app.search(STOP)
    by_number = [number_of(text) for text in device.texts("vb_item_station_number")]
    app.search(NAME)
    device.wait(lambda: len(device.texts("vb_item_station_number")) != len(by_number), 15)
    by_name = sorted(map(number_of, device.texts("vb_item_station_number")))
    app.search("zzzz")
    nothing = device.wait(lambda: not device.texts("vb_item_station_number", limit=0), 15)

    app.open_tab(TAB_SCHEDULE)
    device.tap(id="schedule_vehicle_search")
    device.type("280")
    device.wait(lambda: len(device.texts("schedule_item_vehicle_caption")) == 1, 15)
    line_by_number = [text.split()[-1] for text in device.texts("schedule_item_vehicle_caption")]
    device.type("levski")
    device.wait(lambda: len(device.texts("schedule_item_vehicle_caption")) > 1, 15)
    directions = device.texts("schedule_item_vehicle_direction")

    show = "stops with {}: {}; stops with {}: {}; nothing for zzzz: {}; lines 280: {}; every line for levski has this name: {}".format
    expected = show(STOP, [int(STOP)], NAME, sorted(number for number, name in names.items() if "ОРЛОВ" in name),
                    True, ["280"], True)
    actual = show(STOP, by_number, NAME, by_name, nothing, line_by_number,
                  bool(directions) and all("ЛЕВСКИ" in text for text in directions))
    return actual == expected, expected, actual


def metres(stop, here=HERE):
    """The distance from a place to a stop (latitude, longitude). In a city the earth is flat."""
    north = math.radians(float(stop[0]) - here[0]) * 6371000
    east = math.radians(float(stop[1]) - here[1]) * 6371000 * math.cos(math.radians(here[0]))
    return math.hypot(north, east)


def go_to_sofia(app):
    """Set the position of the emulator."""
    done = app.device.run("emu", "geo", "fix", str(HERE[1]), str(HERE[0]))
    if b"OK" not in done.stdout:
        raise Skip(f"the emulator does not take a position: {done.stdout.decode(errors='replace').strip()}")


def first_in_list(app):
    return number_of((app.device.texts("cs_list_item_station_distance") or ["0"])[0])


def refresh_list(app):
    go_to_sofia(app)
    app.device.tap(id="action_cs_list_refresh")


def maps(app, options):
    """The map of one stop, the closest stops as a list and as a map. The tiles stay grey in a debug APK, so they are not checked."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    app.set_favourites([(STOP, "TEST")])
    go_to_sofia(app)
    app.start()
    device.tap(id="favourites_item_settings")
    device.tap(text=MAP)
    device.wait_screen("StationMap")
    one = bool(device.find(description=MAP_VIEW)) and any(STOP in text for text in device.texts("action_bar_title"))
    device.back("Sofbus24")

    rows = app.query(app.bundled, "select STAT_NUMBER, STAT_LATITUDE, STAT_LONGITUDE from SOF_STAT")
    distances = sorted((metres(row[1:]), row[0]) for row in rows if row[1] and row[2])
    app.menu(MENU_CLOSEST)
    device.wait_screen("ClosestStationsList")
    device.wait(lambda: first_in_list(app) == distances[0][1] or refresh_list(app), 60)  # the new position needs some seconds
    first = first_in_list(app)
    device.tap(id="action_cs_list_map")
    device.wait_screen("ClosestStationsMap")
    count = None
    if device.find(description=MAP_VIEW):
        device.wait(lambda: re.search(r": \d+$", "".join(device.texts("action_bar_subtitle"))), 40)
        count = number_of("".join(device.texts("action_bar_subtitle")) or "0")
    # The app and this tool can disagree about a stop on the edge of the circle
    low, high = (sum(distance <= edge for distance, _ in distances) for edge in (RADIUS - 5, RADIUS + 5))
    show = "map of stop {} {}, closest stop in the list {}, stops on the map {}".format
    return (one and first == distances[0][1] and count is not None and low <= count <= high,
            show(STOP, True, distances[0][1], low if low == high else f"{low} to {high}"), show(STOP, one, first, count))


def home_screens(app, options):
    """The first start asks for the home screen. Then the side menu changes it. The choice stays after a restart."""
    device = app.device
    app.fresh(auto_update=False)
    device.shell(f"run-as {PACKAGE} rm {HOME}")
    go_to_sofia(app)
    app.launch()
    device.tap(id="sofbus24_home_screen_map")
    device.tap(id="sofbus24_home_screen_select_btn")
    expected, actual = [], []
    for number in (HOME_MAP, HOME_VEHICLES, HOME_STANDARD):
        if number != HOME_MAP:
            app.menu(MENU_HOME[number])
        chosen = device.wait(lambda: device.screen() == HOME_SCREENS[number], 40) and device.screen()
        app.start()
        content = has_content(app, number)
        expected.append(f"{HOME_SCREENS[number]} {number} {HOME_SCREENS[number]}, content True")
        actual.append(f"{chosen or device.screen()} {app.saved(HOME).get('user_choice')} {device.screen()}, content {content}")
    return actual == expected, "chosen, saved, after a restart: " + "; ".join(expected), "; ".join(actual)


def has_content(app, home):
    """The home screen is not empty: tabs, a map with stops around it, or a wheel with stops."""
    if home == HOME_STANDARD:
        return len(app.tabs()) >= 2
    if home == HOME_MAP:
        return bool(app.device.find(description=MAP_VIEW)) and bool(app.device.texts("action_bar_subtitle"))
    stops = app.device.find(id="droidtrans_stations")
    return bool(stops) and app.device.wait(lambda: app.device.has_text_drawn(stops), 20)


def tram8(app, options):
    """A new tram line is only in the new stations. It is there after the update and after the next start. (In 4.4.3 it was tram 8.)"""
    from fakesite import newer_stations  # fakesite needs this file
    line = "select count(*) from SOF_VEHI where VEHI_TYPE = 'TRAM' and VEHI_NUMBER = '2'"
    if app.query(app.bundled, line) != [(0,)]:
        raise Skip("tram 2 is already in the APK, so an update is not needed to find it")
    with newer_stations(app, options):
        app.fresh(apk=options.fake_apk)
        app.start()
        new = app.download_stations()
        app.start()
        app.device.wait(lambda: app.stations() == app.stations(new), 30)
        app.start()
        app.open_tab(TAB_SCHEDULE)
        shown = open_line(app, "schedule_tram_tab", "2")
    stops = line_stops(app, new, "TRAM", "2")[:len(shown)]
    return shown == stops and bool(shown), f"tram 2 after 2 starts, with the stops {stops}", f"{shown}"


def offline(app, options):
    """A new installation without internet has the stops and the lines of the APK. Tram 8 is not in the stops of 4.4.2."""
    device = app.device

    def connected():
        return "CONNECTED" in device.shell("dumpsys connectivity | grep 'NetworkAgentInfo{'")

    app.fresh()
    device.shell("svc wifi disable; svc data disable")
    try:
        if not device.wait(lambda: not connected(), 20):
            raise Fail("the emulator has no internet", "a network is still connected")
        app.start()
        same = device.wait(lambda: app.stations() == app.stations(app.bundled), 30)
        app.open_tab(TAB_SCHEDULE)
        shown = open_line(app, "schedule_tram_tab", "8")
    finally:
        device.shell("svc wifi enable; svc data enable")
        device.wait(connected, 40)
    stops = line_stops(app, app.bundled, "TRAM", "8")[:len(shown)]
    show = "the stops of the APK {}, tram 8 shows {}".format
    return same and shown == stops and bool(shown), show(True, stops or "its stops"), show(same, shown)
