"""The checks of a tap on a line in "Пристигания": the stops of the line open in the right direction, at the current stop. And the red of the theme AMOLED.

The site is the fake one, so every check knows which lines come and where they end. The stops of a line are read from the database in the APK.
"""
import collections
import json
import re
import time

from app import ICON, MAP_VIEW, PACKAGE, SETTINGS, TAB_FAVOURITES, TAB_SEARCH, preferences
from closest import turn
from daily import MENU_CLOSEST, STOP, number_of
from device import Fail, Skip
from fakesite import with_site
from look import SMALL_TABLET, on_picture, screen_size
from pages import MENU_HISTORY, MENU_INFORMATION
from themes import THEMES, gold_places
from widget import BUS, METRO, TRAM, TROLLEY, add, expect_minutes, questions

KINDS = {BUS: "BUS", TRAM: "TRAM", METRO: "METRO", TROLLEY: "TROLLEY"}
ZOOM_IN = "Zoom in|Увеличаване|Увеличаване на мащаба"
ARRIVALS, STOPS = "VirtualBoardsTime", "PublicTransport"
HERE = {"bg": "текуща спирка", "en": "current stop"}
UNKNOWN = "не е в текущия списък"
CHAIN = 5  # so many screens stay open over the first one: MAX_SCREENS in ScreenChain.java
BEFORE = 2  # so many stops are above the current one when the list opens
RED = 0xFF, 0x60, 0x56  # the red of the theme AMOLED

# The line, its type, the stop, and the last stop of the vehicle in the answer of the site
BUS_76, TROLLEY_11 = ("76", BUS, 1287, 6758), ("11", TROLLEY, 1287, 2424)
ONE_WAY = {"bus": BUS_76, "trolleybus": TROLLEY_11, "tram": ("5", TRAM, 640, 1720)}
# The stop is in both directions, and the last stop decides. A metro station has one number for both, and here the end of bus 9 is also its start
LAST_STOP = {"metro to the west": ("M1", METRO, 100008, 100001), "metro to the east": ("M1", METRO, 100008, 100016),
             "from the first stop": ("9", BUS, 1903, 2548), "at the last stop": ("9", BUS, 1903, 1903)}
NOT_SURE = "9", BUS, 1903, 1287  # its two routes have this stop, and the last stop is not on this line


def answer(app, *lines):
    """The answer of the site for these lines, with the number that the site has for the last stop."""
    rows = {}
    for place, (name, kind, _, last) in enumerate(lines, 1):
        found = app.query(app.bundled, f"select STAT_SKGT_EXT_ID from SOF_STAT where STAT_NUMBER = {last}")
        rows[str(place)] = {"id": place, "name": name, "ext_id": name if kind == METRO else f"X{name}", "type": kind, "route_name": "А - Б",
                            "last_stop": found[0][0], "details": [{"t": 4 + place, "ac": True, "wheelchairs": True, "bikes": False}]}
    return json.dumps(rows)


def give(app, site, stop, text):
    """The site has this answer for the stop. It has its own number for a metro station: 100008 is 8 there."""
    code = app.query(app.bundled, f"select STAT_SKGT_CODE from SOF_STAT where STAT_NUMBER = {stop}")[0][0]
    (site.folder / "stops").mkdir(exist_ok=True)
    site.write(f"stops/{code}.json", text)


def routes(app, name, kind):
    """The routes of a line as the app shows them: without a route that is a part of another one, or that is another one with some stops in changed
    places. A route is a list of numbers of stops."""
    found = {}
    for direction, number in app.query(app.bundled, f"""select v.VEST_DIRECTION, s.STAT_NUMBER from SOF_VEST v
            join SOF_VEHI h on h.PK_VEHI_ID = v.FK_VEST_VEHI_ID join SOF_STAT s on s.PK_STAT_ID = v.FK_VEST_STAT_ID
            where h.VEHI_TYPE like '{KINDS[kind]}%' and h.VEHI_NUMBER = '{name}' order by v.VEST_DIRECTION, v.PK_VEST_ID"""):
        found.setdefault(direction, []).append(number)
    shown = []
    for route in found.values():
        if not any(is_same(route, other) for other in shown):
            shown = [other for other in shown if not is_same(other, route)] + [route]
    return shown


