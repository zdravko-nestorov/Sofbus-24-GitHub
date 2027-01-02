"""The Sofbus 24 app on the emulator: its data, its start and its backup menu."""
import contextlib
import hashlib
import re
import sqlite3
import time
import xml.etree.ElementTree as ET
import zipfile

import sofiatraffic
from device import Fail, Skip

PACKAGE = "bg.znestorov.sofbus24.main"
STATIONS = "databases/sofbus24.db"
WAITING_STATIONS = "files/sofbus24.db"
FAVOURITES = "databases/favourites.db"
CONFIGURATION = "shared_prefs/configuration.xml"
SETTINGS = f"shared_prefs/{PACKAGE}_preferences.xml"
PICKERS = ("com.android.documentsui", "com.google.android.documentsui")
DOWNLOADS = "/sdcard/Download"
HOME = "shared_prefs/home_screen.xml"
HOME_STANDARD, HOME_MAP, HOME_VEHICLES = 0, 1, 2
HOME_SCREENS = {HOME_STANDARD: "Sofbus24", HOME_MAP: "ClosestStationsMap", HOME_VEHICLES: "DroidTrans"}
TAB_FAVOURITES, TAB_SEARCH, TAB_SCHEDULE = 0, 1, 2
SETTLE = 5  # seconds after a start, so the work in the background is done
# A tap on the icon of the app. A running app comes back as the user left it
ICON = (f"am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -f 0x10200000 "
        f"-n {PACKAGE}/{PACKAGE}.HomeScreenSelect > /dev/null 2>&1")

# The app texts in Bulgarian (the default) and in English
MAP_VIEW = "Google Map|Карта в Google"  # the name of the map for TalkBack. Older Google Play services take the language of the app
MENU_BACKUP = "Резервно копие|Бекъп на данни|Backup"  # the second one is the name in version 4.4.2
MENU_EXPORT = "Запазване на данни|Save data"
MENU_RESTORE = "Възстановяване на данни|Restore data"


def preferences(values):
    return f"<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>{values}</map>\n".encode()


