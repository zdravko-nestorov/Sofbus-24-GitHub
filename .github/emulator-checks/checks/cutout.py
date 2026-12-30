"""The camera in the screen: in landscape no text and no button of a screen is under it, on the left and on the right side.

From Android 15 an application draws on the whole screen, also around the camera. Before that Android itself leaves this place empty.
"""
import re
import time

from app import PACKAGE, SETTINGS, TAB_FAVOURITES, TAB_SCHEDULE, TAB_SEARCH, preferences
from device import Fail, Skip
from fakesite import with_site
from look import nodes
from pages import cross
from walk import STOP

EMULATION = "com.android.internal.display.cutout.emulation.tall"  # a phone of the emulator can be without a camera
SIDES = {"left": 1, "right": 3}
ANSWER = '{"1": {"id": 1, "name": "94", "ext_id": "A94", "type": 1, "route_name": "А - Б", "last_stop": "TB0682", "details": [{"t": 5}, {"t": 17}]}}'
MAP = "Google Map|Google карта|Карта в Google|Map"


def camera(device):
    """The part of the screen beside the camera that Android calls not safe: [left, top, right, bottom], as wide as the camera."""
    text = device.shell("dumpsys window displays")
    size = re.search(r"cur=(\d+)x(\d+)", text)
    found = re.search(r"DisplayCutout\{insets=Rect\((\d+), (\d+) - (\d+), (\d+)\)", text)
    if not found or not size:
        return None
    (width, height), (left, _, right, _) = map(int, size.groups()), map(int, found.groups())
    return [0, 0, left, height] if left else [width - right, 0, width, height] if right else None


def turned(app, side):
    device = app.device
    device.shell(f"settings put system accelerometer_rotation 0; settings put system user_rotation {SIDES[side]}")
    if not device.wait(lambda: camera(device), 15):
        raise Skip(f"in landscape Android {device.api} says nothing about a camera")
    time.sleep(2)


def start_turned(app, side):
    """Start the app again in landscape.

    While the app is stopped, the home screen of the older versions turns the phone to portrait. Once Android 11 left it so also after the start.
    """
    app.start()
    if not app.device.wait(lambda: camera(app.device), 10):
        print("NOTE  Android left the phone in portrait after the start, so it is turned again", flush=True)
        app.device.shell("settings put system user_rotation 0; sleep 1")
        turned(app, side)


def open_tab(app, number):
    """In landscape the tabs are in the bar with the title."""
    found = []

    def look():
        found[:] = [node["box"] for node in nodes(app.device) if node["class"] == "ActionBar$Tab"]
        return len(found) > number
    began = time.time()
    there = app.device.wait(look, 30)
    if there and time.time() - began > 5:
        print(f"NOTE  the tabs came after {time.time() - began:.0f} s", flush=True)
    if not there:
        app.device.screenshot("cutout-no-tabs")
        said = app.device.shell("uiautomator dump /sdcard/tabs.xml 2>&1; grep -o 'class=\"[^\"]*' /sdcard/tabs.xml | sort | uniq -c")
        raise Fail(f"the bar has tab number {number + 1}", f"{len(found)} tabs on the screen {app.device.screen()}. The views: {said[:500]}")
    app.device.tap_box(found[number])


