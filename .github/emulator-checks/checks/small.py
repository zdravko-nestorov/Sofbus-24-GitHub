"""The checks of the small screens: settings, tab editor, history and search, on a phone and on a small tablet."""
import contextlib
import re
import time

import daily
import settings
from app import CONFIGURATION, PACKAGE, SETTINGS, TAB_SCHEDULE, TAB_SEARCH, preferences
from closest import turn
from device import Fail, Skip

MENU_HISTORY = "История|History"
HISTORY = "shared_prefs/search_history.xml"
POPUP_SETTINGS, POPUP_TABS = "PreferencesDialog", "EditTabsDialog"
BLIND, TABS_TYPE, LANGUAGE = (next(setting for setting in settings.VIEW + settings.COMMON if setting[0] == key)
                              for key in ("blindView", "tabsType", "appLanguage"))
TAB_NAMES = {"bg": ["Любими", "Търсене", "Разписание"], "en": ["Favourites", "Search", "Schedule"]}


@contextlib.contextmanager
def screen_size(app, size, density):
    """Another size of the screen. Android draws everything again after it, and a tap at this moment is lost.

    Android remembers a rotation for every size and writes it in user_rotation some time after a change of the size.
    So the old value is written at the end until it stays. Without this the next start turns the screen, and a tap is lost.
    """
    device = app.device
    app.stop()
    rotation = device.shell("settings get system user_rotation")

    def rotation_stays():
        device.shell(f"settings put system user_rotation {rotation}")
        time.sleep(3)
        return device.shell("settings get system user_rotation") == rotation

    device.shell(f"wm size {size}; wm density {density}")
    time.sleep(3)
    try:
        yield
    finally:
        app.stop()
        device.shell("wm size reset; wm density reset")
        time.sleep(2)
        if not device.wait(rotation_stays, 20):
            raise Fail(f"user_rotation is {rotation} again", device.shell("settings get system user_rotation"))


@contextlib.contextmanager
def tablet(app):
    """A new installation on the screen of a 7 inch tablet, where the settings and the tab editor are popups."""
    app.fresh(auto_update=False)
    with screen_size(app, "1200x1920", 320):
        app.start()
        yield


def open_popup_settings(app, setting):
    """Open the settings of a tablet and scroll to one setting. Return its box by title, as settings.open_settings does."""
    device = app.device
    app.menu(settings.MENU_SETTINGS)
    device.wait_screen(POPUP_SETTINGS)
    for _ in range(8):
        views = device.views()  # adb waits until the list does not move
        for view in views:
            if view["id"] == "android:id/title" and view["text"] in setting[1].split("|"):
                return {setting[1]: view["box"]}
        device.swipe_up(next((view["box"] for view in views if view["id"] == "android:id/list"), [300, 400, 900, 1500]))
    raise Fail(f"the setting {setting[1]} is on the screen", "it is not in the list")


def tablet_tabs(app):
    """The names of the tabs on a tablet. There they are a part of the action bar and they are written with big letters."""
    return [view["text"].capitalize() for view in app.device.views() if not view["id"] and view["text"].capitalize() in TAB_NAMES["bg"]]


def open_editor(app, screen):
    device = app.device
    device.tap(id="action_more")
    device.tap(text=settings.EDIT_TABS, id="android:id/title")
    device.wait_screen(screen)


def save_editor(app):
    app.device.tap(id="sofbus_24_edit_tabs_save")
    app.device.wait_screen("Sofbus24")


def schedule_checkbox(app):
    """The tab Schedule is the only one that can be hidden, so its checkbox is the only one that is not locked."""
    return next((view["box"] for view in app.device.views() if view["id"].endswith("/edit_tabs_visible") and view["enabled"]), None)


def blind_tablet(app, options):
    """Switch the blind view on and off in the settings of a small tablet."""
    seen = []
    with tablet(app):
        rows = open_popup_settings(app, BLIND)
        for value in (True, False):
            settings.change(app, rows, BLIND, value)
            seen.append(app.device.screen())
    return seen == [POPUP_SETTINGS] * 2, "the blind view goes on and off, and the settings stay open", f"the screens are {seen}"


