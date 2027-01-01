"""Long names and long texts on all screens. With the normal font a name of a stop is on one line and all rows of a list have the same height.

The ending "- ПО ЖЕЛАНИЕ" is not in the name but in the small line under it. With the largest font a name takes as many lines as it needs. Every check
opens the screens with the longest names, saves a picture of each one, and looks for texts that cover each other and for rows of different heights.
The unit tests of the app measure the texts of all stops and lines, this is the real screen.
"""
import json
import re
import time

from app import TAB_FAVOURITES, TAB_SCHEDULE, TAB_SEARCH, preferences
from daily import MENU_CLOSEST, STOP
from device import Fail, Skip
from fakesite import with_site
from look import LONGEST_STOP, SMALL_PHONE, SMALL_TABLET, covers, nodes, screen_size, show_lines
from pages import HISTORY, LARGEST, MENU_HISTORY, MENU_INFORMATION

NUMBER, NAME = LONGEST_STOP
ENDING = " - ПО ЖЕЛАНИЕ"
SHOWN, SMALL = NAME.removesuffix(ENDING), "· по желание"
FIELDS = {"favourites": (TAB_FAVOURITES, "favourites_search"), "search": (TAB_SEARCH, "vb_search"), "schedule": (TAB_SCHEDULE, "schedule_vehicle_search")}
ROOM = 373  # px above the keyboard with its message, on SMALL_PHONE with the largest font
MUCH = 0.6  # a keyboard that takes more of the screen shows a message too. Normal is 0.46 to 0.51
LISTS = {"favourites": ("favourites_item_station_name", "favourites_item_station_number"), "search": ("vb_item_station_name", "vb_item_station_number"),
         "stops": ("pt_item_station_name", "pt_item_station_number"), "closest": ("cs_list_item_station_caption", "cs_list_item_station_distance"),
         "history": ("history_item_search_text", "history_item_search_type")}
# The picture of a favourite is under its texts. The boxes of the others share a border, the letters do not touch. The menu lies over the screen on purpose
TOUCHING = {("favourites_item_bg_image", "favourites_item_expand"), ("favourites_item_bg_image", "favourites_item_reorder"),
            ("favourites_item_bg_image", "favourites_item_settings"), ("favourites_item_bg_image", "favourites_item_station_name"),
            ("favourites_item_bg_image", "favourites_item_station_number"), ("action_bar_subtitle", "action_bar_title"), ("schedule_bus_tab", "schedule_trolley_tab"), ("schedule_metro_tab", "schedule_tram_tab"),
            ("schedule_tram_tab", "schedule_trolley_tab")}
ALL_EXTRAS = {"ac": True, "wheelchairs": True, "bikes": True, "wifi": True}


def site_answer():
    """One line to the stop with the longest name, with many times and all signs, and one with the usual times."""
    def row(id, name, to, times, extras):
        return {"id": id, "name": name, "ext_id": f"A{name}", "type": 1, "route_name": to, "last_stop": f"TB{NUMBER}",
                "details": [{"t": time, **extras} for time in times]}
    return json.dumps({"1": row(1, "94", NAME, (5, 17, 36, 56, 75, 95), ALL_EXTRAS),
                       "2": row(2, "204", "УЛ. ГЕН. ГУРКО - Ж.К. ЛЮЛИН-3 - УХО", (1, 12, 27, 48, 66), {"ac": True, "wheelchairs": True, "bikes": False})})


def rows(found, name_id, small_id):
    """What is wrong in a list of stops: the ending in a name, no small line for it, or rows of different heights."""
    names = [node for node in found if node["id"] == name_id]
    small = {node["text"] for node in found if node["id"] == small_id}
    wrong = [node["text"] for node in names if node["text"].upper().endswith(ENDING.strip())]
    if not any(text.endswith(SMALL) for text in small):
        wrong.append(f"no '{SMALL}' in {sorted(small)}")
    tops = [node["box"][1] for node in names]
    heights = {after - before for before, after in zip(tops, tops[1:])} - {0}  # a tablet has two or three stops on a row
    return wrong, heights


