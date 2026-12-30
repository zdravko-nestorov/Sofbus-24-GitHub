"""The checks of the three themes: an update from the old version, a way back to it, and the window that Android shows before the app is drawn."""
import os
import re
import subprocess
import tempfile
import time
from pathlib import Path

from app import ICON, PACKAGE, SETTINGS, preferences
from device import SCREEN_FILE, Fail, Skip
from look import nodes

THEMES = {"light": "sofbusThemeLight", "dark": "sofbusThemeDark", "amoled": "sofbusThemeAmoled"}
ROWS = [("1287", "ПЛ. ОРЛОВ МОСТ")]


def choose(app, theme):
    app.stop()
    app.write(SETTINGS, preferences('<boolean name="automaticUpdate" value="false" /><string name="appLanguage">bg</string>'
                                    f'<string name="sofbusTheme">{THEMES[theme]}</string>'))


def look(app):
    """The look of the home screen, the saved theme and the number of favourites. The grey of the theme "dark" is much lighter than black."""
    app.start()
    if not app.device.wait(lambda: app.device.screen() == "Sofbus24", 40):
        raise Fail("the home screen opens", f"the screen is {app.device.screen()}")
    app.device.find(id="sofbus24_pager")
    time.sleep(2)
    pager = app.device.find(id="sofbus24_pager")  # only now: while the screen opens, it can have no size
    light = app.device.brightness(pager)
    return ("light" if light > 220 else "black" if light < 8 else "grey"), app.saved(SETTINGS).get("sofbusTheme"), len(app.favourites())


def update(app, options):
    """An update from the old version keeps the theme and the favourites. AMOLED, then the old version, then the new one again: the old one does
    not know this theme and shows its dark one, and the choice is still there after the next update."""
    if not options.old_apk:
        raise Skip("no --old-apk")
    seen, expected = {}, {}
    for theme, name in (("light", "light"), ("dark", "grey")):
        app.fresh(apk=options.old_apk, auto_update=False)
        app.start()
        app.set_favourites(ROWS)
        choose(app, theme)
        for version, apk in (("old", None), ("new", app.apk)):
            if apk:
                app.stop()
                app.device.install(apk)
            seen[theme, version], expected[theme, version] = look(app), (name, THEMES[theme], 1)
    choose(app, "amoled")
    for version, apk, name in (("new", None, "black"), ("old", options.old_apk, "grey"), ("new again", app.apk, "black")):
        if apk:
            app.stop()
            app.device.install(apk, older=True)
        seen["amoled", version], expected["amoled", version] = look(app), (name, THEMES["amoled"], 1)
    return seen == expected, expected, seen


CIRCLE = {33: 141, 36: 141}  # the white circle behind the icon in this window, in dp. From Android 13 on it is in a picture of the app


