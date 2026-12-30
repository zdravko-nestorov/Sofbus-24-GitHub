"""The checks of the settings: every setting is changed on the screen and then changed back."""
import re
import time

from app import CONFIGURATION, PACKAGE, SETTINGS
from closest import turn
from device import Fail

MENU_SETTINGS = "Настройки|Settings"
EDIT_TABS = "Начален екран|Home Screen"
TABS = {"FavouritesTabVisibility": "Любими|Favourites", "SearchTabVisibility": "Търсене|Search", "ScheduleTabVisibility": "Разписание|Schedule"}

# Every setting: key, title, first value, other value. A list setting has the text of the value too.
COMMON = [
    ("sofbusTheme", "Тема|Theme", ("sofbusThemeLight", "Светла|Light"), ("sofbusThemeDark", r"Тъмна \(сива\)|Dark \(grey\)")),
    ("appLanguage", "Език|Language", ("bg", "Български"), ("en", "English")),
]
# The order counts. The blind view locks the type of the tabs and the pictures of the favourites, so they are changed before it
VIEW = [
    ("tabsType", "Начален екран|Home screen", ("tabsTypeIcon", "Изображение|Icon"), ("tabsTypeIconTitle", "Изображение и текст|Icon and title")),
    ("favouritesExpanded", "Любими|Favourites", False, True),
    ("blindView", "Незрящи хора|Blind people", False, True),
]
STOPS = [
    ("timeType", "Извлечена информация|Extracted information", ("timeRemaining", "Оставащо време|Remaining time"), ("timeBoth", "Двете времена|Both times")),
    ("vehicleExtras", "Допълнителни екстри|Допълнителна информация|Additional extras", True, False),
]
MAP = [
    ("stationsRadius", "Радиус около текущото местоположение|Current location radius", ("600", "600 .*"), ("2600", "2600 .*")),
    ("positionFocus", "Позициониране|Focus current position", False, True),
]
MARKERS = [
    ("markerType", "Вид на маркера върху картата|Map marker type", ("markerSkgtCars", "Превозни средства|Vehicles"), ("markerStandard", "Стандартен|Standard")),
    ("markerOptions", "Маркер на картата|Map marker", ("markerInfo", "Балонче с информация|Information snippet"), ("markerSchedule", r"Времена на пристигане \(показване.*|Times of arrival \(show.*")),
    ("automaticUpdate", "Автоматично обновяване на спирките|Automatic update of the stops", False, True),
]


def change(app, rows, setting, new):
    """Tap one setting, choose its new value, and look in the settings file of the app."""
    key, title = setting[:2]
    windows = app.device.windows(PACKAGE)
    app.device.tap_box(rows[title])
    if isinstance(new, tuple):
        app.device.tap(text=new[1], id="android:id/text1")
        new = new[0]
    if not app.device.wait(lambda: app.saved(SETTINGS).get(key) == new, 15):
        raise Fail(f"the setting {key} is saved as {new}", app.saved(SETTINGS).get(key))
    app.device.wait(lambda: app.device.windows(PACKAGE) <= windows, 15)  # the next tap must not hit the old dialog


def open_settings(app, settings):
    """Open the settings and scroll until all these settings are on the screen. Return their boxes by title."""
    device = app.device
    app.menu(MENU_SETTINGS)
    device.wait_screen("Preferences")
    titles = [setting[1] for setting in settings]
    for swipes in range(1, 6):  # every time a bit further
        views = device.views()  # adb waits until the list does not move
        rows = {title: view["box"] for view in views for title in titles
                if view["id"] == "android:id/title" and view["text"] in title.split("|")}
        if len(rows) == len(titles):
            return rows
        for _ in range(swipes):
            device.swipe_up(next((view["box"] for view in views if view["id"] == "android:id/list"), [0, 500, 1000, 1500]))
    raise Fail(f"the settings {', '.join(titles)} are on the screen", f"only {', '.join(rows)}")


def leave_settings(app):
    """Go back to the home screen. After some changes the app asks for a restart, and the answer is yes."""
    device = app.device
    device.shell("input keyevent KEYCODE_BACK")
    device.wait(lambda: device.screen() == "Sofbus24" or device.find(id="android:id/button1", limit=0), 40)
    if device.screen() != "Sofbus24":
        device.tap(id="android:id/button1")
    device.wait_screen("Sofbus24")


def part(settings, effect):
    """Make a check for some settings. The effect tells what the user sees, for example the language. It must change and come back."""
    def check(app, options):
        app.fresh(auto_update=False)
        app.start()
        seen = [effect(app)] if effect else []
        for order, value in ((settings, 3), (settings[::-1], 2)):
            rows = open_settings(app, settings)
            for setting in order:
                change(app, rows, setting, setting[value])
            leave_settings(app)
            app.start()
            app.device.wait_screen("Sofbus24")
            seen += [effect(app)] if effect else []
        first = {key: value[0] if isinstance(value, tuple) else value for key, _, value, _ in settings}
        last = {key: app.saved(SETTINGS).get(key) for key in first}
        if not effect:
            return last == first, f"every setting is saved, and at the end is {first}", f"at the end {last}"
        works = seen[0] == seen[2] and all(old != new for old, new in zip(seen[0], seen[1]))
        return (last == first and works, f"every setting is saved, changes what the user sees, and at the end is {first}",
                f"at the end {last}, seen first, changed and last: {seen}")
    return check


