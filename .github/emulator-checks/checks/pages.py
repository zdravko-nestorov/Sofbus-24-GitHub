"""The checks of single screens: "back" with the open menu, the largest font, the buttons of Android in landscape, the information and
the page of the site."""
import contextlib
import re
import socket
import threading
import time
import urllib.request

import sofiatraffic
from app import HOME, HOME_SCREENS, HOME_STANDARD, ICON, PACKAGE, SETTINGS, SETTLE, TAB_FAVOURITES, TAB_SCHEDULE, preferences
from closest import turn
from device import Fail, Skip
from fakesite import FAVOURITE, with_site

LARGEST = "2.0"  # the largest font of Android 14 and newer
STOP, NAME = "2696", "РАЗКЛОНА ЗА ДРАГАЛЕВСКИ МАНАСТИР - ПО ЖЕЛАНИЕ"  # the stop with the longest name
LINES = {"1.0": 2, LARGEST: 3}  # the name and the number need at least so many lines on a phone
HISTORY = "shared_prefs/search_history.xml"
MENU_HISTORY = "История"
MENU_INFORMATION = {"bg": "Информация", "en": "Information"}
LINKS = {"https://zdravko-nestorov.github.io/Sofbus-24/privacy/", "https://policies.google.com/privacy", "https://maps.google.com/help/terms_maps/",
         "https://creativecommons.org/licenses/by/4.0/", "https://www.sofiatraffic.bg"}
# 100 pixels or more in the colour of the links, or in the red of the important text, which its links have too
UNDERLINE = re.compile(rb"(?s)(?:\x33\xb5\xe5.){100,}|(?:\xff\x00\x00.){100,}")
BUTTONS = "com.android.internal.systemui.navbar.threebutton"
STATE_LIMIT = 120_000  # bytes: 100 KB for the page and a little for the views. Android closes the app at several hundred KB


def boxes(device):
    """The boxes of all views on the screen: {id: [box, ...]}."""
    found = {}
    for view in device.views():
        found.setdefault(view["id"].split("/")[-1], []).append(view["box"])
    return found


def cross(one, two):
    return one[0] < two[2] and two[0] < one[2] and one[1] < two[3] and two[1] < one[3]


def covered(found, upper, lower):
    """The pairs of these two views that cover each other.

    Every view is compared with every other one: Android lists two views that cover each other by their left edge, not from top to bottom.
    """
    return [(one, two) for one in found.get(upper, []) for two in found.get(lower, []) if cross(one, two)]


@contextlib.contextmanager
def largest_font(device, id):
    """The largest font of Android. It waits until this view has a new size."""
    before = boxes(device).get(id)
    with device.kept("system font_scale"):
        device.shell(f"settings put system font_scale {LARGEST}")
        if not device.wait(lambda: boxes(device).get(id) not in (None, before), 20):
            raise Fail("the screen shows the largest font", f"{id} has the same size as before")
        yield


# The home screens

def back(app, options):
    """'Back' closes the open side menu and nothing more. The next 'back' closes the app."""
    device = app.device
    app.fresh(auto_update=False)
    seen = {}
    for home, screen in HOME_SCREENS.items():
        app.write(HOME, preferences(f'<int name="user_choice" value="{home}" />'))
        app.start()
        time.sleep(SETTLE)
        device.tap(id="android:id/home")
        if not device.find(id="navigation_drawer_list_text"):
            raise Fail(f"the side menu of {screen} opens", f"no menu, the screen is {device.screen()}")
        device.shell("input keyevent KEYCODE_BACK")
        time.sleep(2)
        stays = device.screen() == screen and not device.find(id="navigation_drawer_list_text", limit=0)
        device.shell("input keyevent KEYCODE_BACK")
        seen[screen] = stays, device.wait(lambda: PACKAGE not in device.focus(), 10)
    show = "; ".join(f"{screen}: 'back' closes only the menu {{}}, the next one the app {{}}" for screen in seen)
    return (all(all(pair) for pair in seen.values()), show.format(*[True] * 2 * len(seen)),
            show.format(*(value for pair in seen.values() for value in pair)))


# The largest font

def height(box):
    return box[3] - box[1]