def tap_outside(app, popup, moment):
    """The popup is in the middle of the screen, so the left edge is outside."""
    app.device.tap_box([40, 960, 40, 960])
    if app.device.screen() != popup:
        raise Fail(f"a tap outside does not close {popup} {moment}", f"the screen is {app.device.screen()}")


def popups(app, options):
    """Tap outside the settings and outside the tab editor, before and after a change. The change is not lost."""
    with tablet(app):
        rows = open_popup_settings(app, TABS_TYPE)
        tap_outside(app, POPUP_SETTINGS, "before a change")
        settings.change(app, rows, TABS_TYPE, TABS_TYPE[3])
        tap_outside(app, POPUP_SETTINGS, "after a change")
        settings.leave_settings(app)
        before = tablet_tabs(app)

        open_editor(app, POPUP_TABS)
        tap_outside(app, POPUP_TABS, "before a change")
        app.device.tap_box(schedule_checkbox(app))
        tap_outside(app, POPUP_TABS, "after a change")
        save_editor(app)
        actual = f"the tabs are {before}, then {tablet_tabs(app)}"
    expected = f"the tabs are {TAB_NAMES['bg']}, then {TAB_NAMES['bg'][:2]}"
    return actual == expected, f"both popups stay open after a tap outside, {expected}", actual