def is_same(route, other):
    """Does the app show only the other route, as in isPartOfRoute of DroidTransDataSource?"""
    rest = iter(other)
    return all(stop in rest for stop in route) or (route[0], route[-1], len(route), set(route)) == (other[0], other[-1], len(other), set(other))


def is_part(short, long):
    return any(long[start:start + len(short)] == short for start in range(len(long) - len(short) + 1))


def open_arrivals(app, site, *lines, screen=ARRIVALS, icon=False):
    """Open the arrivals of the stop of these lines from the favourites. With icon the app starts from its icon: only then the icon shows the same screen later."""
    stop = lines[0][2]
    give(app, site, stop, answer(app, *lines))
    app.start()
    app.set_favourites([(str(stop), "TEST")])
    if icon:
        app.stop()
        app.device.shell(ICON)
        app.device.wait_screen("Sofbus24")
    else:
        app.start()
    app.open_tab(TAB_FAVOURITES)
    app.device.tap(id="favourites_item_bar")
    app.device.wait_screen(screen)


def tap_line(app, name):
    app.device.tap(text=rf".* {name}", id="vb_time_item_vehicle_caption")


def shown_stops(app):
    """The stops on the screen: the number and if it is the current one. The last row can be cut, then it has no number."""
    texts = app.device.texts("pt_item_station_number")
    return [(number_of(text), any(text.endswith(f"· {here}") for here in HERE.values())) for text in texts]


def place(app, line, route, screen=STOPS):
    """Is the list of this route open, at the current stop, and is only this stop marked? Return "right" or what is wrong."""
    if not app.device.wait(lambda: app.device.screen() == screen, 15):
        return f"the screen {app.device.screen()}"
    seen = shown_stops(app)
    numbers, marked = [number for number, _ in seen], [number for number, here in seen if here]
    stop = line[2]
    if not is_part(numbers, route):
        return f"other stops: {numbers}"
    if marked != [stop]:
        return f"marked {marked} from {numbers}"
    above, expected = numbers.index(stop), min(BEFORE, route.index(stop))
    # At the end of a line there are not enough stops to fill the screen, so more of them can be above the current one
    return "right" if above == expected or (above > expected and numbers[-1] in route[-2:]) else f"{above} stops above the current one: {numbers}"


def open_line(app, line, route, screen=STOPS):
    """Tap the line. The rest of a check has no sense when its stops do not open."""
    tap_line(app, line[0])
    where = place(app, line, route, screen)
    if where != "right":
        raise Fail(f"a tap on line {line[0]} in the arrivals opens its stops at stop {line[2]}", where)
    return where


def ends(app, line, last=None):
    """The only route of the line with its stop that ends at this last stop."""
    found = [route for route in routes(app, *line[:2]) if line[2] in route and route[-1] == (last or line[3])]
    if len(found) != 1:
        raise Fail(f"line {line[0]} has one route from stop {line[2]} to {last or line[3]}", f"{len(found)} routes in this database")
    return found[0]


def kinds_of(cases):
    def check(app, site):
        seen = {}
        for name, line in cases.items():
            open_arrivals(app, site, line)
            tap_line(app, line[0])
            seen[name] = place(app, line, ends(app, line))
            app.device.screenshot(f"line-{name.replace(' ', '-')}")
        expected = dict.fromkeys(cases, "right")
        return seen == expected, expected, seen
    return check


def ask(app, site):
    """The last stop that the site gives does not decide between two routes. The known question comes with the line in its title and with all routes. "Back" leaves the arrivals, and a choice opens its route."""
    device, line, seen = app.device, NOT_SURE, {}
    all_routes = routes(app, *line[:2])
    open_arrivals(app, site, line)
    tap_line(app, line[0])
    seen["the question"] = len(device.texts("text1", limit=15))
    if not seen["the question"]:
        raise Fail(f"a tap on line {line[0]} in the arrivals asks for the direction", f"no question, the screen is {device.screen()}")
    seen["the title"] = device.texts("alertTitle", limit=3)
    device.screenshot("line-ask")
    device.shell("input keyevent KEYCODE_BACK")
    time.sleep(1)
    seen["back"] = device.screen(), len(device.texts("vb_time_item_vehicle_caption"))
    tap_line(app, line[0])
    device.texts("text1")  # wait for the question
    choices = [view["box"] for view in device.views() if view["id"] == "android:id/text1"]
    device.tap_box(choices[1])
    seen["the second route"] = place(app, line, all_routes[1])
    expected = {"the question": len(all_routes), "the title": [f"Автобус {line[0]}: Изберете посока"], "back": (ARRIVALS, 1), "the second route": "right"}
    return seen == expected, expected, seen