def name_is_shown(found, font, normal_line):
    """The whole name of the stop with its number is on the picture and not under the button.

    A text that is cut looks the same to adb as a whole one. So its height must be enough for all its lines. The text with the
    time below it has lines of nearly the same size. It is one line with the normal font (normal_line is its height), and it can
    be two with the largest one.
    """
    name, information = found["vb_time_station_caption"][0], found["vb_time_current_time"][0]
    picture, button = found["vb_time_street_view"][0], found.get("vb_time_street_view_button", [[0, 0, 0, 0]])[0]
    line = height(information) / max(1, round(height(information) / (normal_line * float(font))))
    lines = round(height(name) / line - 0.2)
    return lines >= LINES[font] and picture[1] <= name[1] and name[3] <= picture[3] and not cross(name, button), lines


def boxes_with_name(device):
    """The boxes of the arrivals. The name of the stop comes together with its picture from the internet, so it can be later than the rows."""
    if not device.find(id="vb_time_current_time", limit=40):
        raise Fail("the name of the stop is above the arrivals", "after 40 seconds there are only the rows, and the circle that turns is in the place of the name")
    return boxes(device)


def font_arrivals(app, site):
    """The arrivals of the stop with the longest name, with the normal and with the largest font."""
    device = app.device
    app.start()
    app.set_favourites([(STOP, NAME)])
    app.start()
    app.open_tab(TAB_FAVOURITES)
    device.tap(**FAVOURITE)
    device.wait_screen("VirtualBoardsTime")
    if not device.find(id="cs_list_item_vehicle_time"):
        raise Fail("the arrivals are on the screen", f"no arrivals, the screen is {device.screen()}")
    found = boxes_with_name(device)
    normal_line = height(found["vb_time_current_time"][0])
    normal = name_is_shown(found, "1.0", normal_line)
    with largest_font(device, "vb_time_station_caption"):
        device.find(id="cs_list_item_vehicle_time")
        found = boxes_with_name(device)
        largest = name_is_shown(found, LARGEST, normal_line)
        times = covered(found, "vb_time_item_vehicle_direction", "cs_list_item_vehicle_time")
        shown = "vb_time_item_vehicle_direction" in found and "cs_list_item_vehicle_time" in found
    show = "the whole name is shown: normal font {}, largest font {}; the times cover the text: {}".format
    return (normal[0] and largest[0] and shown and not times, show(True, True, False),
            f"{show(normal[0], largest[0], bool(times) if shown else 'no rows')} (lines of the name: {normal[1]} and {largest[1]}{f', covered: {times[0]}' if times else ''})")


def show_history(app):
    """Open the history with 4 searches."""
    app.fresh(auto_update=False)
    app.write(HISTORY, preferences('<int name="next_search_number" value="5" />' + "".join(
        f'<string name="value_{i}">{NAME} ({STOP})</string><string name="date_{i}">28.12.2026, 12:00:0{i}</string><string name="type_{i}">BTT</string>'
        for i in range(1, 5))))
    app.start()
    app.menu(MENU_HISTORY)
    app.device.wait_screen("History")
    if not app.device.find(id="history_item_search_date"):
        raise Fail("the history has rows", "no rows on the screen")


def font_history(app, options):
    """The history with the largest font."""
    show_history(app)
    with largest_font(app.device, "history_item_search_date"):
        found = boxes(app.device)
    dates = covered(found, "history_item_search_type", "history_item_search_date")
    rows = len(found.get("history_item_search_date", []))
    return (rows > 0 and not dates, "the date covers the text: False",
            f"the date covers the text: {bool(dates)} ({rows} rows{f', covered: {dates[0]}' if dates else ''})")


# The buttons of Android

@contextlib.contextmanager
def three_buttons(device):
    """Android shows its three buttons. In landscape they are at the side of the screen."""
    before = re.findall(r"\[x\] (com\.android\.internal\.systemui\.navbar\.\w+)", device.shell("cmd overlay list"))
    try:
        device.shell(f"cmd overlay enable-exclusive --category {BUTTONS}")
        time.sleep(5)  # all screens are made again, and Android 11 puts the rotation back in this time
        yield
    finally:
        for name in before:
            device.shell(f"cmd overlay enable-exclusive --category {name}")