class App:
    def __init__(self, device, apk):
        self.device = device
        self.apk = apk
        self.bundled = zipfile.ZipFile(apk).read("assets/sofbus24.db")

    # Files of the app

    def read(self, path):
        return self.device.file(path, f"run-as {PACKAGE} ")

    def write(self, path, data):
        self.device.shell(f"run-as {PACKAGE} sh -c 'mkdir -p {path.rsplit('/', 1)[0]} && cat > {path}'", data=data)
        if self.read(path) != data:
            raise Fail(f"{path} is written", "the file on the emulator is different")

    def files(self, folder):
        return self.device.shell(f"run-as {PACKAGE} ls {folder}").split()

    def query(self, data, sql):
        """Run one query on the bytes of a database."""
        copy = self.device.out / "copy.db"
        copy.write_bytes(data)
        with contextlib.closing(sqlite3.connect(copy)) as db:
            return db.execute(sql).fetchall()

    def change(self, data, statements):
        """Run statements (sql, values) on the bytes of a database. Return the new bytes."""
        copy = self.device.out / "copy.db"
        copy.write_bytes(data)
        with contextlib.closing(sqlite3.connect(copy)) as db:
            for sql, values in statements:
                db.execute(sql, values)
            db.commit()
        return copy.read_bytes()

    def stations(self, data=None):
        """The number of the stations and a short hash of all the data. Without data: the installed database."""
        data = self.read(STATIONS) if data is None else data
        if not data:
            return 0, "unreadable: the file is not there or it is empty"
        try:
            rows = [self.query(data, f"select * from {table}") for table in ("SOF_STAT", "SOF_VEHI", "SOF_VEST")]
        except sqlite3.Error as error:
            return 0, f"unreadable: {error}"
        return len(rows[0]), hashlib.sha256(repr(rows).encode()).hexdigest()[:8]

    def full_stations(self):
        """The stations that a check compares with later. No stations are never such a base: then it could compare nothing with nothing."""
        found = []

        def are_there():
            found[:] = self.stations()
            return found[0]
        if not self.device.wait(are_there, 20):
            raise Fail("the stations of the app can be read before the check", f"{found}")
        return tuple(found)

    def favourites(self):
        try:
            return self.query(self.read(FAVOURITES), "select codeo, name from favourites order by position")
        except sqlite3.Error as error:
            return f"unreadable: {error}"

    def favourite_stops(self):
        """The favourites as (stop number, name). The number is always in id. codeo is empty for a stop that was added in the app."""
        try:
            return self.query(self.read(FAVOURITES), "select id, name from favourites order by position")
        except sqlite3.Error as error:
            return f"unreadable: {error}"

    def saved(self, path):
        """All values of a settings file of the app."""
        data = self.read(path)
        values = {}
        for item in ET.fromstring(data) if data.endswith((b"</map>\n", b"</map>")) else []:
            text = item.get("value", item.text)
            values[item.get("name")] = {"true": True, "false": False}.get(text, text) if item.tag == "boolean" else text
        return values

    def favourites_file(self, rows):
        """The favourites database of the app, but with these rows (code, name)."""
        insert = ("insert into favourites (id, name, latitude, longitude, codeo, date_added, date_last_access, usage_count, position)"
                  " values (?, ?, '42.69', '23.32', ?, '01.01.2026', '01.01.2026', 1, ?)")
        return self.change(self.read(FAVOURITES), [("delete from favourites", ())] + [
            (insert, (int(code), name, code, position)) for position, (code, name) in enumerate(rows, 1)])

    def set_favourites(self, rows):
        self.stop()
        self.write(FAVOURITES, self.favourites_file(rows))
        if self.favourites() != rows:
            raise Fail(f"favourites before the test: {rows}", self.favourites())

    # Install and start

    def fresh(self, apk=None, location=True, auto_update=True, home=HOME_STANDARD):
        """A new installation with no old data."""
        self.stop()
        self.device.run("uninstall", PACKAGE)
        self.device.install(apk or self.apk)
        # Android 7 can need a moment after the installation until it knows the app here
        if not self.device.wait(lambda: "uid=" in self.device.shell(f"run-as {PACKAGE} id"), 10):
            raise Fail("a debug APK", "run-as does not work, so this is not a debug APK")
        if location:
            for name in ("FINE", "COARSE"):
                self.device.shell(f"pm grant {PACKAGE} android.permission.ACCESS_{name}_LOCATION")
        self.write(HOME, preferences(f'<int name="user_choice" value="{home}" />'))
        self.write(SETTINGS, preferences(f'<boolean name="automaticUpdate" value="{str(auto_update).lower()}" />'))

    def stop(self):
        """Close the app and also a file picker that was left open."""
        for package in (PACKAGE, *PICKERS):
            self.device.shell(f"am force-stop {package}")

    def launch(self):
        self.stop()
        self.device.shell(f"am start -W -n {PACKAGE}/{PACKAGE}.HomeScreenSelect")

    def start(self):
        """Start the app and wait for its first real screen or for the question about the location."""
        self.launch()
        self.device.wait(lambda: self.device.screen() in (*HOME_SCREENS.values(), "GrantPermissionsActivity"), 40)

    def leave(self):
        """The user goes to the home screen of Android. The app stays open in the background."""
        self.device.shell("input keyevent KEYCODE_HOME")
        self.wait_left()

    def wait_left(self):
        if not self.device.wait(lambda: self.device.focus() and PACKAGE not in self.device.focus(), 20):
            raise Fail("the app is in the background", f"the screen is {self.device.screen()}")

    def is_stopped(self, process=None):
        """No process of the app, or not this one any more, said two times. On Android 7 one empty answer came while the process still worked."""
        for pause in (0.5, 0):
            said = self.device.shell(f"pidof {PACKAGE}; echo end").split()
            if said[-1:] != ["end"] or (process in said if process else said != ["end"]):
                return False
            time.sleep(pause)
        return True

    def stop_in_background(self):
        """Android stops the app in the background to get memory. The command for it does nothing on some versions, for example Android 7.

        Then the process is ended like Android does it when memory is short: with signal 9, and only when Android itself says that the app
        is one of the background apps (500 or more).
        """
        device = self.device
        for _ in range(10):  # not in the first seconds after the app was used
            device.shell(f"am kill {PACKAGE}")
            if device.wait(self.is_stopped, 2):
                return
        process = device.shell(f"pidof {PACKAGE}").split()
        level = device.shell(f"run-as {PACKAGE} cat /proc/{process[0]}/oom_score_adj") if len(process) == 1 else ""
        if level.isdigit() and int(level) >= 500:
            device.shell(f"run-as {PACKAGE} kill -9 {process[0]}")
            # The widget can start a new process at once, for its next minute. Once it came 0.16 s after the old one had ended
            if device.wait(lambda: self.is_stopped(process[0]), 5):
                return
        raise Skip(f"Android did not stop the app in the background, processes {process}, level {level or 'unknown'}")

    def leave_and_return(self):
        """The user leaves, Android stops the app in the background to get memory, and the user comes back."""
        self.leave()
        time.sleep(3)
        self.stop_in_background()
        self.device.shell(ICON)

    def granted(self, name):
        text = self.device.shell(f"dumpsys package {PACKAGE}")
        return f"android.permission.ACCESS_{name}_LOCATION: granted=true" in text

    def download_stations(self):
        """Wait until the running app has downloaded the new stations. Return them. They are installed on the next start."""
        checked = r'name="db_last[^"]*">[^<]'
        done = self.device.wait(lambda: re.search(checked, self.read("shared_prefs/application_update.xml").decode("utf-8", "replace")), 60)
        if not done and self.device.has_network():
            raise Fail("the app checks for new stations in 60 seconds", "no check, but the emulator has a network")
        if "sofbus24.db" not in self.files("files"):
            raise Skip("the app downloaded no stations: " + ("the server has nothing newer" if self.device.has_network() else "the emulator has no network"))
        data = self.read(WAITING_STATIONS)
        if self.stations(data) == self.stations(self.bundled):
            raise Skip("the server has the same stations as the APK, so an old and a new database look the same")
        return data

    # Tabs, side menu and stops

    def tab_views(self):
        """All views in the row with the tabs of the standard home screen. It waits for them."""
        found = []

        def look():
            views = self.device.views()
            for strip in [view["box"] for view in views if view["id"].endswith("/sofbus24_tabs")]:
                found.extend(view for view in views if strip[1] <= view["box"][1] and view["box"][3] <= strip[3])
            return found
        for _ in range(2):  # Android 17 sometimes gives no views for 30 seconds, with the app on the screen and nothing in its log
            if self.device.wait(look, 30):
                break
            print("NOTE  adb read no tabs in 30 seconds, so it reads again", flush=True)
        return found

    def tabs(self):
        """The boxes of the visible tabs. A tab has no id, but it is the only thing there that can be tapped."""
        return [view["box"] for view in self.tab_views() if view["clickable"]]

    def wait_touch(self):
        """Android shows a new screen up to some seconds before it sends touches to it, and a tap in that time is lost. So the check waits for
        this first, as a user does who looks at the screen."""
        screen = self.device.screen()
        self.device.wait(lambda: re.search(rf"FocusedWindows?:[^']*name='[^']*\.{screen}\b", self.device.shell("dumpsys input")), 10)

    def open_tab(self, number):
        boxes = self.tabs()
        if len(boxes) <= number:
            raise Fail(f"the home screen has tab number {number + 1}", f"{len(boxes)} tabs on the screen {self.device.screen()}")
        self.wait_touch()
        self.device.tap_box(boxes[number])

    def menu(self, item):
        """Open the side menu and choose one line."""
        self.device.tap_box(self.menu_box(item))

    def menu_box(self, item):
        """Open the side menu and return the box of one line, for a tap of the caller. With the largest font it can be below the screen."""
        self.open_menu()
        for _ in range(3):
            if self.device.find(text=item, id="navigation_drawer_list_text", limit=1):
                break
            self.swipe_menu(up=True)
        return self.device.box(text=item, id="navigation_drawer_list_text")

    def open_menu(self):
        """A tap that does nothing is never silent: the log is kept in lost-tap-1.txt and a NOTE says which window got the touch. When it is a window of the app, look for a fault in the app. Android writes a window only when it is not the
        one of the touch before."""
        self.wait_touch()
        for number in (1, 2, 3):
            box = self.device.box(id="android:id/home")
            self.device.shell(f"log -t MenuTap {number}")
            self.device.tap_box(box)
            if self.device.find(id="navigation_drawer_list_text", limit=8):
                return
            log = self.device.run("logcat", "-d", "-b", "events", "-b", "main", "-b", "system").stdout.decode("utf-8", "replace")
            (self.device.out / f"lost-tap-{number}.txt").write_text(log)
            touched = re.findall(r"input_interaction: (.*)", re.split(r"MenuTap *: ", log)[-1])
            print(f"NOTE  tap {number} did not open the side menu, the window with the touch: {touched or 'not in the log'}", flush=True)
        raise Fail("a tap on the icon opens the side menu", "it stays closed after 3 taps")

    def swipe_menu(self, up):
        left, top, right, bottom = self.device.find(id="navigation_drawer_listview")
        x, high, low = (left + right) // 2, top + (bottom - top) // 4, bottom - (bottom - top) // 4
        self.device.shell(f"input swipe {x} {low if up else high} {x} {high if up else low} 400")
        time.sleep(1.5)

    def search(self, text):
        """Search for stops in the tab Search."""
        self.device.tap(id="vb_search")
        self.device.type(text)
        # The magnifier in the field. On Android 11 the Enter key of adb only hides the keyboard and does not search
        left, top, _, bottom = self.device.find(id="vb_search")
        self.device.tap_box([left, top, left + bottom - top, bottom])

    def vehicles_now(self, stop):
        """The vehicles that the site has for this stop. Skip when the app cannot get them: no network or no answer from the site."""
        if not self.device.has_network():
            raise Skip("the emulator has no network")
        return sofiatraffic.vehicles(stop)

    def open_stop(self, number, **view):
        """Tap the given view and wait for the arrivals of this stop. The app opens them only when the site answers."""
        self.device.tap(**view)
        if not self.device.wait(lambda: self.device.screen() == "VirtualBoardsTime", 40):
            self.vehicles_now(number)  # Skip when there is no answer
            raise Fail(f"the arrivals of stop {number} open", f"the site answers, but the screen is {self.device.screen()}")

    # Backup menu and file picker

    def open_picker(self, item):
        """Open the system file picker from the menu of the app and go to the Downloads folder."""
        self.device.tap(id="android:id/home")
        self.device.tap(text=MENU_BACKUP)
        self.device.tap(text=item)
        if not self.device.wait(lambda: "documentsui" in self.device.focus(), 10):
            raise Fail("the system file picker opens", f"it did not open, the screen is {self.device.screen()}")
        self.picker_tap(description="Show roots")
        self.picker_tap(text="Downloads", id="android:id/title")
        if self.device.api < 29 and self.device.find(id="roots_list", limit=1):  # on Android 7 the side menu stays open over the files
            right, bottom = (max(view["box"][side] for view in self.device.views()) for side in (2, 3))
            self.device.shell(f"input tap {right - 40} {bottom // 3}")
            time.sleep(1)
        if self.device.api < 29 and "mInputShown=true" in self.device.shell("dumpsys input_method"):  # the keyboard covers the button Save
            self.device.shell("input keyevent KEYCODE_BACK")
            time.sleep(1)

    def picker_tap(self, **view):
        try:
            self.device.tap(**view)
        except Fail as fail:
            if self.device.api < 29:
                raise Skip(f"the file picker of API {self.device.api} is older and different: {fail}")
            raise

    def wait_picker_closed(self):
        if not self.device.wait(lambda: PACKAGE in self.device.focus(), 8):
            raise Fail("the file picker closes", f"the screen is still {self.device.screen()}")

    def export(self):
        """Save a backup in the Download folder and return its bytes."""
        path = f"{DOWNLOADS}/sofbus24_backup.sofbus24"
        self.device.shell(f"rm -f {DOWNLOADS}/sofbus24_backup*")
        self.open_picker(MENU_EXPORT)
        self.picker_tap(text="Save|SAVE")
        self.wait_picker_closed()
        if not self.device.wait(lambda: self.device.shell(f"stat -c %s {path}").strip("0").isdigit(), 10):
            raise Fail(f"the backup is in {path}", "no such file, or it is empty")
        time.sleep(1)
        return self.device.file(path)

    def restore(self, name):
        """Choose a file from the Download folder and confirm the question of the app."""
        self.open_picker(MENU_RESTORE)
        for _ in range(4):  # Downloads keeps the names of old files, so the file can be below the screen
            if self.device.find(text=re.escape(name), limit=5):
                break
            right, bottom = (max(view["box"][side] for view in self.device.views()) for side in (2, 3))
            self.device.shell(f"input swipe {right // 2} {bottom * 7 // 10} {right // 2} {bottom * 4 // 10} 400")
        self.picker_tap(text=re.escape(name), touch=self.device.api in (24, 30))  # the pickers of Android 7 and 11 take no taps of adb for a file
        self.wait_picker_closed()
        self.device.tap(id="android:id/button1")

    def upload(self, name, data):
        """Put a file in the Download folder of the emulator."""
        self.device.shell(f"cat > {DOWNLOADS}/{name}", data=data)
        self.list_download(name)

    def list_download(self, name):
        """On Android 7 "Downloads" in the file picker shows only what is in the list of the downloads. Put this file in it, as a download that has ended."""
        if self.device.api >= 26:
            return
        size = self.device.shell(f"stat -c %s {DOWNLOADS}/{name}")
        said = self.device.shell("su 0 content insert --uri content://downloads/my_downloads --bind destination:i:6 --bind status:i:200 "
                                 f"--bind title:s:{name} --bind _data:s:/storage/emulated/0/Download/{name} --bind mimetype:s:application/octet-stream "
                                 f"--bind total_bytes:i:{size} --bind is_visible_in_downloads_ui:b:true --bind scanned:i:0 --bind visibility:i:2")
        if said:
            print(f"NOTE  the file is not in the list of the downloads: {said[-200:]}", flush=True)