def unknown(app, site):
    """A new line that is not in the database. The app says so and stays open, and the next line works."""
    device, seen = app.device, {}
    open_arrivals(app, site, BUS_76, ("999", BUS, *BUS_76[2:]))
    box = device.box(text=".* 999", id="vb_time_item_vehicle_caption")
    with device.messages() as messages:
        device.tap_box(box)
        device.wait(messages, 15)
        seen["the message"] = any(UNKNOWN in text and "999" in text for text in messages()) or messages()
    seen["the screen"] = device.screen()
    tap_line(app, BUS_76[0])
    seen["another line"] = place(app, BUS_76, ends(app, BUS_76))
    expected = {"the message": True, "the screen": ARRIVALS, "another line": "right"}
    return seen == expected, expected, seen


def english(app, site):
    app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" /><string name="appLanguage">en</string>'))
    open_arrivals(app, site, BUS_76)
    tap_line(app, BUS_76[0])
    where = place(app, BUS_76, ends(app, BUS_76))
    marks = [text.split(" · ")[1] for text in app.device.texts("pt_item_station_number") if " · " in text]
    app.device.screenshot("line-english")
    return (where, marks) == ("right", [HERE["en"]]), ("right", [HERE["en"]]), (where, marks)


def tablet(app, site):
    """On a tablet both screens are windows over the home screen."""
    with screen_size(app, *SMALL_TABLET):
        open_arrivals(app, site, BUS_76, screen=f"{ARRIVALS}Dialog")
        where = open_line(app, BUS_76, ends(app, BUS_76), f"{STOPS}Dialog")
        app.device.screenshot("line-tablet")
        app.device.back(f"{ARRIVALS}Dialog")
    return where == "right", "right", where


def rotate(app, site):
    """The screen with the stops is turned and turned back. It keeps the direction and the mark, and "back" still leads to the arrivals."""
    device, seen, route = app.device, {}, ends(app, BUS_76)
    open_arrivals(app, site, BUS_76)
    seen["opened"] = open_line(app, BUS_76, route)
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        for name, rotation in (("landscape", 1), ("portrait", 0)):
            turn(device, rotation)
            numbers = shown_stops(app)
            seen[name] = device.screen(), is_part([number for number, _ in numbers], route), [number for number, here in numbers if here]
            device.screenshot(f"line-{name}")
        device.back(ARRIVALS)
    turned = STOPS, True, [BUS_76[2]]
    expected = {"opened": "right", "landscape": turned, "portrait": turned}
    return seen == expected, expected, seen


def double(app, site):
    """Two quick taps open one screen, so one "back" is enough."""
    device = app.device
    open_arrivals(app, site, BUS_76)
    left, top, right, bottom = device.box(text=f".* {BUS_76[0]}", id="vb_time_item_vehicle_caption")
    device.shell("logcat -b events -c")
    x, y = (left + right) // 2, (top + bottom) // 2
    device.shell(f"input tap {x} {y} & input tap {x} {y}; wait")
    where = place(app, BUS_76, ends(app, BUS_76))
    time.sleep(3)
    created = sum("_create_activity" in line and f"{PACKAGE}/" in line and f".{STOPS}," in line for line in device.shell("logcat -d -b events").splitlines())
    device.shell("input keyevent KEYCODE_BACK")
    device.wait(lambda: device.screen() == ARRIVALS, 10)
    seen = where, created, device.screen()
    return seen == ("right", 1, ARRIVALS), f"the list is right, 1 screen is made, then {ARRIVALS} after one back", seen