def walk(app, site, picture, is_large):
    """Open the screens. Return what is wrong on each of them."""
    device = app.device
    wrong = {}
    line, tab = app.query(app.bundled, f"""select h.VEHI_NUMBER, h.VEHI_TYPE from SOF_VEST v join SOF_VEHI h on h.PK_VEHI_ID = v.FK_VEST_VEHI_ID
        join SOF_STAT s on s.PK_STAT_ID = v.FK_VEST_STAT_ID where s.STAT_NUMBER = '{NUMBER}'""")[0]
    kind, longest = app.query(app.bundled, "select VEHI_NUMBER, VEHI_DIRECTION from SOF_VEHI where VEHI_TYPE = 'BUS' order by length(VEHI_DIRECTION) desc")[0]
    place = app.query(app.bundled, f"select STAT_LATITUDE, STAT_LONGITUDE from SOF_STAT where STAT_NUMBER = '{NUMBER}'")[0]

    def see(screen, id, text=None, back=None):
        view = device.find(id=id, text=f"(?i).*{re.escape(text)}.*" if text else None, limit=30)
        time.sleep(1.5)
        device.screenshot(f"names-{picture}-{screen}")
        found = nodes(device)
        if not view:
            wrong[screen] = f"no {id}"
        elif screen != "menu" and set(covers(found)) - TOUCHING:
            wrong[screen] = sorted(set(covers(found)) - TOUCHING)
        elif screen in LISTS:
            bad, heights = rows(found, *LISTS[screen])
            if not is_large and heights and max(heights) - min(heights) > 1:  # one pixel of rounding
                bad.append(f"rows of different heights: {sorted(heights)}")
            if bad:
                wrong[screen] = bad
        if back:
            device.back(back)

    app.start()
    app.set_favourites([(NUMBER, NAME), ("1287", "ПЛ. ОРЛОВ МОСТ")])
    app.write(HISTORY, preferences('<int name="next_search_number" value="4" />' + "".join(
        f'<string name="value_{i}">{name}</string><string name="date_{i}">28.12.2026, 12:00:0{i}</string><string name="type_{i}">BTT</string>'
        for i, name in ((1, f"{NAME} ({NUMBER})"), (2, "ПЛ. ОРЛОВ МОСТ (1287)"), (3, f"{NAME} ({NUMBER})")))))
    site.write("good.json", site_answer())
    device.run("emu", "geo", "fix", str(place[1]), str(place[0]))
    app.start()
    app.open_tab(TAB_FAVOURITES)
    see("favourites", "favourites_item_station_name", SHOWN)
    device.tap(id="favourites_item_settings")
    device.tap(text="Преименуване|Преименувай|Промяна на името|Информация")
    see("favourite-dialog", "android:id/button1|favourites_info_item_name")
    device.shell("input keyevent BACK")
    app.start()
    app.open_tab(TAB_FAVOURITES)
    device.tap(id="favourites_item_bar")
    device.wait(lambda: device.screen().startswith("VirtualBoardsTime"), 40)
    see("arrivals", "cs_list_item_vehicle_time")
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search("dragalevski")  # adb cannot type Cyrillic
    see("search", "vb_item_station_name", SHOWN)
    if is_large and picture == "phone-font":
        use_up_banner(app)
    show_lines(app)
    device.tap(id="schedule_vehicle_search")
    device.type(kind)
    see("lines", "schedule_item_vehicle_direction", longest[:12])
    show_lines(app)
    open_line_of(app, line)
    for _ in range(12):
        if device.find(id="pt_item_station_name", text=f"(?i){re.escape(SHOWN)}.*", limit=1):
            break
        box = device.find(id="android:id/list")
        x, high, low = (box[0] + box[2]) // 2, box[1] + (box[3] - box[1]) // 4, box[3] - (box[3] - box[1]) // 4
        device.shell(f"input swipe {x} {low} {x} {high} 400")
        time.sleep(1)
    see("stops", "pt_item_station_name", SHOWN)
    app.start()
    app.menu(MENU_CLOSEST)
    see("closest", "cs_list_item_station_caption", SHOWN)
    app.start()
    app.menu(MENU_HISTORY)
    see("history", "history_item_search_text", SHOWN)
    app.start()
    app.menu(MENU_INFORMATION["bg"])
    see("information", "about_information")
    app.start()
    device.tap(id="android:id/home")
    see("menu", "navigation_drawer_list_text")
    return wrong