def button_bar(device):
    """The box of the buttons at the side of the screen."""
    text = device.shell("dumpsys window")
    bars = [[int(number) for number in bar] for bar in re.findall(r"type=(?:navigationBars|ITYPE_NAVIGATION_BAR)\b[^\n]*?frame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", text)]
    # Android 11 says it only at the window of the buttons, and Android 7 there only as a place and a size
    for window in re.split(r"\n  Window #", text):
        if re.match(r"\d+ Window\{\S+ \S+ NavigationBar\d*\}", window):
            bars += [[int(number) for number in bar] for bar in re.findall(r"\bmFrame=\[(\d+),(\d+)\]\[(\d+),(\d+)\]", window)]
            size, place = re.search(r"Requested w=(\d+) h=(\d+)", window), re.search(r"mShownPosition=\[(\d+),(\d+)\]", window)
            if size and place:
                (width, height), (left, top) = map(int, size.groups()), map(int, place.groups())
                bars.append([left, top, left + width, top + height])
    return next((bar for bar in bars if 0 < bar[2] - bar[0] < bar[3] - bar[1]), None)


def buttons(app, options):
    """The list ends before the buttons, on both sides of the phone."""
    device = app.device
    show_history(app)
    seen = {}
    with device.kept("system accelerometer_rotation", "system user_rotation"), three_buttons(device):
        for side, rotation in (("right", 1), ("left", 3)):
            turn(device, rotation)
            if not device.wait(lambda: button_bar(device), 10):
                (device.out / "pages-buttons-window.txt").write_text(device.shell("dumpsys window"))
                raise Skip(f"Android shows no buttons at the side of the screen in rotation {rotation}")
            device.find(id="history_item_search_date")
            bar, rows = button_bar(device), boxes(device).get("history_item_search_date", [])
            seen[side] = bool(rows) and not any(cross(row, bar) for row in rows), bar, rows[:1]
    show = "no row is under the buttons on the right {}, on the left {}".format
    return (all(result[0] for result in seen.values()), show(True, True),
            f"{show(*(result[0] for result in seen.values()))} ({', '.join(f'buttons {bar}, row {row}' for _, bar, row in seen.values())})")


# The screen "Information"

def newest_address(log, intents):
    """The address of the last page in the lists of Android. They also have the pages from before, and only the log knows which one is the last. From
    Android 12 on the log has no more than the name of the site."""
    opened = re.findall(r"START u0 \{act=android\.intent\.action\.VIEW \S*\s*dat=(https?://[^/\s]+)", log)
    return [address for address in re.findall(r"act=android\.intent\.action\.VIEW \S*\s*dat=(https?://\S+)", intents)
            if opened and re.match(r"https?://[^/\s]+", address)[0] == opened[-1]]


def opened_address(app, number):
    """The address that the tap with this number opened in another app. Then close that app and wait for the information."""
    device = app.device
    if not device.wait(lambda: device.focus() and PACKAGE not in device.focus(), 5):
        return "nothing opens"
    # The first screen of a new Chrome takes the place of the page. Then only the list of the intents has the address
    found = []
    device.wait(lambda: found.extend(newest_address(device.shell("logcat -d -b system -b main").rpartition(f"LinkTap : {number}")[2],
                                                    device.shell("dumpsys activity activities; dumpsys activity intents"))) or found, 10)
    for package in set(re.findall(r"ActivityRecord\{\S+ u\d+ ([\w.]+)/", device.shell("dumpsys activity activities"))) - {PACKAGE}:
        if "launcher" not in package:
            device.shell(f"am force-stop {package}")
    if not device.wait(lambda: device.screen() == "About", 5):
        # The first screen of a new Chrome is a task of its own on Android 10, and after it comes the home screen. So the user goes back to the app
        device.shell(f"am start -n {PACKAGE}/{PACKAGE}.HomeScreenSelect")
    device.wait_screen("About", 10)
    time.sleep(1.5)  # Android loses a tap on a window that still moves
    return found[0] if found else "unknown"


def scroll_to_end(device, box):
    for _ in range(12):
        before = device.pixels(box)
        for _ in range(4):
            device.swipe_up(box)
        time.sleep(1)
        if device.pixels(box) == before:
            return
    raise Fail("the information has an end", "it scrolls for ever")


def swipe_down(device, box):
    """Go back by half of the text on the screen."""
    middle, step = (box[0] + box[2]) // 2, (box[3] - box[1]) // 4
    device.shell(f"input swipe {middle} {box[1] + step} {middle} {box[3] - step} 400")
    time.sleep(1)


