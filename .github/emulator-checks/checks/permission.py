"""The checks of the question for the location: it comes on the first screen that needs the location, and not at the start."""
import re
import time

from app import MAP_VIEW, HOME, HOME_MAP, HOME_SCREENS, HOME_VEHICLES, PACKAGE, TAB_SCHEDULE
from closest import switch_location, turn
from daily import MAP, STOP, go_to_sofia
from device import Fail, Skip
from walk import see

QUESTION = "GrantPermissionsActivity"
PRECISE, APPROXIMATE, NO = "precise", "approximate", "no"
ALLOWED = {PRECISE: (True, True), APPROXIMATE: (False, True), NO: (False, False)}  # the precise and the approximate location
GOOGLE_MAP, WHEEL = {"description": MAP_VIEW}, {"id": "droidtrans_stations"}
CONTENT = {"ClosestStationsMap": GOOGLE_MAP, "StationMap": GOOGLE_MAP, "StationRouteMap": GOOGLE_MAP, "DroidTrans": WHEEL}
CHOICES = {HOME_MAP: "sofbus24_home_screen_map", HOME_VEHICLES: "sofbus24_home_screen_droidtrans"}


def fresh(app):
    """A new installation that has no answer about the location."""
    if app.device.api < 31:
        raise Skip(f"API {app.device.api} has no approximate location, it is new in API 31")
    app.fresh(auto_update=False, location=False)


def start(app):
    app.stop()
    app.device.shell("logcat -b events -c")
    app.launch()


def opened(app):
    """The names of the screens that were made since start(), the oldest first. The question of Android is one of them."""
    log = app.device.shell("logcat -d -b events -v brief -s wm_create_activity")
    return re.findall(r"wm_create_activity\s*\(\s*\d+\): \[[^\]]*?/[\w.]*?(\w+),", log)


def expect_question(app, screen):
    """There is one question, and it is on top of the screen that needs the location."""
    app.device.wait(lambda: app.device.screen() == QUESTION, 20)
    screens = opened(app)
    if app.device.screen() != QUESTION or screens.count(QUESTION) != 1 or screens[-2:] != [screen, QUESTION]:
        raise Fail(f"one question, on top of {screen}", f"the screen is {app.device.screen()}, opened: {', '.join(screens)}")


def answer(app, choice):
    if choice == NO:
        app.device.tap(id="permission_deny_(and_dont_ask_again_)?button")
        return
    app.device.tap(id=f"permission_location_accuracy_radio_{'fine' if choice == PRECISE else 'coarse'}")
    app.device.tap(id="permission_allow_foreground_only_button")


def expect_allowed(app, choice):
    found = app.granted("FINE"), app.granted("COARSE")
    if found != ALLOWED[choice]:
        raise Fail(f"after the answer '{choice}': precise {ALLOWED[choice][0]}, approximate {ALLOWED[choice][1]}",
                   f"precise {found[0]}, approximate {found[1]}")


# The ways from the standard home screen to the other screens that need the location

def to_map(app):
    app.device.tap(id="action_closest_stations_map")


def to_vehicles(app):
    app.device.tap(id="action_droidtrans")


def to_stop_map(app):
    app.device.tap(id="favourites_item_settings")
    app.device.tap(text=MAP)


def to_route_map(app):
    app.open_tab(TAB_SCHEDULE)
    app.device.tap(id="schedule_metro_tab")
    app.device.tap(id="schedule_item_vehicle_caption")
    app.device.tap(id="android:id/text1")
    app.device.tap(id="action_pt_route_map")


def over_screen(screen, way, choice):
    """Make a check for one screen that the user opens from the standard home screen. The screen must work after every answer."""
    def check(app, options):
        fresh(app)
        app.start()
        if app.device.screen() != QUESTION:  # else the files are not there yet
            app.set_favourites([(STOP, "TEST")])
        start(app)
        app.device.wait(lambda: app.device.screen() in ("Sofbus24", QUESTION), 40)
        if app.device.screen() != "Sofbus24":
            raise Fail("the start asks nothing", f"the screen is {app.device.screen()}")
        way(app)
        expect_question(app, screen)
        answer(app, choice)
        see(app, screen, CONTENT[screen])
        expect_allowed(app, choice)
        questions = opened(app).count(QUESTION)
        show = f"the start asks nothing, {screen} asks {{}} time, and it works after the answer '{choice}'".format
        return questions == 1, show(1), show(questions)
    return check


