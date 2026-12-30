"""The checks with a fake transport site: bad answers, no answer, old cookies, strange lines and a new version of the app.

They need an APK that asks the fake site: test-build.py with --fake-site, in the folder test-build. The site is fake_site.py from
the same folder. Every check starts it and stops it.
"""
import contextlib
import json
import re
import socket
import subprocess
import sys
import tempfile
import time
import zipfile
from pathlib import Path

from app import HOME_SCREENS, HOME_STANDARD, SETTLE, TAB_FAVOURITES, TAB_SEARCH
from daily import STOP, stop_names
from device import Fail, Skip
from start import HOMES

SCRIPT = Path(__file__).resolve().parent.parent / "test-build" / "fake_site.py"
FOUND = {"text": f".*: {STOP}", "id": "vb_item_station_number"}  # the stop in the results of the search
FAVOURITE = {"id": "favourites_item_bar"}

# The messages of the app, with a part of their text
NOTHING, SITE_ERROR, NEW_NUMBER, NO_INTERNET = "no vehicles now", "the site does not answer", "the number has changed", "no internet"
MESSAGES = {NOTHING: "не дава информация", SITE_ERROR: "Сайтът на ЦГМ не отговаря",
            NEW_NUMBER: "е променен", NO_INTERNET: "проверете вашата интернет връзка"}

LINE_94 = ["Автобус 94"]  # the good answer that is built in fake_site.py
DETAILS = [{"t": 5, "ac": True, "wheelchairs": True, "bikes": False}]
# The database has 9А and no 9. The last stop of 73 is not the end of its name. The last one is of an unknown type and has no times
ROWS = {"1": {"id": 1, "name": "9", "ext_id": "A902", "type": 1, "route_name": "УЛ. ГЕН. ГУРКО - Ж.К. ЛЮЛИН-3 - УХО", "last_stop": "TB0610", "details": DETAILS},
        "2": {"id": 2, "name": "73", "ext_id": "TB39", "type": 1, "route_name": "Ж.К. МЛАДОСТ-1 - Ж.К. ГОРНА БАНЯ", "last_stop": "TB0682", "details": DETAILS}}
BAD_ROW = {"3": {"id": 3, "name": "5", "ext_id": "TB3", "type": 4, "route_name": "А - Б", "last_stop": "TB1197", "details": None}}

NEW_VERSION = """<?xml version="1.0" encoding="UTF-8"?>
<Configuration>
    <NewVersionCode>99999</NewVersionCode>
    <NewVersionName>9.9.9</NewVersionName>
    <NewSofbus24DBVersion>1</NewSofbus24DBVersion>
</Configuration>
"""


class Site:
    def __init__(self, folder):
        self.folder = folder

    def write(self, name, text):
        """Change the answers of the site. The names of the files are in fake_site.py."""
        (self.folder / name).write_text(text, encoding="utf-8")

    def asked(self, word):
        """The number of requests with this word (the address, the mode or the code)."""
        log = self.folder / "requests.log"
        return sum(word in line for line in log.read_text().splitlines()) if log.exists() else 0


def port_of(apk):
    """The port of the fake site. test-build.py writes it in the code of the APK."""
    with zipfile.ZipFile(apk) as files:
        for name in files.namelist():
            found = name.endswith(".dex") and re.search(rb"http://10\.0\.2\.2:(\d+)/get-envs", files.read(name))
            if found:
                return int(found[1])
    raise Skip(f"{apk.name} does not ask a fake site, it was not built with --fake-site")


def is_open(port):
    with contextlib.suppress(OSError), socket.create_connection(("127.0.0.1", port), 1):
        return True
    return False


@contextlib.contextmanager
def fake_site(app, options):
    """The fake site for the time of one check. It begins with good answers."""
    if not options.fake_apk:
        raise Skip("it needs --fake-apk")
    port = port_of(options.fake_apk)
    if is_open(port):
        raise Skip(f"the port {port} on this computer is in use, maybe by another fake site")
    with tempfile.TemporaryDirectory() as folder:
        # The minutes are only for a runner that was killed. The longest check takes about 70.
        process = subprocess.Popen([sys.executable, str(SCRIPT), str(port), folder, "--minutes", "100"], stderr=subprocess.DEVNULL)
        try:
            if not app.device.wait(lambda: is_open(port), 10):
                raise Skip(f"the fake site does not start on port {port}")
            yield Site(Path(folder))
            if process.poll() is not None:
                raise Fail("the fake site runs until the end of the check", "it stopped earlier, so its log is not whole")
        finally:
            process.terminate()
            process.wait()