def history(app, options):
    """Every line in the history opens the question for the direction."""
    device = app.device
    app.fresh(auto_update=False)
    # The lines with letters change with the stations, so they come from the APK. The history saves the M of the metro in Cyrillic
    buses = app.query(app.bundled, "select VEHI_NUMBER from SOF_VEHI where VEHI_TYPE = 'BUS' and VEHI_NUMBER glob '*[^0-9]*'")
    step = max(1, len(buses) // 4)
    lines = [(line, "BUS", "Автобус") for line, in buses[::step][:5]] + [("\u041c4", "METRO4", "Метро")]
    values = f'<int name="next_search_number" value="{len(lines) + 1}" />'
    for number, (saved, kind, name) in enumerate(lines, 1):
        values += (f'<string name="value_{number}">{name} ({saved})</string><string name="type_{number}">{kind}</string>'
                   f'<string name="date_{number}">01.12.2026, 10:0{number}:00</string>')
    app.write(HISTORY, preferences(values))
    app.start()
    app.menu(MENU_HISTORY)
    device.wait_screen("History")
    opened = {}
    for line, *_ in lines:
        windows = device.windows(PACKAGE)
        shown = line.replace("\u0425", "X")  # the Bulgarian history keeps the letters of a line, only the Cyrillic Х is a Latin X there
        device.tap(text=rf"\D+ {shown}", id="history_item_search_text")
        opened[line] = bool(device.texts("text1", limit=5))
        if device.windows(PACKAGE) > windows:
            device.back("History")
            device.wait(lambda: device.windows(PACKAGE) <= windows, 10)
    expected = {line: True for line, *_ in lines}
    return opened == expected, f"the directions open for {expected}", f"{opened}"


def editor(app, options):
    """Scroll the tab editor on a low screen with the largest font, and save. The hidden tab stays hidden, and the buttons cover no tab."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()  # the first start writes the file with the tabs
    app.tabs()
    app.stop()
    app.write(CONFIGURATION, app.read(CONFIGURATION).replace(b'"ScheduleTabVisibility" value="true"', b'"ScheduleTabVisibility" value="false"'))
    with device.kept("system font_scale"), screen_size(app, "1080x1000", 600):
        device.shell("settings put system font_scale 2.0")
        app.start()
        open_editor(app, "EditTabs")
        left, top, right, bottom = device.find(id="android:id/list")
        x, high, low = (left + right) // 2, top + (bottom - top) // 6, bottom - (bottom - top) // 6

        def scroll(start, end):
            for _ in range(3):
                device.shell(f"input swipe {x} {start} {x} {end} 300")

        names = device.texts("edit_tabs_name")
        scroll(low, high)
        moved = device.texts("edit_tabs_name") != names
        last = device.find(text=settings.TABS["ScheduleTabVisibility"], id="edit_tabs_name", limit=0)
        buttons = device.find(id="sofbus_24_edit_tabs_save")
        covered = not last or last[3] > buttons[1]
        for _ in range(2):
            scroll(high, low)
            scroll(low, high)
        save_editor(app)
    saved = {key: app.saved(CONFIGURATION).get(key) for key in settings.TABS}
    show = "the list moves {}, the last tab is covered {}, saved {}".format
    expected = show(True, False, {key: key != "ScheduleTabVisibility" for key in settings.TABS})
    actual = show(moved, covered, saved)
    return actual == expected, expected, actual


def order(app, options):
    """Move the first tab to the end. The title is the name of the tab that is shown now."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    first = device.texts("action_bar_subtitle")
    open_editor(app, "EditTabs")
    handles = [view["box"] for view in device.views() if view["id"].endswith("/edit_tabs_position")]
    x, start, end = (handles[0][0] + handles[0][2]) // 2, (handles[0][1] + handles[0][3]) // 2, handles[-1][3]
    device.shell(f"input swipe {x} {start} {x} {end} 2500")
    names = device.texts("edit_tabs_name")
    save_editor(app)
    title = device.texts("action_bar_subtitle")
    if names[0] in first:
        raise Fail("the first tab moves in the tab editor", f"the order is still {names}")
    return title == names[:1], f"the title changes from {first} to {names[:1]}", f"it is {title}"


def blind_choices(app, options):
    """The blind view shows the names of the tabs. Without it the tabs and the extras are as before."""
    app.fresh(auto_update=False)
    app.start()
    seen = [settings.tab_names(app)[0]]
    for value in (True, False):
        rows = settings.open_settings(app, [BLIND])
        settings.change(app, rows, BLIND, value)
        settings.leave_settings(app)
        seen.append(settings.tab_names(app)[0])
    values = app.saved(SETTINGS)
    saved = {"tabsType": values.get("tabsType", "tabsTypeIcon"), "vehicleExtras": values.get("vehicleExtras", True)}
    show = "tabs with text before, in and after the blind view {}, then the settings are {}".format
    expected = show([False, True, False], {"tabsType": "tabsTypeIcon", "vehicleExtras": True})
    actual = show(seen, saved)
    return actual == expected, expected, actual


def language_no(app, options):
    """Choose English and answer No to the restart. The app stays in Bulgarian, also after a new start."""
    device = app.device
    app.fresh(auto_update=False)
    app.start()
    rows = settings.open_settings(app, [LANGUAGE])
    settings.change(app, rows, LANGUAGE, LANGUAGE[3])
    device.shell("input keyevent KEYCODE_BACK")
    device.tap(id="android:id/button2")
    device.wait_screen("Sofbus24")
    language = app.saved(SETTINGS).get("appLanguage")
    app.start()
    actual = f"saved {language}, title {device.texts('action_bar_subtitle')}"
    expected = f"saved bg, title {TAB_NAMES['bg'][:1]}"
    return actual == expected, expected, actual


def web_page(app, options):
    """Turn the phone on the web page of a line and go back. The system is in English, and the screens under the page stay in Bulgarian."""
    device = app.device
    if "-bg" in device.shell("am get-config | head -1"):
        raise Skip("the emulator is in Bulgarian, so the language of the system looks the same")
    if not device.has_network():
        raise Skip("the emulator has no network, and then the app does not open the web page")
    app.fresh(auto_update=False)

    def english():
        texts = [text for view in device.views() for text in (view["text"], view["description"])]
        return sorted({text for text in texts if re.search("[A-Za-z]{4,}", text) and not re.search("[А-Яа-я]", text)})[:3]

    with device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 0)
        app.start()
        app.open_tab(TAB_SCHEDULE)
        daily.open_line(app, "schedule_bus_tab", "11")
        device.tap(id="action_pt_site")
        device.wait_screen("WebPage")
        time.sleep(5)  # the page is open
        turn(device, 1)
        turn(device, 0)
        device.back("PublicTransport")
        seen = {"line": english()}
        device.back("Sofbus24")
        seen["home screen"] = english()
        device.tap(id="action_more")
        seen["menu"] = english()
        app.stop()
    expected = {"line": [], "home screen": [], "menu": []}
    return seen == expected, f"English texts after the web page: {expected}", f"{seen}"