def circle(device, rows):
    """The width of the white circle in the middle of the screen, in dp."""
    row = rows[len(rows) // 2]
    white = [x for x in range(0, len(row), 4) if row[x:x + 3] == b"\xff\xff\xff"]
    density = int(re.findall(r"density: (\d+)", device.shell("wm density"))[-1])
    return round(((white[-1] - white[0]) // 4 + 1) * 160 / density) if white else 0


def window(app, options):
    """The window before the first picture of the app. Below Android 12 it has the dark colour of our start picture. From 12 on Android keeps the
    theme of the last start, so with AMOLED it is black from the second start on, and with another theme it is as Android makes it.

    The app stands still as soon as it has a process. The colour is the one of most pixels, so the icon of the app does not count."""
    device, seen, circles = app.device, {}, {}
    app.fresh(auto_update=False)
    before = device.shell("cmd uimode night").split()[-1]
    screen = (0, 0, *map(int, re.findall(r"\d+", device.shell("wm size"))[-2:]))
    device.shell("cmd uimode night no")
    try:
        for theme in ("light", "amoled", "dark"):
            app.start()
            choose(app, theme)
            app.start()  # the start that tells Android the theme
            time.sleep(3)
            for _ in range(8):
                app.stop()
                time.sleep(2)
                device.shell(f"({ICON}) > /dev/null & until pidof {PACKAGE} > /dev/null; do sleep 0.01; done; "
                             f"run-as {PACKAGE} kill -STOP $(pidof {PACKAGE}); sleep 2")
                full = device.pixels(screen, 0)
                rows = [row[len(row) // 40 * 4:-(len(row) // 40 * 4)] for row in full[len(full) // 10:-(len(full) // 10)]][::20]
                pixels = [bytes(row[i:i + 3]).hex() for row in rows for i in range(0, len(row), 80)]
                device.screenshot(f"themes-window-{theme}")
                device.shell(f"run-as {PACKAGE} kill -CONT $(pidof {PACKAGE})")
                if len(set(pixels)) < 200 and "HomeScreenSelect" in device.shell("dumpsys activity activities | grep -i resumed"):
                    seen[theme] = max(set(pixels), key=pixels.count)
                    circles[theme] = circle(device, full)
                    break
            else:
                raise Skip(f"the window was never caught, seen: {seen}")
    finally:
        device.shell(f"cmd uimode night {before}")
    old = device.api < 31
    expected = dict.fromkeys(seen, "2c2d24") if old else {"light": "fafafa", "amoled": "000000", "dark": "fafafa"}
    known = CIRCLE.get(device.api)
    same = not known or all(abs(width - known) <= 2 for width in circles.values())
    return seen == expected and same, f"{expected}, the circle of the icon {known or 'not measured before'} dp", f"{seen}, the circle {circles} dp"


def in_list(app):
    """Open the list of all applications of Android and return the box of our icon there."""
    device, name = app.device, []
    device.shell("input keyevent KEYCODE_HOME; sleep 1; input keyevent KEYCODE_HOME; sleep 1")
    width, height = map(int, re.findall(r"\d+", device.shell("wm size"))[-2:])
    if device.api < 26 and any(node["id"] == "cling_dismiss_longpress_info" for node in nodes(device)):  # the help of the first start
        device.tap(id="cling_dismiss_longpress_info")
        time.sleep(1)
    button = next((node["box"] for node in nodes(device) if node["name"].casefold() in ("apps", "apps list") or node["id"] == "all_apps_handle"), None)
    if button and device.api < 26:
        device.tap_box(button)
    else:
        device.shell(f"input swipe {width // 2} {height * 3 // 4} {width // 2} {height // 5} 250")
    time.sleep(2)

    def is_there():
        name[:] = [node["box"] for node in nodes(device) if re.fullmatch(".* 24", node["text"]) and node["box"][3] < height * (0.9 if device.api < 26 else 0.97)]
        return name
    for _ in range(8):
        if is_there():
            return name[0]
        device.shell(f"input swipe {width // 2} {height * 3 // 4} {width // 2} {height * 2 // 5} 500; sleep 1.5")
    device.screenshot("icon-not-found")
    raise Fail("the icon of the app is in the list of Android", "it is not there")


def gold_places(rows):
    """The places (x, y) of the gold colour in these rows of pixels."""
    return [(x // 4, y) for y, row in enumerate(rows) for x in range(0, len(row), 4) if row[x] > 200 and 140 < row[x + 1] < 215 and row[x + 2] < 80]


def gold(device, box):
    """The size (width, height) of everything gold in this box: the ring around the oval of the known icon. (0, 0) when there is nearly no gold.

    The box is the icon with its name and the space around them, and this space is different on every version. The oval is not.
    """
    places = gold_places(device.pixels(box, 0))
    if len(places) < 50:
        return 0, 0
    across, down = zip(*places)
    return max(across) - min(across) + 1, max(down) - min(down) + 1


def is_known(size):
    """The oval is 1.2 times as wide as it is high, and it is not tiny."""
    return size[1] > 40 and 1.1 < size[0] / size[1] < 1.35


def icon_plain(app, options):
    """Without themed icons the list of Android shows the known icon, with its gold oval. The picture is for a comparison of two versions."""
    app.fresh(auto_update=False)
    box = in_list(app)
    app.device.screenshot("icon-plain")
    size = gold(app.device, box)
    return is_known(size), "the gold oval, 1.1 to 1.35 times as wide as high", f"width and height of the gold {size}, the icon is at {box}"


def words(device):
    """How Android itself calls the switch for themed icons and the button for the widgets, in English and in Bulgarian."""
    tools = sorted(Path(os.environ.get("ANDROID_HOME", "")).glob("build-tools/*/aapt2"))
    for package in re.findall(r"package:(\S*(?:wallpaper|launcher)\S*)", device.shell("pm list packages")) if tools else ():
        for path in re.findall(r"package:(\S+)", device.shell(f"pm path {package}")):
            with tempfile.TemporaryDirectory() as folder:
                device.run("pull", path, f"{folder}/a.apk", timeout=120)
                found = subprocess.run([tools[-1], "dump", "resources", f"{folder}/a.apk"], capture_output=True, timeout=120).stdout.decode("utf-8", "replace")
            for part in re.findall(r"string/(themed_icon_title|widget_button_text|widgets_button_text)\n((?: {6,}.*\n)+)", found):
                print(f"NOTE  {package} {part[0]}:", *re.findall(r"\((?:bg|)\) .*", part[1]), flush=True)


def switch(device, on):
    """Turn the themed icons on or off, in the way of the wallpaper settings of Android. Only root may do this, so without root as a person does."""
    home = device.shell("cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1").split("/")[0]
    uri = f"--uri content://{home}.grid_control/icon_themed"
    device.shell(f"su 0 content update {uri} --bind boolean_value:b:{str(on).lower()}")
    if f"boolean_value={int(on)}" not in device.shell(f"su 0 content query {uri}"):
        by_hand(device, on)
    time.sleep(4)


def by_hand(device, on):
    """Open the wallpaper settings and tap the switch."""
    device.shell("am start -a android.intent.action.SET_WALLPAPER; sleep 5")
    width, height = map(int, re.findall(r"\d+", device.shell("wm size"))[-2:])
    home_tab = next((node["box"] for node in nodes(device) if node["text"] == "Home screen"), None)
    if home_tab:
        device.tap_box(home_tab)
        time.sleep(2)
    for _ in range(6):
        title = next((node["box"] for node in nodes(device) if node["text"] == "Themed icons"), None)
        if title:
            break
        device.shell(f"input swipe {width // 2} {height * 85 // 100} {width // 2} {height * 55 // 100} 500; sleep 2")
    device.screenshot(f"icon-switch-{'on' if on else 'off'}")
    if not title:
        raise Skip("the switch for the themed icons is not in the wallpaper settings")

    def is_on():
        nodes(device)
        found = re.findall(r'<node [^>]*checkable="true"[^>]*>', device.shell(f"cat {SCREEN_FILE}"))
        beside = [node for node in found if abs(sum(map(int, re.findall(r"\d+", node.split('bounds="')[1])[1::2])) - title[1] - title[3]) < 200]
        return 'checked="true"' in beside[0] if beside else None
    before = is_on()
    if before is None:
        raise Skip("the switch for the themed icons can not be read")
    if before != on:
        device.tap_box(title)
        time.sleep(3)
        if is_on() != on:  # only the switch itself takes the tap
            device.shell(f"input tap {width * 87 // 100} {(title[1] + title[3]) // 2}; sleep 3")
        device.screenshot(f"icon-switch-{'on' if on else 'off'}")
        if is_on() != on:
            raise Skip("the switch for the themed icons does not take a tap")
    device.shell("input keyevent KEYCODE_HOME; sleep 2")


def icon_themed(app, options):
    """With themed icons (Android 13) the icon on the home screen has the colours of the phone, so nothing of it is gold."""
    device = app.device
    if device.api < 33:
        raise Skip("Android has themed icons from version 13 on")
    words(device)
    app.fresh(auto_update=False)
    box = in_list(app)
    width, height = map(int, re.findall(r"\d+", device.shell("wm size"))[-2:])
    device.shell(f"input draganddrop {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2} {width // 2} {height * 2 // 5} 1500; sleep 2; input keyevent KEYCODE_HOME; sleep 2")

    def place():
        return next((node["box"] for node in nodes(device) if re.fullmatch(".* 24", node["text"])), None)
    if not place():
        device.screenshot("icon-not-on-home")
        raise Fail("the icon is on the home screen", "it is not there")
    seen = {}
    try:
        for name, on in (("off", False), ("on", True)):
            switch(device, on)
            seen[name] = gold(device, place())
            device.screenshot(f"icon-themed-{name}")
    finally:
        switch(device, False)
    return is_known(seen["off"]) and seen["on"] == (0, 0), "the gold oval with themed icons off, no gold with them on", f"width and height of the gold: off {seen['off']}, on {seen['on']}"


def icon_dock(app, options):
    """The icon that a person puts into the bottom row of the home screen has no ring. Android draws the ring around the apps that it suggests there.

    The pictures show the row before and after, with themed icons on and off. Only on Android 13, because the switch needs root.
    """
    device = app.device
    if device.api != 33:
        raise Skip("only on Android 13")
    app.fresh(auto_update=False)
    box = in_list(app)
    width, height = map(int, re.findall(r"\d+", device.shell("wm size"))[-2:])
    device.shell(f"input draganddrop {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2} {width // 2} {height * 2 // 5} 1500; sleep 2; input keyevent KEYCODE_HOME; sleep 2")

    def ours():
        return sorted((node["box"] for node in nodes(device) if re.fullmatch(".* 24", node["text"] or node["name"])), key=lambda place: place[1])

    def pictures(when):
        for word, on in (("off", False), ("on", True)):
            switch(device, on)
            device.screenshot(f"icon-dock-{when}-{word}")
        model = device.shell("dumpsys activity com.google.android.apps.nexuslauncher --all")
        (device.out / f"icon-dock-{when}.txt").write_text("\n".join(line for line in model.splitlines() if "ofbus" in line))
    try:
        pictures("before")
        before = ours()
        print(f"NOTE  our icon before the drag: {before}", flush=True)
        icon = before[0]
        target = before[-1] if len(before) > 1 else [width // 2 - 80, height * 78 // 100, width // 2 + 80, height * 83 // 100]
        device.shell(f"input draganddrop {(icon[0] + icon[2]) // 2} {icon[1] + (icon[3] - icon[1]) // 3} "
                     f"{(target[0] + target[2]) // 2} {(target[1] + target[3]) // 2} 2000; sleep 3")
        pictures("after")
        after = ours()
    finally:
        switch(device, False)
    return bool(after) and min(place[1] for place in after) > height * 0.7, "our icon is only in the bottom row", f"it is at {after}"


ALL = {"themes-update": update, "themes-window": window, "icon-plain": icon_plain, "icon-themed": icon_themed, "icon-dock": icon_dock}