def look(app):
    """The name of the first tab shows the language. The brightness shows the theme."""
    subtitle, pager = app.device.texts("action_bar_subtitle"), app.device.find(id="sofbus24_pager")
    if not subtitle or not pager:
        raise Fail("the home screen shows its tabs", f"the screen is {app.device.screen()}")
    return subtitle[0], app.device.brightness(pager)


def tab_names(app):
    """The first tab has a name only when the tabs show text."""
    return [any(view["text"] for view in app.tab_views())]


def radius(app):
    """The title of the map with the closest stops is for example 'Stops within 600 metres radius: 36'."""
    device = app.device
    device.tap(id="action_closest_stations_map")
    device.wait_screen("ClosestStationsMap")
    title = "".join(device.texts("action_bar_subtitle", limit=40))
    device.back("Sofbus24")
    if not re.search(r"\d", title):
        raise Fail("the title of the map has the radius", f"'{title}'")
    return re.findall(r"\d+", title)[:1]


def open_tab_editor(app):
    """Return the box of the checkbox of every tab that is not locked."""
    device = app.device
    device.tap(id="action_more")
    device.tap(text=EDIT_TABS, id="android:id/title")
    device.wait_screen("EditTabs")
    names, views = device.texts("edit_tabs_name"), device.views()
    boxes = [view for view in views if view["id"].endswith("/edit_tabs_visible")]
    return {key: box["box"] for name, box in zip(names, boxes) for key, title in TABS.items() if name in title.split("|") and box["enabled"]}


def tabs(app, options):
    """Hide every tab that is not locked, and show it again. Look also after a new start."""
    app.fresh(auto_update=False)
    app.start()
    count, expected, actual = len(app.tabs()), [], []
    for visible in (False, True):
        boxes = open_tab_editor(app)
        for box in boxes.values():
            app.device.tap_box(box)
        app.device.tap(id="sofbus_24_edit_tabs_save")
        app.device.wait_screen("Sofbus24")
        for moment in ("saved", "after a start"):
            if moment == "after a start":
                app.start()
            expected.append(f"{moment} {dict.fromkeys(boxes, visible)} and {count if visible else count - len(boxes)} tabs")
            actual.append(f"{moment} {({key: app.saved(CONFIGURATION).get(key) for key in boxes})} and {len(app.tabs())} tabs")
        if not boxes:
            raise Fail("at least one tab is not locked", "all tabs are locked")
    return expected == actual, "; ".join(expected), "; ".join(actual)


def reset(app, options):
    """Reset the settings and answer "No" to the restart, two times, and turn the screen. The list shows the first values at once and
    stays between the bars of the screen."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()

    def place(first):
        """The box of the list with its first row. The row must not be under the bar at the top."""
        time.sleep(1.5)
        views = device.views()
        lists = [view["box"] for view in views if view["id"] == "android:id/list"]
        rows = [view["box"][1] for view in views if view["id"] == "android:id/title"]
        bar = next((view["box"][3] for view in views if view["id"] == "android:id/action_bar"), 0)
        device.screenshot(f"settings-reset-{first}")
        return (lists[0], min(rows) - lists[0][1], min(rows) >= bar) if lists and rows and bar else device.screen()

    def answer_no():
        device.tap(id="action_pref_reset")
        device.tap(id="android:id/button1")
        device.tap(text="Не|No", id="android:id/button2")
        device.wait(lambda: not device.find(id="android:id/button2", limit=0), 10)

    app.menu(MENU_SETTINGS)
    device.wait_screen("Preferences")
    seen = {"opened": place("opened")}
    setting = COMMON[0]

    def chosen():
        """The chosen theme in the open list of the themes."""
        device.tap(text=setting[1], id="android:id/title")
        device.find(id="android:id/text1")
        names = [view["text"] for view in device.views() if view["checked"]]
        device.shell("input keyevent KEYCODE_BACK; sleep 1")
        return names
    first = chosen()
    change(app, {setting[1]: device.box(text=setting[1], id="android:id/title")}, setting, setting[3])
    changed = chosen()
    answer_no()
    after = chosen()
    seen["after a reset"] = place("first")
    try:
        turn(device, 1)
        seen["landscape"] = place("landscape")
    finally:
        turn(device, 0)
    seen["turned back"] = place("back")
    answer_no()
    seen["after the second reset"] = place("second")
    good = seen["opened"]
    fine = (isinstance(good, tuple) and good[2] and isinstance(seen["landscape"], tuple) and seen["landscape"][2]
            and all(value == good for name, value in seen.items() if name != "landscape"))
    return (fine and first == after != changed, f"the list is always at {good}, its first row is under the bar at the top; the theme is {first} again",
            f"{seen}; the theme at first {first}, changed {changed}, after the reset {after}")
