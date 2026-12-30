"""A walk through every screen that a user can open. It fails when a screen does not open or the app crashes.

The walk has four ways, and each way runs in both languages and all three themes. Every part can run alone, on its own emulator.
Not a part of the walk: the screens that cannot be opened today. The app has no button for the route changes, and the old site
with the hours of the lines does not answer. For the same reason the app has no saved timetables, so it does not ask about them.
"""
from app import (MAP_VIEW, HOME, HOME_SCREENS, HOME_VEHICLES, PACKAGE, SETTINGS, TAB_FAVOURITES, TAB_SCHEDULE, TAB_SEARCH, preferences)
from device import Fail

STOP = "1287"
LANGUAGES = {"bg": 0, "en": 1}
THEMES = {"light": "sofbusThemeLight", "dark": "sofbusThemeDark", "amoled": "sofbusThemeAmoled"}
SUBTITLES = {TAB_FAVOURITES: ("Любими", "Favourites"), TAB_SEARCH: ("Търсене", "Search"), TAB_SCHEDULE: ("Разписание", "Schedule")}


def visit(app, screen, content, back_to, **view):
    """Tap a view, wait for the screen and for something on it, and go back."""
    app.device.tap(**view)
    see(app, screen, content)
    app.device.back(back_to)


def see(app, screen, content):
    """The screen is open and it is not empty: the content is a view of this screen. After a crash another screen is open."""
    app.device.wait_screen(screen)
    if not app.device.find(**content, limit=30):
        raise Fail(f"{', '.join(content.values())} is on the screen {screen}", f"it is not there, the screen is {app.device.screen()}")


def walk_home(app, language):
    """The question about the home screen, the three tabs, the tab editor, the favourites that open from the vehicles, and Exit."""
    device = app.device
    device.shell(f"run-as {PACKAGE} rm {HOME}")
    app.launch()
    see(app, "HomeScreenSelect", {"id": "sofbus24_home_screen_standard"})
    device.tap(id="sofbus24_home_screen_standard")
    device.tap(id="sofbus24_home_screen_select_btn")
    device.wait_screen("Sofbus24")
    for tab, subtitle in SUBTITLES.items():
        app.open_tab(tab)
        see(app, "Sofbus24", {"text": subtitle[language], "id": "action_bar_subtitle"})
    device.tap(id="action_more")
    visit(app, "EditTabs", {"id": "edit_tabs_name"}, "Sofbus24", text=("Начален екран", "Home Screen")[language], id="android:id/title")
    app.menu(("Линии на ЦГМ", "CGM lines")[language])
    see(app, HOME_SCREENS[HOME_VEHICLES], {"id": "action_favourites"})
    visit(app, "Favourites", {"id": "favourites_item_bar"}, "DroidTrans", id="action_favourites")
    app.menu(("Изход", "Exit")[language])
    if not device.wait(lambda: PACKAGE not in device.focus(), 20):
        raise Fail("Exit closes the app", f"the screen is {device.screen()}")


def walk_menu(app, language):
    """The lines of the side menu that open something: history, settings, information, update and backup."""
    for lines, screen, content in (
            (("История", "History"), "History", "action_bar_title"),
            (("Настройки", "Settings"), "Preferences", "action_pref_reset"),
            (("Информация", "Information"), "About", "about_information"),
            (("Обновяване", "Updates"), "Sofbus24", "android:id/text1"),
            (("Резервно копие", "Backup"), "Sofbus24", "android:id/text1")):
        app.menu(lines[language])
        see(app, screen, {"id": content})
        app.device.back("Sofbus24")


def walk_lines(app, language):
    """A line with its stops, the map of its route and its page on the site."""
    device = app.device
    app.open_tab(TAB_SCHEDULE)
    see(app, "Sofbus24", {"text": SUBTITLES[TAB_SCHEDULE][language], "id": "action_bar_subtitle"})
    device.tap(id="schedule_metro_tab")
    device.tap(id="schedule_item_vehicle_caption")
    device.tap(id="android:id/text1")
    see(app, "PublicTransport", {"id": "pt_item_station_name"})
    visit(app, "StationRouteMap", {"description": MAP_VIEW}, "PublicTransport", id="action_pt_route_map")
    visit(app, "WebPage", {"id": "action_web_page_refresh"}, "PublicTransport", id="action_pt_site")


def walk_stops(app, language):
    """The closest stops, the vehicles, the big map, and the arrivals of a stop with the map of the stop."""
    app.menu(("Най-близки спирки", "Nearest stops")[language])
    see(app, "ClosestStationsList", {"id": "cs_list_item_station_caption"})
    app.device.back("Sofbus24")
    visit(app, "DroidTrans", {"id": "droidtrans_stations"}, "Sofbus24", id="action_droidtrans")
    visit(app, "ClosestStationsMap", {"description": MAP_VIEW}, "Sofbus24", id="action_closest_stations_map")
    # The last one, because it is a SKIP when the site with the arrivals does not answer
    app.open_tab(TAB_FAVOURITES)
    see(app, "Sofbus24", {"text": SUBTITLES[TAB_FAVOURITES][language], "id": "action_bar_subtitle"})
    app.open_stop(STOP, id="favourites_item_bar")
    see(app, "VirtualBoardsTime", {"id": "vb_time_station_caption"})
    visit(app, "StationMap", {"description": MAP_VIEW}, "VirtualBoardsTime", id="action_vb_time_map")


def part(way, language, theme):
    """Make a check for one way through the app, in one language and with one theme."""
    def check(app, options):
        app.fresh(auto_update=False)
        app.start()
        app.set_favourites([(STOP, "TEST")])
        app.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="false" /><string name="appLanguage">{language}</string>'
                                        f'<string name="sofbusTheme">{THEMES[theme]}</string>'))
        app.start()
        way(app, LANGUAGES[language])
        saved = app.saved(SETTINGS)
        done = saved.get("appLanguage"), saved.get("sofbusTheme")
        show = "every screen of the walk opens, and the settings are still {} and {}".format
        return done == (language, THEMES[theme]), show(language, THEMES[theme]), show(*done)
    return check


ALL = {f"walk-{name}-{language}-{theme}": part(way, language, theme)
       for name, way in (("home", walk_home), ("menu", walk_menu), ("lines", walk_lines), ("stops", walk_stops))
       for language in LANGUAGES for theme in THEMES}