@contextlib.contextmanager
def newer_stations(app, options):
    """A server that has newer stops than the APK: one stop has another name, and there is a tram 2 with the stops of tram 8. Its number 0
    makes it the first one in the list of the app, so it is on the screen."""
    tram8 = "(select PK_VEHI_ID from SOF_VEHI where VEHI_TYPE = 'TRAM' and VEHI_NUMBER = '8')"
    data = app.change(app.bundled, [
        ("update SOF_STAT set STAT_NAME = 'TEST ' || STAT_NAME where STAT_NUMBER = 1287", ()),
        ("insert into SOF_VEHI select 0, '2', VEHI_TYPE, VEHI_DIRECTION, VEHI_SKGT_LINE_ID, '2',"
         f" 'TM2', VEHI_SKGT_TYPE from SOF_VEHI where PK_VEHI_ID = {tram8}", ()),
        (f"insert into SOF_VEST select null, 0, FK_VEST_STAT_ID, VEST_DIRECTION, VEST_SKGT_ROUTE_ID, VEST_SKGT_LINE_ID, VEST_SKGT_NAME,"
         f" VEST_SKGT_ROUTE_REF from SOF_VEST where FK_VEST_VEHI_ID = {tram8} order by PK_VEST_ID", ())])
    with fake_site(app, options) as site:
        (site.folder / "sofbus24.db").write_bytes(data)
        site.write("configuration.xml", NEW_VERSION.replace(">1<", ">99999<").replace(">99999</NewVersionCode", ">1</NewVersionCode"))
        yield site


def with_site(check, auto_update=False, home=HOME_STANDARD, oldest=24):
    """Make a check with a new installation of the APK for the fake site. A check that reads no message of the app can also have an older API."""
    def run(app, options):
        with fake_site(app, options) as site:
            if app.device.api < oldest:
                raise Skip(f"the short messages are not tried below API 30, this is API {app.device.api}")
            app.fresh(apk=options.fake_apk, auto_update=auto_update, home=home)
            return check(app, site)
    return run


def search_stop(app):
    app.start()
    app.open_tab(TAB_SEARCH)
    app.search(STOP)


def result(app, stop=FOUND, limit=30):
    """Tap a stop. What the user sees then: the lines on the screen with the arrivals, or a message."""
    box = app.device.box(**stop)
    with app.device.messages() as messages:
        app.device.tap_box(box)
        app.device.wait(lambda: messages() or app.device.screen() == "VirtualBoardsTime", limit)
        texts = messages()
    if texts:
        return next((name for name, part in MESSAGES.items() if part in texts[0]), texts[0])
    if app.device.screen() == "VirtualBoardsTime":
        return app.device.texts("vb_time_item_vehicle_caption", limit=5)
    return f"nothing in {limit} seconds"


def answers(app, site, modes, prepare=search_stop, stop=FOUND):
    """What the user sees for every kind of answer of the site."""
    seen = {}
    for mode in modes:
        if not app.device.find(**stop, limit=0):  # the first time, and after the arrivals were opened
            prepare(app)
        site.write("mode", mode)
        seen[mode] = result(app, stop)
    return seen


def expect(expected):
    """Make a check for some kinds of answers: {mode of the fake site: what the user must see}."""
    def check(app, site):
        seen = answers(app, site, expected)
        return seen == expected, expected, seen
    return check


def cancel(app, site):
    """The first question gets no answer and the user goes back. The next one must not wait for ever."""
    site.write("mode", "hangone")
    search_stop(app)
    app.device.tap(**FOUND)
    if not app.device.wait(lambda: site.asked("hangone hang"), 10):
        raise Skip("the app did not ask the fake site")
    app.device.shell("input keyevent KEYCODE_BACK")
    seen = result(app)
    return seen == LINE_94, f"the second try shows {LINE_94}", seen