def screens(app, side, look):
    """Open every screen that a user can open and look at it."""
    device = app.device

    def visit(name, screen, content, back_to, **view):
        device.tap(**view)
        device.wait_screen(screen)
        device.find(id=content, limit=30)
        look(name)
        device.back(back_to)

    def menu(name, item, screen, content):
        app.menu(item)
        device.wait_screen(screen)
        device.find(id=content, limit=30)
        look(name)
        device.back("Sofbus24")

    for name, tab in (("favourites", TAB_FAVOURITES), ("search", TAB_SEARCH), ("schedule", TAB_SCHEDULE)):
        open_tab(app, tab)
        look(name)
    device.tap(id="android:id/home")
    look("menu")
    start_turned(app, side)
    device.tap(id="action_more")
    look("more")
    visit("edit-tabs", "EditTabs", "edit_tabs_name", "Sofbus24", text="Начален екран", id="android:id/title")
    menu("history", "История", "History", "action_bar_title")
    menu("settings", "Настройки", "Preferences", "action_pref_reset")
    menu("information", "Информация", "About", "about_information")
    menu("closest", "Най-близки спирки", "ClosestStationsList", "cs_list_item_station_caption")
    app.menu("Маршрутни промени")
    device.wait_screen("RouteChanges")
    look("route-changes")
    if device.find(id="route_changes_item_title", limit=3):
        visit("route-changes-news", "RouteChangesNews", "action_bar_title", "RouteChanges", id="route_changes_item_title")
    device.back("Sofbus24")
    visit("vehicles", "DroidTrans", "droidtrans_stations", "Sofbus24", id="action_droidtrans")
    visit("map", "ClosestStationsMap", "action_bar_title", "Sofbus24", id="action_closest_stations_map")
    open_tab(app, TAB_SCHEDULE)
    device.tap(id="schedule_item_vehicle_caption")
    device.tap(id="android:id/text1")
    device.wait_screen("PublicTransport")
    device.find(id="pt_item_station_name", limit=30)
    look("line")
    visit("line-map", "StationRouteMap", "action_bar_title", "PublicTransport", id="action_pt_route_map")
    visit("web-page", "WebPage", "action_web_page_refresh", "PublicTransport", id="action_pt_site")
    start_turned(app, side)
    open_tab(app, TAB_FAVOURITES)
    device.tap(id="favourites_item_bar")
    device.wait(lambda: device.screen().startswith("VirtualBoardsTime"), 40)
    device.find(id="cs_list_item_vehicle_time", limit=30)
    look("arrivals")
    visit("stop-map", "StationMap", "action_bar_title", "VirtualBoardsTime", id="action_vb_time_map")
    device.shell(f"am start -n {PACKAGE}/{PACKAGE.removesuffix('.main')}.widget.ArrivalsWidgetActivity --ei appWidgetId 1")
    look("widget-settings")


def cutout(side):
    def check(app, site):
        device = app.device
        if device.api < 28:
            raise Skip(f"API {device.api} knows nothing about a camera in the screen, it is new in API 28")
        wrong, seen = {}, []

        def look(name):
            time.sleep(1.5)
            device.screenshot(f"cutout-{side}-{name}")
            found = [node for node in nodes(device) if node["leaf"] and (node["text"] or node["clickable"]) and not re.fullmatch(MAP, node["name"])]
            under = sorted({node["id"] or node["text"] or node["name"] or node["class"] for node in found if cross(node["box"], camera(device) or [0] * 4)})
            seen.append(name if found else f"{name} is empty")
            if under or not found:
                wrong[name] = under or "nothing on it"
        site.write("good.json", ANSWER)
        app.start()
        app.set_favourites([(STOP, "ПЛ. ОРЛОВ МОСТ")])
        app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" /><string name="appLanguage">bg</string>'))
        added = not re.search(r"DisplayCutout\{insets=Rect\((?!0, 0 - 0, 0)", device.shell("dumpsys window displays"))
        if added:
            device.shell(f"cmd overlay enable {EMULATION}")
            time.sleep(5)
        try:
            app.start()
            turned(app, side)
            start_turned(app, side)
            screens(app, side, look)
        finally:
            app.stop()
            device.shell("settings put system user_rotation 0")
            if added:
                device.shell(f"cmd overlay disable {EMULATION}")
        return not wrong, f"nothing is under the camera on the {side} on {len(seen)} screens", wrong or "the same"
    return with_site(check, oldest=24)


ALL = {f"cutout-{side}": cutout(side) for side in SIDES}