def back(app, site):
    """The tap asks the site for nothing. "Back" shows the same arrivals, a pull still refreshes them, and a stop of the line opens its own arrivals."""
    device, seen, route = app.device, {}, ends(app, BUS_76)
    other = route[route.index(BUS_76[2]) + 1]
    give(app, site, other, answer(app, TROLLEY_11))
    open_arrivals(app, site, BUS_76, TROLLEY_11)
    asked = len(questions(site, STOP))
    seen["opened"] = open_line(app, BUS_76, route)
    device.back(ARRIVALS)
    seen["back"] = len(device.texts("vb_time_item_vehicle_caption")), len(questions(site, STOP)) - asked
    left, top, right, bottom = device.box(id="android:id/list")
    x, height = (left + right) // 2, bottom - top
    device.shell(f"input swipe {x} {top + height // 8} {x} {bottom - height // 4} 500")
    seen["a pull"] = device.wait(lambda: len(questions(site, STOP)) > asked, 15)
    time.sleep(2)
    seen["the screen after the pull"] = device.screen(), len(device.texts("vb_time_item_vehicle_caption"))
    tap_line(app, BUS_76[0])
    seen["opened again"] = place(app, BUS_76, route)
    device.tap(text=f".*: 0*{other}", id="pt_item_station_number")
    device.wait(lambda: device.screen() == ARRIVALS, 20)
    seen["another stop"] = device.screen(), number_of(" ".join(device.texts("vb_time_station_caption")) or "0")
    expected = {"opened": "right", "back": (2, 0), "a pull": True, "the screen after the pull": (ARRIVALS, 2), "opened again": "right",
                "another stop": (ARRIVALS, other)}
    return seen == expected, expected, seen


def chain(app, site, window="", stopped=False):
    """Arrivals, line, stop, arrivals, line ... Only the last screens stay open: each "back" is one step, and after them comes the home screen."""
    device, route = app.device, ends(app, BUS_76)
    stops = route[route.index(BUS_76[2]):][:CHAIN + 1]
    lines = [(*BUS_76[:2], stop, BUS_76[3]) for stop in stops]
    for line in lines:
        give(app, site, line[2], answer(app, line))

    def now():
        """The screen, and the stop of its arrivals or the marked stop of its line."""
        screen = device.screen()
        if screen == ARRIVALS + window:
            return screen, number_of(" ".join(device.texts("vb_time_station_caption")) or "0")
        return screen, [number for number, here in shown_stops(app) if here] if screen == STOPS + window else None

    open_arrivals(app, site, lines[0], screen=ARRIVALS + window, icon=stopped)
    opened = [(ARRIVALS + window, stops[0])]
    for line, following in zip(lines, stops[1:]):
        open_line(app, line, route, STOPS + window)
        device.tap(text=f".*: 0*{following}", id="pt_item_station_number")
        if not device.wait(lambda: now() == (ARRIVALS + window, following), 20):
            raise Fail(f"the arrivals of stop {following} open from the line", now())
        opened += [(STOPS + window, [line[2]]), (ARRIVALS + window, following)]
    device.screenshot(f"line-chain{window}")
    if stopped:
        app.leave_and_return()
        if not device.wait(lambda: now() == opened[-1], 40):
            raise Fail(f"the user comes back to {opened[-1]}", now())
    expected, seen = opened[-2:-CHAIN - 1:-1] + [("Sofbus24", None)], []
    for step in expected:
        device.shell("input keyevent KEYCODE_BACK")
        device.wait(lambda: now() == step, 10)
        seen.append(now())
    return seen == expected, expected, seen


def chain_tablet(app, site):
    """The same on a tablet, where all screens are windows over the home screen."""
    with screen_size(app, *SMALL_TABLET):
        return chain(app, site, "Dialog")


def chain_stopped(app, site):
    """Android stops the app in the background. The user comes back to the same screen, and the way back is the same."""
    return chain(app, site, stopped=True)