def refuse_again(app, screen):
    """Say 'no' to every question at this start. Return their number.

    Android opens and closes the question at once when the app has no right to ask, so only a question with buttons counts.
    """
    for asked in range(3):
        app.device.wait(lambda: app.device.screen() == screen, 4)
        time.sleep(1)
        if app.device.screen() != QUESTION:
            break
        answer(app, NO)
    return asked


def over_home_screen(home):
    """Make a check for a home screen that needs the location. It opens first, and the question is on top of it."""
    screen = HOME_SCREENS[home]

    def check(app, options):
        fresh(app)
        app.device.shell(f"run-as {PACKAGE} rm {HOME}")
        start(app)
        app.device.tap(id=CHOICES[home], limit=40)
        app.device.tap(id="sofbus24_home_screen_select_btn")
        expect_question(app, screen)
        answer(app, NO)
        see(app, screen, CONTENT[screen])
        asked = []
        for _ in range(2):
            start(app)
            app.device.wait(lambda: app.device.screen() in (screen, QUESTION), 40)
            asked.append(refuse_again(app, screen))
            see(app, screen, CONTENT[screen])
        expect_allowed(app, NO)
        time.sleep(1)
        homes = opened(app).count(screen)
        # Android allows one more question after the first 'no', and no question after the second one
        return (asked[0] <= 1 and asked[1] == 0 and homes == 1,
                "the user says 'no': at most 1 question on the second start, 0 on the third, home screens opened 1",
                f"{asked[0]} on the second start, {asked[1]} on the third, home screens opened {homes}")
    return check


def rotate(home):
    """Make a check that turns the phone while the question is open. The answer must still reach the home screen."""
    screen = HOME_SCREENS[home]

    def check(app, options):
        device = app.device
        fresh(app)
        app.write(HOME, f'<map><int name="user_choice" value="{home}" /></map>'.encode())
        # Off and on: Android forgets the last known place. A new emulator is in California, and after a check that opened the map there
        # Android 12 gives that old place again, where no stop is near
        switch_location(device, False)
        switch_location(device, True)
        go_to_sofia(app)
        with device.kept("system accelerometer_rotation", "system user_rotation"):
            start(app)
            expect_question(app, screen)
            turn(device, 1)
            answer(app, PRECISE)
            see(app, screen, CONTENT[screen])
            expect_allowed(app, PRECISE)
            # The title of the map has the number of the stops around, so it found the location
            works = home != HOME_MAP or device.wait(lambda: re.search(r": [1-9]\d*$", "".join(device.texts("action_bar_subtitle"))), 30)
            if not works:
                places = re.findall(r"last location=Location\[(\w+ \S+)", device.shell("dumpsys location"))
                print(f"NOTE  the title is {''.join(device.texts('action_bar_subtitle'))!r}, Android has the places {sorted(set(places))}", flush=True)
            questions = opened(app).count(QUESTION)
        # The question is made again for landscape, so it can be there two times
        show = f"{screen} works after the answer {{}}, not more than one question {{}}".format
        return bool(works) and questions <= 2, show(True, True), show(bool(works), questions <= 2)
    return check


ALL = {"permission-map": over_screen("ClosestStationsMap", to_map, NO),
       "permission-vehicles": over_screen("DroidTrans", to_vehicles, APPROXIMATE),
       "permission-stop-map": over_screen("StationMap", to_stop_map, PRECISE),
       "permission-route-map": over_screen("StationRouteMap", to_route_map, NO),
       "permission-home-map": over_home_screen(HOME_MAP), "permission-home-vehicles": over_home_screen(HOME_VEHICLES),
       "permission-rotate-map": rotate(HOME_MAP), "permission-rotate-vehicles": rotate(HOME_VEHICLES)}