def links_on_screen(device, box):
    """The places of the links, from top to bottom. The line under a link has its colour from one end to the other."""
    found, last = [], -1
    for y, row in enumerate(device.pixels(box, border=0), box[1]):
        runs = [((run.start() + run.end()) // 8 + box[0], y) for run in UNDERLINE.finditer(row)]
        if runs and y > last + 10:  # a thick line has some rows of pixels
            found += runs
        last = y if runs else last
    return found


def information(language, rotation):
    """Make a check for the information with the largest font: the user can scroll to its end, and every link there opens its page."""
    def check(app, options):
        device = app.device
        app.fresh(auto_update=False)
        app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'))
        app.start()
        app.menu(MENU_INFORMATION[language])
        device.wait_screen("About")
        device.find(id="about_information")
        found, taps = set(), 0

        def show(screen):
            """Turn the phone and scroll to this screen of links, counted from the end of the text."""
            turn(device, rotation)
            scroll_to_end(device, device.find(id="about_information"))
            for _ in range(screen):
                swipe_down(device, device.find(id="about_information"))

        with device.kept("system accelerometer_rotation", "system user_rotation"), largest_font(device, "about_information"):
            show(0)
            for screen in range(4):  # with the largest font the links can be on more than one screen
                box = device.find(id="about_information")
                places = links_on_screen(device, box)
                # A link can have some lines. The first and the last line are most often two different links
                for x, y in places[-1:] + places[:1] + places[1:-1]:
                    taps += 1
                    device.shell(f"log -t LinkTap {taps}; input tap {x} {y - 20}")
                    found.add(opened_address(app, taps))
                    if found >= LINKS:
                        break
                    if device.shell("settings get system user_rotation") != str(rotation):
                        show(screen)  # the home screen of Android 10 stands only upright, and the phone stays so after it
                if found >= LINKS:
                    break
                swipe_down(device, box)
        return found == LINKS, f"the end of the text has {len(LINKS)} links: {sorted(LINKS)}", f"{len(found)} links: {sorted(found)}"
    return check


# The page of the site

def expect_site(app):
    """Skip when the site cannot be opened from here, because then the app cannot open it too."""
    if not app.device.has_network():
        raise Skip("the emulator has no network")
    try:
        urllib.request.urlopen(f"{sofiatraffic.SITE}/public-transport", timeout=15).close()
    except OSError as error:
        raise Skip(f"the site sofiatraffic.bg does not answer: {type(error).__name__} {error}")


def open_page(app):
    """Open the page of the site from a metro line."""
    device = app.device
    app.open_tab(TAB_SCHEDULE)
    device.tap(id="schedule_metro_tab")
    device.tap(id="schedule_item_vehicle_caption")
    device.tap(id="android:id/text1")
    device.wait_screen("PublicTransport")
    device.tap(id="action_pt_site")
    device.wait_screen("WebPage")


def is_loaded(device):
    """The page is visible, and not the circle or the error. The app itself says it, because uiautomator gives no answer while the map of
    the site moves."""
    found = re.findall(r"\{\w+ ([VIG])\S* .*? app:id/(web_page\w*)\}", device.shell("dumpsys activity top"))
    state = {view: letter for letter, view in found}  # V is visible, I invisible, G gone
    return [state.get(view) for view in ("web_page", "web_page_loading", "web_page_error")] == ["V", "G", "G"]


def relay(source, target):
    with contextlib.suppress(OSError):
        while data := source.recv(65536):
            target.sendall(data)
    with contextlib.suppress(OSError):
        target.shutdown(socket.SHUT_WR)


def proxy_client(client, open_again):
    """One connection to the proxy of slow_network(). It waits, and then goes to the site that it asked for."""
    with client, contextlib.suppress(OSError, ValueError, IndexError):
        asked = b""
        while b"\r\n\r\n" not in asked:
            part = client.recv(65536)
            if not part:
                return
            asked += part
        open_again.wait(120)
        method, address = asked.split(b" ")[:2]
        if method != b"CONNECT":  # the site has only https
            client.sendall(b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\n\r\n")
            return
        host, port = address.decode().rsplit(":", 1)
        with socket.create_connection((host, int(port)), timeout=20) as site:
            site.settimeout(None)
            client.sendall(b"HTTP/1.1 200 OK\r\n\r\n")
            back = threading.Thread(target=relay, args=(site, client), daemon=True)
            back.start()
            relay(client, site)
            back.join(60)


@contextlib.contextmanager
def slow_network(device):
    """A proxy that accepts and does not answer, so the page loads for ever. It gives a function that opens the way to the site again.

    Nothing is lost, so the page that waits comes then. It works only for new connections.
    """
    open_again = threading.Event()

    def accept(server):
        with contextlib.suppress(OSError):  # the server is closed at the end
            while True:
                threading.Thread(target=proxy_client, args=(server.accept()[0], open_again), daemon=True).start()
    with socket.create_server(("127.0.0.1", 0)) as server:
        threading.Thread(target=accept, args=(server,), daemon=True).start()
        try:
            device.shell(f"settings put global http_proxy 10.0.2.2:{server.getsockname()[1]}")
            yield open_again.set
        finally:
            open_again.set()
            device.shell("settings put global http_proxy :0")  # without this Android keeps the old one until the next boot
            for name in ("http_proxy", "global_http_proxy_host", "global_http_proxy_port", "global_http_proxy_exclusion_list", "global_proxy_pac_url"):
                device.shell(f"settings delete global {name}")


def skip_old_browser(device):
    """The page did not open. The log says if the browser of the emulator cannot read the scripts of the site."""
    if "Uncaught SyntaxError" in device.shell("logcat -d | grep chromium | grep sofiatraffic.bg"):
        raise Skip("the browser of this emulator is too old for the scripts of the site")


def web_rotate(app, options):
    """The network is slow, and the user turns the phone before the page is there."""
    device = app.device
    expect_site(app)
    app.fresh(auto_update=False)
    app.start()
    if device.api < 26:  # its browser can be too old for the site. Then no page comes, with or without a rotation
        open_page(app)
        loaded = device.wait(lambda: is_loaded(device), 60)
        skip_old_browser(device)
        if not loaded:
            raise Fail("the page of the site opens before the rotation", "it does not open in 60 seconds")
        app.start()
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        with slow_network(device) as open_again:
            open_page(app)
            time.sleep(3)
            turn(device, 1)
            if is_loaded(device):
                raise Skip("the page did not wait for the network")
            open_again()
            loaded = device.wait(lambda: is_loaded(device), 60)
    return loaded, "the page is shown after the rotation: True", f"the page is shown after the rotation: {loaded}"


def saved_state(device):
    """The size in bytes of what Android keeps for the page while the app is in the background. None when there is nothing."""
    records = re.split(r"\* Hist +#\d+: ", device.shell("dumpsys activity activities"))
    record = next((text for text in records if re.match(rf"ActivityRecord\{{\S+ u\d+ {PACKAGE}/\S*WebPage\b", text)), "")
    size = re.search(r"mIcicle=Bundle\[mParcelledData\.dataSize=(\d+)\]", record)
    return int(size[1]) if size else None


def web_state(app, options):
    """The user leaves the page of the site. Android stops the app in the background, and the user comes back."""
    device = app.device
    expect_site(app)
    app.fresh(auto_update=False)
    app.stop()
    device.shell(ICON)  # the user comes back with the icon, and Android finds the open page only after the same kind of start
    device.wait_screen(HOME_SCREENS[HOME_STANDARD])
    open_page(app)
    loaded = device.wait(lambda: is_loaded(device), 60)
    skip_old_browser(device)  # it can also show an empty page
    if not loaded:
        raise Fail("the page of the site opens", "it does not open in 60 seconds")
    time.sleep(SETTLE)  # the page saves its data after it is shown
    app.leave()
    device.wait(lambda: saved_state(device), 10)
    size = saved_state(device)
    if not size:
        raise Fail("Android keeps the state of the page", "there is no state")
    app.leave_and_return()
    device.wait_screen("WebPage")
    loaded = device.wait(lambda: is_loaded(device), 40)
    return (size < STATE_LIMIT and loaded, f"the saved state is under {STATE_LIMIT} bytes, the page is there again True",
            f"the saved state is {size} bytes, the page is there again {loaded}")


ALL = {"pages-back": back, "pages-font-arrivals": with_site(font_arrivals), "pages-font-history": font_history, "pages-buttons": buttons,
       "pages-information-bg": information("bg", 0), "pages-information-en": information("en", 1),
       "pages-web-rotate": web_rotate, "pages-web-state": web_state}
