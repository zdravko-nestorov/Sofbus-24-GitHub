#!/usr/bin/env python3
"""A fake transport site for a test build of Sofbus 24.

Usage: fake_site.py PORT FOLDER [--minutes N]

FOLDER/mode holds one word and is read at every request, so the answer can change while the app runs:
  good     arrivals from FOLDER/good.json (a small answer is built in)
  text     an answer that is not JSON        empty   {}         list   []
  404      code 404                          500     code 500
  hang     the site accepts and never answers (until the mode changes)
  hangone  only the first question for arrivals gets no answer, the next ones are good
  expired  code 419 until the app asks for new cookies, then good
  nocookie no cookies, and code 500 for the arrivals
FOLDER/configuration.xml and FOLDER/sofbus24.db are served when they exist. FOLDER/slow-db holds seconds to wait first.
When there is a folder FOLDER/stops, the good answer for a stop is its file stops/STOP.json, not good.json.
A stop without a file there gets an empty list.
GET /alerts gives the route changes: FOLDER/alerts.pb, or the real answer of 29.12.2026 that is next to this file. The modes
hang, text, empty (0 bytes), cut (half of the answer), none (no notices) and 500 change this answer too.
FOLDER/slow holds seconds to wait before each answer about cookies and arrivals, and the same again before its text.
Every request is one line in FOLDER/requests.log. A question for arrivals ends with stop=NUMBER.
In FOLDER/all-times.log each request has three exact times: the connection came, the request was read, and its answer was written.
"""
import argparse
import json
import re
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

GOOD = json.dumps({"1": {
    "id": 1, "name": "94", "ext_id": "A94", "type": 1, "route_name": "СТАНЦИЯ - ТЕСТ", "last_stop": "TB0682", "st_name": "ТЕСТ",
    "details": [{"t": 5, "ac": True, "wheelchairs": True, "bikes": False}, {"t": 17, "ac": False, "wheelchairs": True, "bikes": False}]}})

FILES = "configuration.xml", "sofbus24.db"
STOP = re.compile(rb'"stop"\s*:\s*"(\d+)"')  # digits only, so it is never a path


class Site(BaseHTTPRequestHandler):
    folder = Path(".")
    cookies = 0
    held = False
    stop = ""

    def setup(self):
        self.connected = time.time()
        super().setup()

    def handle_one_request(self):
        """As in Python, and the times are written. So a late answer is known as one of this site or of the network."""
        self.came = None
        super().handle_one_request()
        if self.came:
            with open(self.folder / "all-times.log", "a") as log:
                log.write(f"{self.connected:.3f} {self.came:.3f} {time.time():.3f} {self.command} {self.path}\n")

    def parse_request(self):
        self.came = time.time()
        return super().parse_request()

    def mode(self):
        path = self.folder / "mode"
        return path.read_text().strip() if path.exists() else "good"

    def log_message(self, *args):
        pass

    def note(self, code):
        with open(self.folder / "requests.log", "a") as log:
            log.write(f"{time.strftime('%H:%M:%S')} {self.command} {self.path} {self.mode()} {code}{self.stop}\n")

    def slow(self):
        path = self.folder / "slow"
        time.sleep(float(path.read_text()) if path.exists() and self.path.split("?")[0].strip("/") not in FILES else 0)

    def answer(self, code, data=b"", headers=()):
        self.note(code)
        self.slow()
        self.send_response(code)
        for name, value in headers:
            self.send_header(name, value)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        if data:
            self.slow()
        self.wfile.write(data)

    def hang(self):
        self.note("hang")
        while self.mode() == "hang":
            time.sleep(0.3)
        self.close_connection = True

    def do_GET(self):
        name = self.path.split("?")[0].strip("/")
        if name in FILES:
            slow = self.folder / "slow-db"
            if slow.exists():
                time.sleep(float(slow.read_text()))
            path = self.folder / name
            return self.answer(200, path.read_bytes()) if path.exists() else self.answer(404)
        if self.mode() == "hang":
            return self.hang()
        if name == "alerts":
            return self.alerts()
        if self.mode() == "nocookie":
            return self.answer(200)
        Site.cookies += 1
        self.answer(200, headers=[("Set-Cookie", f"XSRF-TOKEN=test{Site.cookies}; path=/"),
                                  ("Set-Cookie", f"sofia_traffic_session=test{Site.cookies}; path=/")])

    def alerts(self):
        path = self.folder / "alerts.pb"
        good = (path if path.exists() else Path(__file__).with_name("alerts.pb")).read_bytes()
        mode = self.mode()
        if mode == "500":
            return self.answer(500, b"error")
        bodies = {"text": b"<html>error</html>", "empty": b"", "cut": good[:len(good) // 2], "none": b"\x0a\x05\x0a\x032.0"}
        self.answer(200, bodies.get(mode, good), [("Content-Type", "application/octet-stream")])

    def arrivals(self, question):
        """The good answer. With the folder stops, each stop has its own file there and another stop has no vehicles."""
        stops = self.folder / "stops"
        if stops.is_dir():
            asked = STOP.search(question)
            path = stops / f"{asked[1].decode()}.json" if asked else None
            return path.read_text(encoding="utf-8") if path and path.is_file() else "[]"
        good = self.folder / "good.json"
        return good.read_text() if good.exists() else GOOD

    def do_POST(self):
        came = time.time()
        question = self.rfile.read(int(self.headers.get("Content-Length", 0)))
        asked = STOP.search(question)
        self.stop = f" stop={asked[1].decode()}" if asked else ""
        mode = self.mode()
        if mode == "hang":
            return self.hang()
        if mode == "hangone" and not Site.held:
            Site.held = True
            self.note("hang")
            time.sleep(90)  # longer than every time limit of the app
            self.close_connection = True
            return
        if mode == "expired" and "XSRF-TOKEN=test" + str(max(Site.cookies, 2)) not in self.headers.get("cookie", ""):
            return self.answer(419)
        if mode in ("404", "500"):
            return self.answer(int(mode), b"error")
        if mode == "nocookie":
            return self.answer(500, b"error")
        texts = {"text": "<html>error</html>", "empty": "{}", "list": "[]"}
        body = texts.get(mode) or self.arrivals(question)
        self.answer(200, body.encode(), [("Content-Type", "application/json")])
        with open(self.folder / "times.log", "a") as log:  # exact, to see where a slow load waits
            log.write(f"{came:.3f} {time.time():.3f}\n")


def main():
    parser = argparse.ArgumentParser(description="A fake transport site for tests.")
    parser.add_argument("port", type=int)
    parser.add_argument("folder", type=Path)
    parser.add_argument("--minutes", type=float, default=30, help="it stops by itself after this time")
    options = parser.parse_args()
    options.folder.mkdir(parents=True, exist_ok=True)
    Site.folder = options.folder
    server = ThreadingHTTPServer(("127.0.0.1", options.port), Site)
    server.daemon_threads = True
    timer = threading.Timer(options.minutes * 60, server.shutdown)
    timer.daemon = True
    timer.start()
    server.serve_forever()


if __name__ == "__main__":
    main()