def keyboard(device):
    """The height of the keyboard and is it on the screen. The height stays there after the keyboard is hidden. It is 0 when Android does not tell it."""
    found = re.search(r"mType=ime.*?mInsetsHint=Insets\{[^}]*bottom=(\d+)", device.shell("dumpsys window"))
    return int(found[1]) if found else 0, "mInputShown=true" in device.shell("dumpsys input_method")


def open_keyboard(app, tab, id):
    """Start the app, open the tab and tap its search field."""
    app.start()
    app.open_tab(tab)
    app.device.tap(id=id)
    time.sleep(1.5)
    return keyboard(app.device)


def use_up_banner(app):
    """The keyboard of Google says one time that its font has changed, and is 250 px higher then. Use it in the tab Search until this is gone.

    The check names-keyboard looks at the time before that.
    """
    device = app.device
    width, high = map(int, SMALL_PHONE[0].split("x"))
    heights = []
    for _ in range(4):
        height, _ = open_keyboard(app, TAB_SEARCH, "vb_search")
        heights.append(height)
        if height < high * MUCH:
            return
        device.screenshot(f"names-banner-{len(heights)}")
        device.shell(f"input tap {width // 2} {high * 79 // 100}")  # a key on the screen. The keys of adb do not count as use
        time.sleep(1)
    raise Fail("the keyboard has its normal height after some use", f"{heights} px")


def little_room(app, tab, id):
    """Open the keyboard in this tab with ROOM or less above it. Return the height of the screen, the room and is the keyboard on the screen.

    ROOM is the worst case that was seen: the keyboard shows that its font has changed, in three lines of text. It does not come every time and
    can have two lines only, so then the screen gets lower until the room for the app is the same.
    """
    device = app.device
    width, high = map(int, SMALL_PHONE[0].split("x"))
    device.shell(f"wm size {width}x{high}")
    device.shell("pm clear $(settings get secure default_input_method | cut -d/ -f1)")
    device.shell("settings put system font_scale 1.0")
    time.sleep(3)
    use_up_banner(app)
    device.shell(f"settings put system font_scale {LARGEST}")
    time.sleep(3)
    for _ in range(4):  # the keyboard of a lower screen can be lower too
        height, shown = open_keyboard(app, tab, id)
        if height and high - height <= ROOM:
            return high, high - height, shown
        high -= high - height - ROOM
        device.shell(f"wm size {width}x{high}")
        time.sleep(3)
    raise Fail(f"a room of {ROOM} px above the keyboard", f"{high - height} px")


def names_keyboard(app, options):
    """Writing in the search field of each tab on a small phone with the largest font, while the keyboard shows that its font has changed. Then
    nearly no room is left for the app."""
    device, seen, made = app.device, {}, {}
    if device.api < 37:
        raise Skip("only the keyboard of Android 17 shows this message")
    app.fresh(auto_update=False)
    app.start()
    app.set_favourites([("1287", "ПЛ. ОРЛОВ МОСТ"), ("0640", "TEST")])
    with screen_size(app, *SMALL_PHONE), device.kept("system font_scale"):
        for name, (tab, id) in FIELDS.items():
            *made[name], shown = little_room(app, tab, id)
            device.screenshot(f"names-keyboard-{name}")
            device.type_once("66")
            seen[name] = shown, device.texts(id, limit=0)
            device.screenshot(f"names-keyboard-{name}-written")
            print(f"NOTE  {name}: height of the screen and room {made[name]}, the keyboard is open and the text: {seen[name]}", flush=True)
    return seen == dict.fromkeys(FIELDS, (True, ["66"])), "the keyboard stays open in each tab and 66 is written", f"{seen}, the height of the screen and the room above the keyboard: {made}"


def moves_screen(device):
    """Does the keyboard move the window of the home screen up (pan), and not make it smaller?"""
    window = re.split(r"\n\s*Window #\d+", device.shell("dumpsys window windows"))
    found = [re.search(r" sim=(?:\{([^}]*)\}|#(\w+))", text) for text in window if "main.Sofbus24}" in text.split("\n")[0]]
    if not found or not found[0]:
        raise Fail("Android tells what the keyboard does with the home screen", "it is not in the list of the windows")
    words, number = found[0].groups()
    return "adjust=pan" in words if words else int(number, 16) & 0xF0 == 0x20