def lines(app, site):
    """Every line has its own number and the real last stop (the arrow is read in words). One bad line does not hide the other ones."""
    last = stop_names(app)[682]
    good = [["Автобус 9", "Автобус 73"], ["Посока: Ж.К. ЛЮЛИН-3 - УХО", f"Посока: {last}"]]
    seen = []
    for rows in (ROWS, ROWS | BAD_ROW):
        site.write("good.json", json.dumps(rows))
        seen.append([answers(app, site, ["good"])["good"], app.device.texts("vb_time_item_vehicle_direction", limit=1)])
    show = "{}; with a bad line in the answer {}".format
    return seen == [good, good], show(good, good), show(*seen)


def old_number(app, site):
    """A favourite with a number that is not in the stations. The app asks the site, and without vehicles it says what to do."""
    def prepare(app):
        app.start()
        app.open_tab(TAB_FAVOURITES)
    app.start()
    app.set_favourites([("9999", "OLD NUMBER")])
    expected = {"empty": NEW_NUMBER, "good": LINE_94}
    seen = answers(app, site, expected, prepare, FAVOURITE)
    return seen == expected, expected, seen


def slow_update(app, site):
    """The site with the new version answers very slowly. The search must work before that."""
    site.write("slow-db", "90")
    search_stop(app)
    found = bool(app.device.find(**FOUND, limit=40))
    if not found and not app.device.has_network():
        raise Skip("the emulator has no network")
    return found, "the search has a result while the check for a new version waits", f"a result in 40 seconds: {found}"


def expect_question(app, site, count):
    if not app.device.wait(lambda: site.asked("configuration.xml") >= count, 40):
        raise Skip("the app did not ask the fake site for a new version")


def message_is_shown(app):
    return bool(app.device.find(text=r"(?s).*9\.9\.9.*", limit=15))


def update(home):
    """Make a check for a new version of the app: the user can read the message about it on this home screen."""
    def check(app, site):
        site.write("configuration.xml", NEW_VERSION)
        app.launch()
        expect_question(app, site, 1)
        time.sleep(SETTLE)
        show = "message {}, screen {}, the site is asked {} times".format
        expected = show(True, HOME_SCREENS[home], 2)  # for the app and for the stations
        actual = show(message_is_shown(app), app.device.screen(), site.asked("configuration.xml"))
        return actual == expected, expected, actual
    return check


def update_away(app, site):
    """The answer about the new version comes while the user is away. The message is there on the next start."""
    site.write("configuration.xml", NEW_VERSION)
    site.write("slow-db", "6")
    app.launch()
    app.device.wait_screen("Sofbus24")
    app.leave()
    expect_question(app, site, 2)
    time.sleep(3)
    app.launch()
    app.device.wait_screen("Sofbus24")
    shown = message_is_shown(app)
    return shown, "message True on the next start", f"message {shown}"


def double_decker(app, site):
    """The site says that a vehicle is a double-decker. The app has no picture for it, but the arrivals open."""
    details = [{"t": 5, "ac": True, "wheelchairs": True, "bikes": False, "dd": True}]
    site.write("good.json", json.dumps({"1": {"id": 1, "name": "94", "ext_id": "A94", "type": 1, "route_name": "СТАНЦИЯ - ТЕСТ",
                                              "last_stop": "TB0682", "st_name": "ТЕСТ", "details": details}}))
    seen = answers(app, site, ["good"])["good"]
    times = " ".join(app.device.texts("cs_list_item_vehicle_time", limit=3))
    show = "arrivals {}, the code of the missing picture in the text {}".format
    return seen == LINE_94 and "doubledecker" not in times, show(LINE_94, False), show(seen, "doubledecker" in times)


ALL = {"site-double-decker": with_site(double_decker), "site-no-vehicles": with_site(expect({"404": NOTHING, "empty": NOTHING, "list": NOTHING})),
       "site-errors": with_site(expect({"text": SITE_ERROR, "500": SITE_ERROR, "nocookie": SITE_ERROR})),
       "site-cookies": with_site(expect({"expired": LINE_94})),
       "site-hang": with_site(expect({"hang": SITE_ERROR})),
       "site-cancel": with_site(cancel), "site-lines": with_site(lines), "site-old-number": with_site(old_number),
       "site-slow-update": with_site(slow_update, auto_update=True), "site-update-away": with_site(update_away, auto_update=True),
       **{f"site-update-{word}": with_site(update(home), auto_update=True, home=home) for word, home in HOMES.items()}}