def ways(app, site):
    """The arrivals from the search and from the closest stops lead to the same place. The other checks open them from the favourites."""
    device, seen, route = app.device, {}, ends(app, BUS_76)
    stand_at_stop(app, site)
    app.start()

    def visit(name):
        opened = device.wait(lambda: device.screen() == ARRIVALS, 20)
        if opened:
            tap_line(app, BUS_76[0])
        seen[name] = place(app, BUS_76, route) if opened else f"no arrivals, the screen {device.screen()}"
        device.screenshot(f"line-from-{name}")
    app.open_tab(TAB_SEARCH)
    app.search(STOP)
    device.tap(text=f".*: {STOP}", id="vb_item_station_number")
    visit("search")
    app.start()
    open_closest(app)
    device.tap(text=f".*: {STOP}.*", id="cs_list_item_station_distance")
    visit("closest")
    expected = dict.fromkeys(("search", "closest"), "right")
    return seen == expected, expected, seen


def stand_at_stop(app, site):
    """The user is at the stop, and the site has one line for it."""
    give(app, site, STOP, answer(app, BUS_76))
    spot = app.query(app.bundled, f"select STAT_LONGITUDE, STAT_LATITUDE from SOF_STAT where STAT_NUMBER = {STOP}")[0]
    app.device.run("emu", "geo", "fix", *map(str, spot))


def open_closest(app):
    """The list of the closest stops, when it knows where the user is."""
    device = app.device
    app.menu(MENU_CLOSEST)
    device.wait_screen("ClosestStationsList")
    if not device.wait(lambda: device.find(text=f".*: {STOP}.*", id="cs_list_item_station_distance", limit=1), 60):
        raise Fail(f"stop {STOP} is in the closest stops", device.texts("cs_list_item_station_distance"))


def rows_over(device, x, y):
    """How many rows of text has the white window over the sign of a stop at this place? The map is one picture for adb, so the rows are counted in the
    screenshot, upwards from the lower end of the window, which is 44dp over the place. Two rows have only white pixels between them."""
    dp = int(re.findall(r"\d+", device.shell("wm density"))[-1]) / 160
    half = round(150 * dp)
    shown = [[min(row[at:at + 3]) for at in range(0, len(row), 4)]
             for row in reversed(device.pixels([x - half, round(y - 220 * dp), x + half, round(y - 47 * dp)], 0))]
    side = half
    while side > 0 and shown[0][side - 1] > 250:
        side -= 1
    found, in_row = 0, False
    for row in shown:
        if row[side + round(dp)] <= 250:  # a place without text, at the side of the window: here the window ends
            break
        has_text = min(row[side + round(dp):2 * half - side - round(dp)]) < 140
        found += has_text and not in_row
        in_row = has_text
    return found


def from_map(app, site):
    """The user taps the sign of the stop on the map and then the small window over it. Then the map of the stop and the map of the line are opened too.
    The window has the name with the number, what stops there and the distance, and without what stops there on the map of the stop.
    The window on the map of a line is left out, its rows are in StationMapTest."""
    device = app.device
    stand_at_stop(app, site)
    app.start()
    open_closest(app)
    device.tap(id="action_cs_list_map")
    device.wait_screen("ClosestStationsMap")
    left, top, right, bottom = device.box(description=MAP_VIEW)
    if not device.wait(lambda: re.search(r": [1-9]\d*$", "".join(device.texts("action_bar_subtitle", limit=1))), 40):
        raise Fail("the map has stops", device.texts("action_bar_subtitle"))
    time.sleep(5)  # the map moves to the position
    for _ in range(2):  # closer, because the sign of the stop on the other side of the street can take the tap
        if device.find(description=ZOOM_IN, limit=5):
            device.tap(description=ZOOM_IN)
            time.sleep(2)
    x, y = (left + right) // 2, (top + bottom) // 2
    dp = int(re.findall(r"\d+", device.shell("wm density"))[-1]) / 160
    device.shell(f"input tap {x} {y - 12 * dp:.0f}")  # the sign of the stop stands on the position
    time.sleep(3)
    device.screenshot("line-map-sign")
    seen = {"closest": rows_over(device, x, y)}
    device.shell(f"input tap {x} {y - 65 * dp:.0f}")  # the small window over it
    if not device.wait(lambda: device.screen() == ARRIVALS, 20):
        if "Authorization failure" in device.shell(f"logcat -d --pid=$(pidof {PACKAGE}) | grep -m 1 'Authorization failure'"):
            raise Skip("the map has no picture and no signs without a map key, so it is checked only on the Mac")
        raise Fail(f"the arrivals of stop {STOP} open from the map", f"the screen is {device.screen()}")
    device.tap(id="action_vb_time_map")
    device.wait_screen("StationMap")
    time.sleep(6)
    left, top, right, bottom = device.box(description=MAP_VIEW)
    x, y = (left + right) // 2, (top + bottom) // 2
    device.shell(f"input tap {x} {y - 12 * dp:.0f}")  # the window is not always open by itself
    time.sleep(3)
    seen["one stop"] = rows_over(device, x, y)
    device.screenshot("line-map-one-stop")
    device.back(ARRIVALS)
    seen["the stops"] = open_line(app, BUS_76, ends(app, BUS_76))
    expected = {"closest": 3, "one stop": 2, "the stops": "right"}
    return seen == expected, expected, seen


