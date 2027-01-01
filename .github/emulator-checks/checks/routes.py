"""The checks of the screen "Маршрутни промени". The notices are the real answer of 29.12.2026 from the fake site: 17 notices with 6 texts."""
import re
import time

from app import SETTINGS, SETTLE, preferences
from closest import turn
from device import Fail, Skip
from fakesite import NO_INTERNET, SITE_ERROR, with_site
from look import SMALL_TABLET, screen_size
from pages import LARGEST

MENU = "Маршрутни промени|Route changes"
MESSAGES = {SITE_ERROR: "не отговаря", NO_INTERNET: "проверете вашата интернет връзка", "no notices": "няма обявени промени"}
TITLES = {"bg": ["Градски транспорт", "Автобус 72, 75, 213"], "en": ["Public transport", "Bus 72, 75, 213"]}
MENU_INFO = "Информация|Information"
CREDIT = {"bg": "Данните са от ЦГМ и Столична община: https://www.sofiatraffic.bg. Маршрутните промени са с лиценз CC BY 4.0",
          "en": "The data is from CGM and Sofia Municipality: https://www.sofiatraffic.bg. The route changes are licensed under CC BY 4.0"}
FIRST_WORDS = {"bg": "Организация на градския транспорт", "en": "Public transport arrangements"}


def message(app, limit=45):
    """Choose the screen from the menu. Return the message after that, or the screen that opened."""
    box = app.menu_box(MENU)
    with app.device.messages() as messages:
        app.device.tap_box(box)
        app.device.wait(lambda: messages() or app.device.screen().startswith("RouteChanges"), limit)
        texts = messages()
    if texts:
        return next((name for name, part in MESSAGES.items() if part in texts[0]), texts[0])
    screen = app.device.screen()
    return screen if screen.startswith("RouteChanges") else f"nothing in {limit} seconds"


def open_list(app, screen="RouteChanges"):
    app.menu(MENU)
    app.device.wait_screen(screen)
    if not app.device.find(id="route_changes_item_title"):
        raise Fail("the list has notices", "no notices on the screen")


def to_the_end(app, swipes=40):
    """Swipe up until nothing moves any more. Return all the texts that were seen on the way."""
    device, seen, last = app.device, set(), None
    size = [int(number) for number in re.findall(r"\d+", device.shell("wm size").splitlines()[-1])]
    for _ in range(swipes):
        views = device.views()
        places = [(view["text"], view["box"]) for view in views if view["text"]]
        seen |= {text.replace("\u00a0", " ") for text, _ in places}
        if places and places == last:
            return seen
        last = places
        frame = device.find(id="android:id/content") or [0, 0, *size]
        x, high, low = (frame[0] + frame[2]) // 2, frame[1] + (frame[3] - frame[1]) // 4, frame[3] - (frame[3] - frame[1]) // 4
        device.shell(f"input swipe {x} {low} {x} {high} 300")
        time.sleep(1)
    raise Fail("the end of the screen", f"it still moves after {swipes} swipes")


def walk(app, language="bg", screen="RouteChanges"):
    """The list and the first notice, both to the end, and back. The source of the data is only in "Информация". Pictures are saved on the way."""
    device = app.device
    name = f"routes-{app.routes_picture}"
    open_list(app, screen)
    device.screenshot(f"{name}-list")
    titles = device.texts("route_changes_item_title")
    listed = to_the_end(app)
    for _ in range(6):  # back to the top, but not further: a swipe down on the first row asks the site again
        if TITLES[language][0] in device.texts("route_changes_item_title", limit=1):
            break
        box = device.find(id="android:id/list") or device.find(id="android:id/content")
        x, high, low = (box[0] + box[2]) // 2, box[1] + (box[3] - box[1]) // 4, box[3] - (box[3] - box[1]) // 4
        device.shell(f"input swipe {x} {high} {x} {low} 200")
    time.sleep(1)
    device.tap(text=TITLES[language][0], id="route_changes_item_title")
    device.wait_screen("RouteChangesNews")
    device.screenshot(f"{name}-notice")
    texts = device.texts("route_changes_news_article_body")
    noticed = to_the_end(app)
    device.screenshot(f"{name}-end")
    device.back(screen)
    device.find(id="route_changes_item_title")  # Android 7 drops the next "back" when the list is named already, but has no focus yet
    device.back("Sofbus24")
    app.menu(MENU_INFO)
    device.find(id="about_information")
    device.screenshot(f"{name}-information")
    told = to_the_end(app)

    def has(texts):
        return any("CC BY 4.0" in text for text in texts)
    show = "first titles {}, the text begins with '{}', the source of the data in the list {}, in the notice {} and in the information {}".format
    expected = show(TITLES[language], FIRST_WORDS[language], False, False, True)
    begins = texts[0][:len(FIRST_WORDS[language])] if texts else None
    actual = show([title for title in TITLES[language] if title in titles], begins, has(listed), has(noticed),
                  any(CREDIT[language] in text for text in told))
    return actual == expected, expected, actual


def prepare(app, picture, **values):
    app.routes_picture = picture
    if values:
        app.write(SETTINGS, preferences("".join(f'<string name="{key}">{value}</string>' for key, value in values.items())))
    app.start()


def plain(app, site):
    prepare(app, "light")
    asked = site.asked("/alerts")
    passed, expected, actual = walk(app)
    show = "{}; questions to the site before the menu {}, after it {}".format
    return passed and (asked, site.asked("/alerts")) == (0, 1), show(expected, 0, 1), show(actual, asked, site.asked("/alerts"))