def search_message(app, options):
    """A search with no results, then a text that is too short. The message for the old text goes away and does not come back."""
    device = app.device
    app.fresh(auto_update=False)

    def message():
        return " ".join(device.texts("vb_list_empty_text"))

    with device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(device, 0)
        app.start()
        app.open_tab(TAB_SEARCH)
        first = message()
        app.search("ccc")
        if not device.wait(lambda: message().startswith("Няма намерени спирки за това търсене"), 15):
            raise Fail("the message that there are no such stops", message())
        app.search("c")
        device.wait(lambda: message() == first, 5)
        seen = {"short text": message()}
        turn(device, 1)
        seen["turned"] = message()
        app.stop()
    wrong = {moment: text[:80] for moment, text in seen.items() if text != first or not text}
    return not wrong, "the first message is back for a short text, also after a rotation", f"wrong: {wrong or 'nothing'}"


def talkback(app, options):
    """The tabs are only icons, so TalkBack needs their names. In portrait and in landscape, in both languages."""
    device = app.device
    app.fresh(auto_update=False)
    expected, actual = {}, {}
    with device.kept("system accelerometer_rotation", "system user_rotation"):
        for language, names in TAB_NAMES.items():
            app.stop()
            app.write(SETTINGS, preferences(f'<string name="appLanguage">{language}</string><boolean name="automaticUpdate" value="false" />'))
            for rotation, side in ((0, "portrait"), (1, "landscape")):
                turn(device, rotation)
                app.start()
                device.find(id="sofbus24_pager")
                expected[f"{language} {side}"] = names
                actual[f"{language} {side}"] = [view["description"] for view in device.views() if view["description"] in names]
        app.stop()
    return actual == expected, f"{expected}", f"{actual}"


def line_x(app, options):
    """A line with X, for example X9: the stations have it with a Cyrillic letter. A Latin X finds it, and an old line in the history opens."""
    device = app.device
    app.fresh(auto_update=False)
    found = app.query(app.bundled, "select VEHI_NUMBER from SOF_VEHI where VEHI_TYPE = 'BUS' and VEHI_NUMBER like '\u0425%'")
    if not found:
        raise Skip("the stations have no line with a Cyrillic X")
    line = found[0][0].replace("\u0425", "X")
    app.write(HISTORY, preferences(f'<int name="next_search_number" value="2" /><string name="value_1">Автобус ({line})</string>'
                                   '<string name="type_1">BUS</string><string name="date_1">01.12.2026, 10:00:00</string>'))
    app.start()
    app.open_tab(TAB_SCHEDULE)
    device.tap(id="schedule_vehicle_search")
    device.type(line)
    in_list = bool(device.find(text=rf"\D+ [X\u0425]{line[1:]}", id="schedule_item_vehicle_caption", limit=5))
    app.start()
    app.menu(MENU_HISTORY)
    device.wait_screen("History")
    device.tap(text=rf"\D+ {line}", id="history_item_search_text")
    opens = bool(device.texts("text1", limit=5))
    show = f"{line} with a Latin letter: found in the list {{}}, opens from the history {{}}".format
    return in_list and opens, show(True, True), show(in_list, opens)


ALL = {"small-line-x": line_x, "small-blind": blind_tablet, "small-popups": popups, "small-history": history, "small-editor": editor, "small-order": order,
       "small-choices": blind_choices, "small-language": language_no, "small-webpage": web_page, "small-search": search_message, "small-talkback": talkback}