def from_widget(app, site):
    device = app.device
    give(app, site, STOP, answer(app, BUS_76))
    add(app)
    expect_minutes(app, [("76", 5)], "when it is new")
    device.tap(id="arrivals_widget_line")
    device.wait_screen("ArrivalsWidgetStationActivity", 20)
    tap_line(app, BUS_76[0])
    where = place(app, BUS_76, ends(app, BUS_76))
    device.shell("input keyevent KEYCODE_BACK")
    device.wait(lambda: device.screen() == "ArrivalsWidgetStationActivity", 10)
    seen = where, device.screen()
    return seen == ("right", "ArrivalsWidgetStationActivity"), ("right", "ArrivalsWidgetStationActivity"), seen


def reds(device, boxes):
    """How often each strong red is in these views. The edges of the letters are mixed with the black behind them, so the full colour is the most frequent."""
    found = collections.Counter()
    for box in boxes:
        for row in device.pixels(box, border=0):
            found.update(pixel for pixel in zip(row[::4], row[1::4], row[2::4]) if pixel[0] > 200 and pixel[1] < 140 and pixel[2] < 140)
    return found


def red(app, site):
    """The red text of the arrivals, of the history and of the page "Информация" in the theme AMOLED."""
    device, seen = app.device, {}
    app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="sofbusTheme">{THEMES["amoled"]}</string>'))
    open_arrivals(app, site, BUS_76)

    def see(name, id):
        device.texts(id)  # wait for it
        found = reds(device, [view["box"] for view in device.views() if view["id"].endswith(f"/{id}")])
        device.screenshot(f"line-red-{name}")
        most = found.most_common(1)
        seen[name] = "#{:02X}{:02X}{:02X}".format(*most[0][0]) if most and most[0][1] > 50 else f"no red text on {device.screen()}"
    see("arrivals", "cs_list_item_vehicle_time")
    app.start()
    app.menu(MENU_HISTORY)
    see("history", "history_item_search_date")
    app.start()
    app.menu(MENU_INFORMATION["bg"])
    see("information", "about_information")
    expected = dict.fromkeys(("arrivals", "history", "information"), "#{:02X}{:02X}{:02X}".format(*RED))
    return seen == expected, expected, seen


def light(device, box, neutral):
    """How many pixels in this box are light grey or white (the grey of the star is 176), or with neutral: how many are grey and lighter than black. And how many are not black at all."""
    found = [pixel for row in device.pixels(box, 0) for pixel in zip(row[::4], row[1::4], row[2::4])]
    wrong = sum(max(one) - min(one) <= 5 and max(one) > 10 if neutral else min(one) > 200 for one in found)
    return wrong, sum(max(one) > 60 for one in found)