def keyboard_way(app, options):
    """The keyboard moves the screen up only on a small phone with the largest font, where nothing is left above it. Everywhere else it makes the
    screen smaller, so that the last rows of a list can be seen. Before Android 14 the largest font is smaller, so there it never moves the screen."""
    device, seen = app.device, {}
    app.fresh(auto_update=False)
    largest = LARGEST if device.api >= 34 else "1.3"
    screens = {"small phone": SMALL_PHONE, "phone": ("1080x1920", 420), "tablet": SMALL_TABLET}
    for name, size in screens.items():
        with screen_size(app, *size), device.kept("system font_scale"):
            for font in ("1.0", largest):
                device.shell(f"settings put system font_scale {font}")
                time.sleep(2)
                app.start()
                app.tabs()
                seen[name, font] = moves_screen(device)
    expected = {key: device.api >= 34 and key == ("small phone", largest) for key in seen}
    return seen == expected, f"the keyboard moves the screen: {expected}", seen


def keyboard_last(app, site):
    """On a normal phone the user searches in each tab and leaves the keyboard open. The last result can be reached: the list moves until it is
    over the keyboard, and a tap on it opens it. Under the keyboard the tap would be a letter."""
    device, seen = app.device, {}
    stops = [f"{number:04}" for number, in app.query(app.bundled, "select STAT_NUMBER from SOF_STAT where STAT_NAME like '%БОЯНА%'")]
    lines = app.query(app.bundled, "select VEHI_NUMBER from SOF_VEHI where VEHI_TYPE = 'BUS' and VEHI_NUMBER like '%10%'")
    app.start()
    app.set_favourites([(number, f"БОЯНА {number}") for number in stops])
    wanted = {"favourites": ("boyana", "favourites_item_station_number", len(stops)), "search": ("boyana", "vb_item_station_number", len(stops)),
              "schedule": ("10", "schedule_item_vehicle_caption", len(lines))}
    height = int(re.findall(r"\d+", device.shell("wm size"))[-1])
    for name, (tab, id) in FIELDS.items():
        text, row, count = wanted[name]
        app.start()
        app.open_tab(tab)
        if name == "search":
            app.search(text)
            device.texts(row)
        device.tap(id=id)
        if name != "search":
            device.type(text)
        time.sleep(2)
        shown = keyboard(device)[1]
        device.screenshot(f"names-last-{name}-before")
        found, last = {}, None
        for _ in range(15):
            views = [view for view in device.views() if view["id"].endswith(f"/{row}")]
            found.update((view["text"], None) for view in views)
            if views and last == views[-1]:
                break
            last = views[-1] if views else None
            left, top, right, bottom = device.box(id="android:id/list")
            low = min(bottom, height // 2)  # a normal keyboard begins below the middle
            device.shell(f"input swipe {(left + right) // 2} {low - (low - top) // 10} {(left + right) // 2} {top + (low - top) // 10} 500")
            time.sleep(1.5)
        still = keyboard(device)[1]
        device.screenshot(f"names-last-{name}-after")
        before = device.screen()
        if last:
            device.tap_box(last["box"])
        opened = bool(last) and device.wait(lambda: device.screen() != before or device.find(id="android:id/text1", limit=0), 15)
        device.screenshot(f"names-last-{name}-opened")
        seen[name] = shown, still, len(found) >= count, bool(opened)
        print(f"NOTE  {name}: {len(found)} of {count} results, the last one {last}, then the screen {device.screen()}", flush=True)
    good = dict.fromkeys(FIELDS, (True, True, True, True))
    return seen == good, f"(the keyboard is open, it stays open, all results are seen, the last one opens): {good}", seen


def keyboard_back(app, site):
    """The user writes in a search field and taps a result while the keyboard is open. After "back" the keyboard stays closed, and the text and the
    results are the same. The keyboard comes again with a tap on the field."""
    from lines import BUS_76, answer, give, open_closest, stand_at_stop  # lines.py needs this file too
    device, seen = app.device, {}
    stand_at_stop(app, site)
    give(app, site, STOP, answer(app, BUS_76))
    app.start()
    app.set_favourites([(STOP, "ПЛ. ОРЛОВ МОСТ"), ("0640", "TEST")])

    def look(name, field, text, row, search=False):
        if search:
            app.search(text)
            device.tap(id=field)
        else:
            device.tap(id=field)
            device.type(text)
        time.sleep(2)
        start, results, opened = device.screen(), device.texts(row), keyboard(device)[1]
        device.screenshot(f"keyboard-back-{name}-step-1-before")
        device.tap(id=row, text=f".*{text}.*" if name != "schedule" else None)
        if name == "schedule":
            device.tap(id="android:id/text1", limit=15)
        away = device.wait(lambda: device.screen() not in (start, "no window") and not device.screen().startswith("Popup"), 20)
        time.sleep(2)
        next_screen = device.screen(), keyboard(device)[1]
        device.shell("input keyevent KEYCODE_BACK")
        device.wait(lambda: device.screen() == start, 15)
        time.sleep(3)
        closed = not keyboard(device)[1]
        same = device.texts(field, limit=5) == [text], device.texts(row) == results
        device.screenshot(f"keyboard-back-{name}-step-2-after")
        device.tap(id=field)
        again = device.wait(lambda: keyboard(device)[1], 8)
        seen[name] = opened, bool(away), closed, *same, bool(again)
        print(f"NOTE  {name}: {seen[name]}, the other screen and its keyboard {next_screen}", flush=True)
        if again:
            device.shell("input keyevent KEYCODE_BACK")
    for name, text, row in (("favourites", STOP, "favourites_item_station_number"), ("search", STOP, "vb_item_station_number"),
                            ("schedule", "76", "schedule_item_vehicle_caption")):
        app.start()
        app.open_tab(FIELDS[name][0])
        look(name, FIELDS[name][1], text, row, name == "search")
    app.start()
    app.open_tab(TAB_SCHEDULE)
    open_line_of(app, "76")
    device.wait_screen("PublicTransport")
    number = re.search(r"\d{4}", device.texts("pt_item_station_number")[2])[0]
    give(app, site, number, answer(app, BUS_76))
    look("stops", "pt_search", number, "pt_item_station_number")
    app.start()
    open_closest(app)
    look("closest", "cs_list_search", STOP, "cs_list_item_station_distance")
    good = dict.fromkeys(seen, (True,) * 6)
    return seen == good and len(seen) == 5, f"(the keyboard is open, a result opens, the keyboard is closed after back, the same text, the same results, a tap opens the keyboard): {good}", seen


def open_line_of(app, line):
    device = app.device
    device.tap(id="schedule_vehicle_search")
    device.type(line)
    row = device.find(text=rf"\D+ {line}", id="schedule_item_vehicle_caption")
    if not row:
        raise Fail(f"line {line} is in the list", device.texts("schedule_item_vehicle_caption", limit=0)[:3])
    device.tap_box(row)
    device.tap(id="android:id/text1")
    device.wait(lambda: device.screen().startswith("PublicTransport"), 40)


def names(picture, size, font):
    def check(app, site):
        with screen_size(app, *size), app.device.kept("system font_scale"):
            app.device.shell(f"settings put system font_scale {font if app.device.api >= 34 or font == '1.0' else '1.3'}")
            wrong = walk(app, site, picture, font != "1.0")
        return not wrong, "every screen has its name, no texts that cover each other, and equal rows with the normal font", wrong or "the same"
    return with_site(check, oldest=24)


ALL = {"names-phone": names("phone", SMALL_PHONE, "1.0"), "names-phone-font": names("phone-font", SMALL_PHONE, LARGEST),
       "names-tablet": names("tablet", SMALL_TABLET, "1.0"), "names-tablet-font": names("tablet-font", SMALL_TABLET, LARGEST),
       "names-keyboard": names_keyboard, "names-keyway": keyboard_way, "names-last-result": with_site(keyboard_last), "keyboard-back": with_site(keyboard_back)}