def icons(app):
    """The brightness (0 to 255) of the brightest and of the darkest point of the icons of the lines on the screen, and of the background."""
    device = app.device
    device.find(id="route_changes_item_title")
    boxes = [view["box"] for view in device.views() if view["id"].endswith("/route_changes_item_image")]
    found = []
    for box in boxes[1:4]:  # the first and the last row can be only partly on the screen
        greens = b"".join(row[1::4] for row in device.pixels(box, 0))
        found.append((max(greens), min(greens), device.brightness(device.find(id="android:id/list"))))
    return found


def english(app, site):
    prepare(app, "english", appLanguage="en")
    return walk(app, "en")


def dark(app, site):
    """The dark theme. Then AMOLED: the icons of the lines are dark pictures, and on black they have to be light."""
    prepare(app, "dark", sofbusTheme="sofbusThemeDark")
    passed, expected, actual = walk(app)
    app.stop()
    prepare(app, "amoled", sofbusTheme="sofbusThemeAmoled")
    open_list(app)
    app.device.screenshot("routes-amoled-list")
    seen = icons(app)
    light = bool(seen) and all(brightest > 200 and background < 10 for brightest, _, background in seen)
    show = "{}; AMOLED, light icons on black {}".format
    return passed and light, show(expected, True), show(actual, light or seen)


def font(app, site):
    with app.device.kept("system font_scale"):
        app.device.shell(f"settings put system font_scale {LARGEST if app.device.api >= 34 else '1.3'}")
        prepare(app, "font")
        return walk(app)


def landscape(app, site):
    """The list is turned while it is open. It keeps its notices and asks the site nothing."""
    prepare(app, "landscape")
    open_list(app)
    before = app.device.texts("route_changes_item_title")[0]
    with app.device.kept("system accelerometer_rotation", "system user_rotation"):
        turn(app.device, 1)
        after = app.device.texts("route_changes_item_title")[0]
        asked = site.asked("/alerts")
        app.device.back("Sofbus24")
        passed, expected, actual = walk(app)
        turn(app.device, 0)
    show = "{}; first notice after the turn {}, questions to the site {}".format
    return passed and (after, asked) == (before, 1), show(expected, before, 1), show(actual, after, asked)


def tablet(app, site):
    """On a tablet the list is a window over the home screen."""
    with screen_size(app, *SMALL_TABLET):
        prepare(app, "tablet")
        return walk(app, screen="RouteChangesDialog")


def errors(app, site):
    """Every bad answer gives a message and no empty screen, and the next good one opens the list."""
    prepare(app, "errors")
    time.sleep(SETTLE)
    expected = {"500": SITE_ERROR, "text": SITE_ERROR, "empty": SITE_ERROR, "cut": SITE_ERROR, "none": "no notices", "hang": SITE_ERROR,
                "good": "RouteChanges"}
    seen = {}
    for mode in expected:
        site.write("mode", mode)
        seen[mode] = message(app)
    return seen == expected, expected, seen


def refresh(app, site):
    """An error during a refresh keeps the notices, and the sign of the refresh stops. Then a good answer without notices empties the list."""
    device = app.device
    prepare(app, "refresh")
    open_list(app)
    count = len(device.texts("route_changes_item_title"))
    seen = []
    for mode in ("500", "none"):
        site.write("mode", mode)
        box = device.box(id="action_route_changes_refresh")
        with device.messages() as messages:
            device.tap_box(box)
            device.wait(messages, 30)
        time.sleep(2)
        seen.append((len(device.texts("route_changes_item_title", limit=1)), len(device.texts("route_changes_list_empty_text", limit=1))))
    device.screenshot("routes-refresh-empty")
    show = "after an error (notices, empty text) {}, after no notices {}".format
    return seen == [(count, 0), (0, 1)], show((count, 0), (0, 1)), show(*seen)


def offline(app, site):
    device = app.device

    def connected():
        return "CONNECTED" in device.shell("dumpsys connectivity | grep 'NetworkAgentInfo{'")
    prepare(app, "offline")
    device.shell("svc wifi disable; svc data disable")
    try:
        if not device.wait(lambda: not connected(), 20):
            raise Skip("a network is still connected")
        seen = message(app)
    finally:
        device.shell("svc wifi enable; svc data enable")
        device.wait(connected, 40)
    return seen == NO_INTERNET, NO_INTERNET, seen


def live(app, options):
    """The real site. It can have no notices, then the message says so."""
    app.fresh(auto_update=False)
    if not app.device.has_network():
        raise Skip("the emulator has no network")
    app.start()
    app.menu(MENU)
    seen = "RouteChanges" if app.device.wait(lambda: app.device.screen() == "RouteChanges", 30) else app.device.screen()
    titles = app.device.texts("route_changes_item_title", limit=10)
    app.device.screenshot("routes-live")
    return seen == "RouteChanges" and bool(titles), "the list opens with notices", f"screen {seen}, notices on it {len(titles)}"


ALL = {"routes-list": with_site(plain, oldest=24), "routes-english": with_site(english, oldest=24), "routes-dark": with_site(dark, oldest=24),
       "routes-font": with_site(font, oldest=24), "routes-landscape": with_site(landscape, oldest=24), "routes-tablet": with_site(tablet, oldest=24),
       "routes-errors": with_site(errors), "routes-refresh": with_site(refresh), "routes-offline": with_site(offline), "routes-live": live}