def star(app, site):
    """The theme AMOLED: the star in the bar of the arrivals has no white line around it, and the picture of the empty favourites has no grey spot
    to the right of its star. The spot is a shadow, and a shadow is not seen on black."""
    device, seen = app.device, {}
    app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="sofbusTheme">{THEMES["amoled"]}</string>'))
    open_arrivals(app, site, BUS_76)
    for name in ("full", "empty"):
        box = device.box(id="action_vb_time_favourites")
        time.sleep(1)
        seen[name] = light(device, box, neutral=False)
        device.screenshot(f"star-amoled-{name}")
        device.tap_box(box)
        time.sleep(3)
    app.set_favourites([])
    app.start()
    app.open_tab(TAB_FAVOURITES)
    left, top, right, _ = device.box(id="favourites_list_empty_image")
    time.sleep(1)
    size = 512 / 3 * int(re.findall(r"\d+", device.shell("wm density"))[-1]) / 160  # the picture is a square in the middle of its view
    start = (left + right - size) / 2
    place = [round(edge) for edge in (start + 0.80 * size, top + 0.72 * size, start + 0.94 * size, top + 0.88 * size)]
    whole = [round(edge) for edge in (start, top, start + size, top + size)]
    seen["favourites"] = light(device, place, neutral=True)[0], light(device, whole, neutral=True)[1]
    device.screenshot("star-amoled-favourites")
    good = all(wrong <= 3 and drawn > 300 for wrong, drawn in seen.values())
    return good, "a star and a picture (more than 300 pixels), up to 3 light pixels in the star and up to 3 grey ones in the place of the shadow", f"(wrong, drawn): {seen}"


def bar_icon(device):
    """The icon in the bar at the top. Return the width of its gold oval in dp, and how much the colour in the four corners around the oval is
    different from the bar (0 to 255). The oval has nothing around it, so the corners show the bar."""
    box, scale = on_picture(device, device.box(id="android:id/home"))
    rows = device.pixels(box, 0)
    places = gold_places(rows)
    if len(places) < 50:
        return 0, []
    across, down = zip(*places)
    left, right, top, bottom = min(across), max(across), min(down), max(down)
    inside = (right - left) // 30
    line, _ = on_picture(device, device.box(id="android:id/action_bar(_container)?"))
    bar = device.pixels(line, 0)
    corners = []
    for y in (top + inside, bottom - inside):
        whole = bar[y + box[1] - line[1]]
        usual = collections.Counter(zip(whole[::4], whole[1::4], whole[2::4])).most_common(1)[0][0]
        corners += [max(abs(one - other) for one, other in zip(rows[y][x * 4:x * 4 + 3], usual)) for x in (left + inside, right - inside)]
    density = int(re.findall(r"\d+", device.shell("wm density"))[-1])
    return round((right - left + 1) / scale * 160 / density), corners


def bar_icons(theme):
    """The bar at the top of every screen shows the known oval and nothing around it."""
    def check(app, site):
        device, seen = app.device, {}
        app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" /><string name="appLanguage">bg</string>'
                                        f'<string name="sofbusTheme">{THEMES[theme]}</string>'))

        def see(name):
            time.sleep(1.5)
            seen[name] = bar_icon(device)
            device.screenshot(f"bar-icon-{theme}-{name}")
        app.start()
        device.box(id="sofbus24_pager")
        see("home")
        open_arrivals(app, site, BUS_76)
        see("arrivals")
        open_line(app, BUS_76, ends(app, BUS_76))
        see("stops")
        with screen_size(app, *SMALL_TABLET):
            open_arrivals(app, site, BUS_76, screen=f"{ARRIVALS}Dialog")
            see("tablet")
        good = all(width >= (40 if name == "tablet" else 28) and max(corners) <= 6 for name, (width, corners) in seen.items())
        return good, "an oval of 28 dp or more (tablet 40), and the colour of the bar in its four corners (a difference up to 6)", seen
    return with_site(check)


ALL = {"line-kinds": with_site(kinds_of(ONE_WAY)), "line-last-stop": with_site(kinds_of(LAST_STOP)), "line-ask": with_site(ask),
       "line-unknown": with_site(unknown, oldest=30), "line-english": with_site(english), "line-tablet": with_site(tablet), "line-rotate": with_site(rotate),
       "line-double": with_site(double), "line-back": with_site(back), "line-chain": with_site(chain), "line-chain-tablet": with_site(chain_tablet), "line-chain-stopped": with_site(chain_stopped),
       "line-ways": with_site(ways), "line-map": with_site(from_map), "line-widget": with_site(from_widget),
       "line-red": with_site(red), "star-amoled": with_site(star), **{f"bar-icon-{theme}": bar_icons(theme) for theme in THEMES}}
