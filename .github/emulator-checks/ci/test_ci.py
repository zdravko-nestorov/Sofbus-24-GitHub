#!/usr/bin/env python3
"""Tests of the tools of the workflow, without an emulator: python3 -B test_ci.py"""
import ast
import contextlib
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import unittest
import zlib
from pathlib import Path
from unittest import mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
import plan  # noqa: E402
import report  # noqa: E402
import run_part  # noqa: E402
import checks  # noqa: E402
import closest  # noqa: E402
import data  # noqa: E402
import start  # noqa: E402
import widget  # noqa: E402
import lines  # noqa: E402
import look  # noqa: E402
import pages  # noqa: E402
import second  # noqa: E402
from app import App  # noqa: E402
from device import Device, Fail, Skip, tap_without_screen  # noqa: E402

MEASURED = json.loads((plan.HERE / "seconds.json").read_text())
ALL = list(plan.checks.ALL)


class Split(unittest.TestCase):
    def names(self, table, api="36"):
        return [name for part in table if part["api"] == api for name in part["checks"].split(",")]

    def test_every_check_runs_exactly_once(self):
        parts, live = plan.plan(["36", "24"], [], 600, MEASURED)
        for api in ("36", "24"):
            self.assertEqual(sorted([*self.names(parts, api), *self.names(live, api), *plan.ONLY_BY_NAME]), sorted(ALL))

    def test_the_real_site_is_only_in_one_part(self):
        parts, live = plan.plan(["36"], [], 600, MEASURED)
        self.assertEqual(len(live), 1)
        self.assertFalse([name for name in self.names(parts) if plan.is_live(name)])
        self.assertIn("arrivals", self.names(live))
        self.assertIn("themes-phone", self.names(live))  # it opens the arrivals

    def test_the_parts_have_nearly_the_same_length(self):
        parts, _ = plan.plan(["36"], [], 600, MEASURED)
        seconds = plan.seconds_of("36", MEASURED)
        # A check that is longer than a part has a part of its own
        self.assertFalse([part for part in parts if "," in part["checks"] and max(seconds[name] for name in part["checks"].split(",")) > 600])
        long = [sum(seconds[name] for name in part["checks"].split(",")) for part in parts if "," in part["checks"]]
        self.assertLess(max(long), 660)
        self.assertLess(max(long) - min(long), 90)

    def test_the_measured_seconds_of_the_version_win(self):
        self.assertEqual(plan.seconds_of("36", {"mac": {"stations": 1}, "24": {"stations": 2}, "36": {"stations": 3}})["stations"], 3)
        self.assertEqual(plan.seconds_of("36", {"mac": {"stations": 1}, "24": {"stations": 2}})["stations"], 2)

    def test_android_16_starts_first(self):
        self.assertEqual((*plan.FULL, *plan.WIDGET), ("36", "30", "24", "37", "34", "31", "29", "26"))

    def test_the_other_versions_get_only_the_widget(self):
        parts, live = plan.plan(["31"], [], 600, MEASURED)
        self.assertEqual(sorted(self.names(parts, "31")), sorted(name for name in ALL if name.startswith("widget-")))
        self.assertEqual(live, [])

    def test_a_group_and_a_name(self):
        parts, _ = plan.plan(["36"], ["site", "stations"], 600, MEASURED)
        self.assertEqual(sorted(self.names(parts)), sorted(["stations", *(name for name in ALL if name.startswith("site-"))]))

    def test_one_name_without_its_group(self):
        group, _ = plan.plan(["36"], ["widget-first-tap"], 600, MEASURED)
        self.assertEqual(sorted(self.names(group)), ["widget-first-tap", "widget-first-tap-map", "widget-first-tap-vehicles"])
        one, _ = plan.plan(["36"], ["=widget-first-tap"], 600, MEASURED)
        self.assertEqual(self.names(one), ["widget-first-tap"])


class Verdict(unittest.TestCase):
    def verdict(self, trial, *rows):
        return report.verdict({"36": {str(i): {"status": status, "text": text} for i, (status, text) in enumerate(rows)}}, trial)

    def test_a_failed_or_skipped_check_is_red(self):
        for row in (("FAIL", ""), ("SKIP", "reason: the emulator has no network")):
            self.assertEqual(self.verdict(False, ("PASS", ""), row)[1], 1)
        self.assertEqual(self.verdict(False, ("PASS", ""), ("SKIP", "reason: API 24 has no approximate location"))[1], 0)

    def test_a_trial_is_green_and_says_the_numbers(self):
        title, code = self.verdict(True, ("PASS", ""), ("FAIL", ""), ("FAIL", ""), ("SKIP", "reason: x"))
        self.assertEqual((title, code), ("## TRIAL: 2 FAIL, 1 SKIP, 0 MISSING, 1 PASS", 0))

    def test_a_missing_result_is_red_but_not_in_a_trial(self):
        self.assertEqual(self.verdict(False, ("PASS", ""), ("MISSING", ""))[1], 1)
        title, code = self.verdict(True, ("PASS", ""), ("MISSING", ""))
        self.assertTrue(title.startswith("## TRIAL: 0 FAIL, 0 SKIP, 1 MISSING, 1 PASS\n"))
        self.assertEqual(0, code)
        self.assertEqual(report.verdict({}, False)[1], 1)
        self.assertEqual(report.verdict({}, True)[1], 1)


class Report(unittest.TestCase):
    PLAN = [{"api": "36", "part": "1", "checks": "a,b"}, {"api": "24", "part": "1", "checks": "a"}]

    def collect(self, rows):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / "result-36-1").mkdir()
            (Path(folder) / "result-36-1/results.json").write_text(json.dumps({"label": "36-1", "wanted": ["a", "b"], "rows": rows}))
            return report.collect(folder, self.PLAN)

    def test_a_part_without_a_result_is_missing(self):
        found = self.collect([{"name": "a", "status": "PASS", "seconds": 5, "text": "x | y"}])
        self.assertEqual({(api, name): row["status"] for api, rows in found.items() for name, row in rows.items()},
                         {("36", "a"): "PASS", ("36", "b"): "MISSING", ("24", "a"): "MISSING"})
        self.assertIn("| `b` | 36 | no result", report.table(found))

    def test_an_emulator_that_did_not_start_is_named(self):
        with tempfile.TemporaryDirectory() as folder:
            (Path(folder) / "no-emulator.txt").write_text("24 1\n")
            found = report.collect(folder, self.PLAN)
        self.assertIn("| `a` | 24 | the emulator did not start, see part 1 |", report.table(found))
        self.assertIn("| `a` | 36 | no result, see part 1 |", report.table(found))
        for trial, code in ((True, 0), (False, 1)):
            title, actual = report.verdict(found, trial)
            self.assertIn("**The emulator did not start: API 24.**", title)
            self.assertEqual(actual, code)

    def test_only_one_part_has_no_folder(self):
        with tempfile.TemporaryDirectory() as folder:
            row = {"name": "a", "status": "PASS", "seconds": 5, "text": ""}
            (Path(folder) / "results.json").write_text(json.dumps({"label": "24-1", "wanted": ["a"], "rows": [row]}))
            self.assertEqual(report.collect(folder, self.PLAN[1:]), {"24": {"a": row}})

    def test_a_check_that_needs_the_blocked_site_is_not_only_skipped(self):
        reason = "reason: the site sofiatraffic.bg does not answer: URLError"
        for run_part.label, expected in (("36-3", "FAIL"), ("36-live", "SKIP")):
            self.assertEqual(run_part.hidden_need("SKIP", reason)[0], expected)
        run_part.label = "36-3"
        self.assertEqual(run_part.hidden_need("SKIP", "reason: it is new in API 31")[0], "SKIP")

    def test_an_error_in_a_check_is_a_fail(self):
        def broken(*_):
            raise IndexError("list index out of range")
        with contextlib.redirect_stderr(io.StringIO()):
            status, text = run_part.run("a", None, None, broken)
        self.assertEqual(status, "FAIL")
        self.assertRegex(text, r"the check itself broke: IndexError: list index out of range, in test_ci.py line \d+")

    def test_the_text_does_not_break_the_table(self):
        found = self.collect([{"name": "a", "status": "FAIL", "seconds": 5, "text": "x | y\n<b>"}])
        self.assertIn("| `a` | 36 | x \\| y &lt;b> |", report.table(found))


class Again(unittest.TestCase):
    def test_a_pass_at_the_second_try_is_seen(self):
        def check(name, app, options):
            print("some line\nNOTE  tap 1 did nothing")
            return "PASS", "expected: 1 | actual: 1"
        status, text = run_part.run("one", None, None, check)
        self.assertEqual(("PASS", 1), (status, text.count("NOTE")))
        rows = {"36": {"one": {"name": "one", "status": status, "seconds": 1, "text": text}, "two": {"name": "two", "status": "PASS", "seconds": 1, "text": "good"}}}
        part = report.table(rows).split("not at the first try")[1].split("<details>")[0]
        self.assertIn("| `one` | 36 | 1 |", part)
        self.assertNotIn("two", part)


class TapWithoutScreen(unittest.TestCase):
    """The times are from two real runs on Android 14. In both the tap on the search field was lost."""
    LINES = ("  {}   552   572 I wm_relaunch_resume_activity: [0,84670710,8,bg.znestorov.sofbus24.main/.Sofbus24,{}]\n"
             "  57.854  4603  4603 I wm_on_resume_called: [84670710,bg.znestorov.sofbus24.main.Sofbus24,RESUME_ACTIVITY,0]\n"
             "  {}   546   653 I input_focus: [Focus entering b4f7d85 bg.znestorov.sofbus24.main/bg.znestorov.sofbus24.main.Sofbus24 (server),"
             "reason=Window became focusable. Previous reason: NOT_VISIBLE]\n")

    def test_the_screen_was_away(self):
        self.assertTrue(tap_without_screen(self.LINES.format("86.387", "80000000", "86.876"), 86.5, 86.64))
        self.assertTrue(tap_without_screen(self.LINES.format("57.628", "80000000", "58.439"), 57.90, 57.98))

    def test_the_screen_is_not_back_yet(self):
        self.assertTrue(tap_without_screen(self.LINES.format("86.387", "80000000", "86.876").splitlines()[0], 86.5, 86.64))

    def test_the_tap_was_before_or_after_it(self):
        lines = self.LINES.format("86.387", "80000000", "86.876")
        self.assertFalse(tap_without_screen(lines, 85.1, 85.3))
        self.assertFalse(tap_without_screen(lines, 87.0, 87.2))

    def test_a_turn_right_after_it_is_a_fault(self):
        lines = self.LINES.format("86.387", "80000000", "86.876").splitlines(True)
        lines.insert(1, lines[0].replace("86.387", "86.450").replace("80000000", "480"))
        self.assertFalse(tap_without_screen("".join(lines), 86.5, 86.64))

    def test_every_repeat_is_counted(self):
        device = Device.__new__(Device)
        device.api, device.began = 34, __import__("time").time()
        said = {"echo": "86.5\n86.64", "logc": self.LINES.format("86.387", "80000000", "86.876")}
        device.shell = mock.Mock(side_effect=lambda command: said.get(command[:4], ""))
        seen = io.StringIO()
        with contextlib.redirect_stdout(seen), mock.patch("time.sleep"):
            device.tap_box((0, 0, 10, 10))
        self.assertEqual(3, device.shell.call_count)
        self.assertEqual("input tap 5 5", device.shell.call_args.args[0])
        rows = {"34": {"look": {"name": "look", "status": "PASS", "seconds": 1, "text": f"good || {seen.getvalue()}"}}}
        self.assertIn("Taps repeated after a relaunch by Android: 1, API 34: 1", report.table(rows))
        rows["34"]["look"]["text"] = "good"
        self.assertIn("Taps repeated after a relaunch by Android: 0", report.table(rows))

    def test_any_other_reason_is_a_fault(self):
        self.assertFalse(tap_without_screen(self.LINES.format("86.387", "40000000", "86.876"), 86.5, 86.64))
        self.assertFalse(tap_without_screen("", 86.5, 86.64))


class ClosedByGoogle(unittest.TestCase):
    """The update of the maps closes the app. A check runs again only when the app was really gone, and not when it was alive and gave a wrong answer."""
    STARTED = "I am_proc_start: [0,5,10229,bg.znestorov.sofbus24.main,next-top-activity,{}]\n"
    STOPPED = "I am_kill : [0,5,bg.znestorov.sofbus24.main,0,stop bg.znestorov.sofbus24.main due to from pid 9,2]\n"
    GONE = "I am_proc_died: [0,5,bg.znestorov.sofbus24.main,0,2]\n"

    def answer(self, said, events):
        return run_part.closed_by_google(mock.Mock(shell=lambda command: events if "-b events" in command else said))

    def test_the_app_was_gone(self):
        self.assertTrue(self.answer(run_part.GOOGLE_RESTART, self.STARTED + self.GONE))

    def test_the_app_was_alive_or_the_check_stopped_it(self):
        for events in ("", self.STARTED, self.STARTED + self.STOPPED, self.STARTED + self.STOPPED + self.GONE, self.GONE.replace("bg.znestorov", "com.other")):
            self.assertFalse(self.answer(run_part.GOOGLE_RESTART, events), events)

    def test_without_the_update_nothing_runs_again(self):
        self.assertFalse(self.answer("", self.STARTED + self.GONE))


class Broken(unittest.TestCase):
    def run_broken(self, trial):
        """A part whose first check passes, and which breaks before the second one. Return its exit code and the title and code of the table."""
        def main():
            run_part.rows.append({"name": "one", "status": "PASS", "seconds": 1, "text": "good"})
            raise IndexError("list index out of range")
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(run_part.run_checks, "main", main), mock.patch.object(run_part, "rows", []), \
                mock.patch.object(sys, "argv", ["run_part.py", "24-1", "--checks", "one,two", "--out", folder]), \
                mock.patch.dict(os.environ, {"TRIAL": trial}), contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            code = run_part.main()
            found = report.collect(folder, [{"api": "24", "part": "1", "checks": "one,two"}])
        return code, found, *report.verdict(found, trial == "true")

    def test_a_trial_stays_green_and_names_the_lost_checks(self):
        code, found, title, red = self.run_broken("true")
        self.assertEqual((0, 0), (code, red))
        self.assertIn("1 checks did not run:** two (API 24)", title)
        self.assertIn("IndexError", found["24"]["two"]["text"])

    def test_a_real_run_is_red(self):
        code, _, _, red = self.run_broken("false")
        self.assertEqual((1, 1), (code, red))


class AdbHangsAfterTheCheck(unittest.TestCase):
    """The result of a check stays when adb gives no answer to the questions after it. Seen on Android 10."""
    HANG = subprocess.TimeoutExpired(["adb", "-s", "one", "shell", "logcat"], 60)

    def test_the_result_is_kept_and_is_a_fail(self):
        for passed, crashes in ((False, [[], self.HANG]), (True, [[], self.HANG])):
            app = mock.Mock()
            app.device.crashes.side_effect = crashes
            with mock.patch.dict(run_part.run_checks.ALL, {"one": lambda app, options: (passed, "the new hour", "the old hour")}):
                status, text = run_part.run_checks.run("one", app, None)
            self.assertEqual("FAIL", status)
            self.assertIn("expected: the new hour | actual: the old hour, and then adb gave no answer", text)

    def test_it_was_not_closed_by_google(self):
        self.assertFalse(run_part.closed_by_google(mock.Mock(shell=mock.Mock(side_effect=self.HANG))))


class Midnight(unittest.TestCase):
    def loads(self, after_noon):
        log = "".join(f"{hour} GET /trip/getVirtualTable stop=1287\n" for hour in ("23:57:20", "00:00:33", "00:03:33"))
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(widget, "BEGAN_AFTER_NOON", after_noon):
            (Path(folder) / "requests.log").write_text(log)
            times = widget.loads(mock.Mock(folder=Path(folder)), "1287")
            return [after - before for before, after in zip(times, times[1:])]

    def test_the_first_load_after_midnight_counts(self):
        self.assertEqual([193, 180], self.loads(True))

    def test_without_this_it_was_lost(self):
        self.assertNotEqual([193, 180], self.loads(False))


class Refused(unittest.TestCase):
    HELPER = "I ActivityTaskManager: START u0 {cmp=com.google.android.apps.nexuslauncher/com.android.launcher3.proxy.ProxyActivityStarter (has extras)}\n"
    SETTINGS = "I ActivityTaskManager: START u0 {cmp=android/.appwidget.AppWidgetConfigActivityProxy (has extras)}\n"

    def test_the_helper_twice_and_no_settings(self):
        self.assertTrue(widget.refused(self.HELPER * 2))

    def test_all_else_stays_a_fault(self):
        for log in ("", self.HELPER, self.HELPER + self.SETTINGS, self.HELPER * 2 + self.SETTINGS):
            self.assertFalse(widget.refused(log))


class DeveloperOption(unittest.TestCase):
    """The option is tapped only where a finger can reach it, and the settings are always closed."""
    LOW, GOOD = [170, 2150, 1000, 2210], [170, 1350, 1000, 1410]

    def device(self, *boxes):
        device = mock.Mock()
        device.shell.return_value = "Physical size: 1080x2280"
        device.find.side_effect = boxes
        return device

    def test_an_option_under_the_buttons_is_scrolled_up(self):
        device = self.device(None, self.LOW, self.GOOD)
        self.assertEqual(self.GOOD, start.find_option(device, "one"))
        self.assertEqual(2, sum("swipe" in str(call) for call in device.shell.call_args_list))

    def test_the_settings_are_closed_when_nothing_changes(self):
        for answers, error in (((False,), Skip), ((True, False), Fail)):
            device = self.device()
            device.api = 30
            device.kept.return_value = contextlib.nullcontext()
            device.wait.side_effect = answers
            with mock.patch.object(start, "find_option", return_value=self.GOOD), self.assertRaises(error):
                with start.no_kept_activities(device):
                    pass
            self.assertEqual("am force-stop com.android.settings", device.shell.call_args_list[-1].args[0])


class Stopped(unittest.TestCase):
    """The app is stopped only when Android says it two times."""
    def stopped(self, *answers):
        one = object.__new__(App)
        one.device = mock.Mock()
        one.device.shell.side_effect = answers
        with mock.patch("time.sleep"):
            return one.is_stopped()

    def test_two_empty_answers(self):
        self.assertTrue(self.stopped("end", "end"))

    def test_one_empty_answer_or_none_is_not_enough(self):
        for answers in (("end", "5522\nend"), ("5522\nend",), ("",), ("end", "")):
            self.assertFalse(self.stopped(*answers))


class NewHourAfterTheUnlock(unittest.TestCase):
    """The new hour counts, not the light of the screen. An hour that comes late is still late."""
    OLD, NEW = [bytes([255, 100, 255, 255])], [bytes([255, 255, 100, 255])]

    def test_the_light_of_the_screen_is_not_a_new_hour(self):
        dark, lighter = [bytes([80, 80, 30, 80])], [bytes([251, 251, 98, 251])]
        self.assertEqual(1.4, widget.new_hour_at([(0.6, dark), (1.4, lighter), (2.0, self.NEW), (7.4, lighter), (8.4, self.NEW)], self.OLD))

    def test_the_pictures_have_the_time_of_the_phone(self):
        size = (2).to_bytes(4, "little") + (1).to_bytes(4, "little") + bytes(8)
        device, taking = mock.Mock(), mock.Mock()
        taking.communicate.return_value = ("\r\n".join(f"{n} 10{n}.5 10{n}.9" for n in range(6)).encode(), None)
        device.run.side_effect = [mock.Mock(stdout=size + bytes(range(8))) for _ in range(5)] + [mock.Mock(stdout=size + b"12")]  # the last one is not whole
        shots = widget.end_pictures(device, taking, [1, 0, 2, 1], 100.0)
        self.assertEqual([(n + 0.5, round(n + 0.9, 1), [bytes([4, 5, 6, 7])]) for n in range(5)], [(began, round(ended, 1), rows) for began, ended, rows in shots])

    def test_no_pictures_are_a_fail(self):
        taking = mock.Mock()
        taking.communicate.return_value = (b"screencap: not found", None)
        with self.assertRaises(Fail):
            widget.end_pictures(mock.Mock(), taking, [1, 0, 2, 1], 100.0)

    def test_a_late_hour_is_late(self):
        self.assertEqual(6.2, widget.new_hour_at([(1.0, self.OLD), (5.9, self.OLD), (6.2, self.NEW), (8.8, self.NEW)], self.OLD))

    def test_the_old_hour_in_another_light_is_the_old_hour(self):
        self.assertIsNone(widget.new_hour_at([(1.0, self.OLD), (8.8, [bytes([251, 98, 251, 251])])], self.OLD))

    def test_a_short_look_at_the_new_hour_does_not_count(self):
        self.assertEqual(5.0, widget.new_hour_at([(1.0, self.NEW), (3.0, self.OLD), (5.0, self.NEW)], self.OLD))


class WakeLocks(unittest.TestCase):
    HEAD, END = "mWakeLockSummary=0x1\n\nWake Locks: size=2\n", "\n\nSuspend Blockers: size=4\n  bg.znestorov.sofbus24.main\n"
    OTHER = "  PARTIAL_WAKE_LOCK 'other' ACQ=-1s (uid=10009 pid=5)"

    def held(self, *lines):
        return len(widget.held_locks(self.HEAD + "\n".join(lines) + self.END, "bg.znestorov.sofbus24.main", "10230"))

    def test_locks(self):
        self.assertEqual(self.held(self.OTHER), 0)
        self.assertEqual(self.held(self.OTHER, "  PARTIAL_WAKE_LOCK 'x' ACQ=-1s (uid=10230 pid=7)"), 1)
        self.assertEqual(self.held("  PARTIAL_WAKE_LOCK '*alarm*' ACQ=-1s (uid=1000 pid=7 ws=WorkSource{10230 bg.other})"), 1)
        self.assertEqual(self.held("  PARTIAL_WAKE_LOCK 'x' ACQ=-1s (uid=102301 pid=7)"), 0)
        self.assertEqual(widget.held_locks("Wake Locks: size=0\n\nSuspend", "bg.a", "1"), [])
        with self.assertRaises(widget.Fail):
            widget.held_locks("", "bg.a", "1")


class WhatTheUserSees(unittest.TestCase):
    """The rule of the unlock: at the limit the widget has the new hour, or Android does not show it yet. It has to come back in 5 seconds."""
    @staticmethod
    def pixels(text=None, light=255):
        """A field of 20 x 10 pixels. "text" is the column of a dark line of 6 pixels."""
        return [b"".join(bytes([20 if x == text and 2 <= y < 8 else light] * 3 + [255]) for x in range(20)) for y in range(10)]

    def judge(self, *shots):
        return widget.judge_unlock(shots, self.OLD)

    def setUp(self):
        self.OLD, self.NEW, self.EMPTY, self.BLACK = self.pixels(5), self.pixels(9), self.pixels(), self.pixels(light=0)
        self.WALL = [b"".join(bytes([(x * 12) % 256, (y * 25) % 256, 200, 255]) for x in range(20)) for y in range(10)]

    def test_the_new_hour_in_time(self):
        self.assertEqual((0.6, 1.4, ""), self.judge((0.6, self.OLD), (1.4, self.NEW), (8.8, self.NEW)))

    def test_android_shows_the_home_screen_late(self):
        self.assertEqual((2.7, 2.7, ""), self.judge((0.6, self.BLACK), (2.4, self.WALL), (2.7, self.NEW), (8.8, self.NEW)))

    def test_a_late_hour_is_wrong(self):
        self.assertIn("until 4.3", self.judge((0.6, self.BLACK), (2.0, self.OLD), (4.1, self.OLD), (4.3, self.NEW), (8.8, self.NEW))[2])
        self.assertIn("until 2.6", self.judge((2.4, self.OLD), (2.6, self.NEW), (8.8, self.NEW))[2])  # nobody knows when it came, so it is late
        self.assertIn("until 3.2", self.judge((2.4, self.BLACK), (3.0, self.OLD), (3.2, self.NEW), (8.8, self.NEW))[2])  # the time does not start again

        self.assertIn("until 3.4", self.judge((3.0, self.OLD), (3.2, self.BLACK), (3.4, self.NEW), (8.8, self.NEW))[2])  # it was there after the limit

    def test_a_late_hour_that_can_be_in_time_is_a_fail_with_this_reason(self):
        self.assertIn("between 1.94 and 2.65", self.judge((1.94, self.OLD), (2.65, self.NEW), (8.8, self.NEW))[2])
        self.assertNotIn("between", self.judge((2.6, self.OLD), (2.9, self.NEW), (8.8, self.NEW))[2])

    def test_the_old_hour_stays(self):
        self.assertIn("old hour", self.judge((0.6, self.BLACK), (2.0, self.OLD), (8.8, self.OLD))[2])

    def test_an_empty_widget_is_wrong(self):
        self.assertIn("no hour", self.judge((0.6, self.BLACK), (2.0, self.EMPTY), (8.8, self.EMPTY))[2])
        self.assertIn("no hour", self.judge((0.6, self.BLACK), (8.8, self.pixels(15)))[2] + self.judge((0.6, self.EMPTY), (8.8, self.pixels(15)))[2])  # only the arrow
        self.assertIn("until 3.4", self.judge((0.6, self.BLACK), (2.7, self.EMPTY), (3.4, self.NEW), (8.8, self.NEW))[2])

    def test_a_dark_widget_is_there(self):
        self.assertIn("until 3.0", self.judge((0.6, self.BLACK), (2.7, self.pixels(5, light=80)), (3.0, self.NEW), (8.8, self.NEW))[2])

    def test_a_widget_that_does_not_come_back_is_wrong(self):
        self.assertIn("5 seconds", self.judge((0.6, self.BLACK), (8.8, self.WALL))[2])
        self.assertIn("5 seconds", self.judge((0.6, self.BLACK), (5.2, self.NEW), (8.8, self.NEW))[2])
        self.assertIn("at the end", self.judge((1.0, self.NEW), (3.0, self.WALL), (8.8, self.WALL))[2])


class PictureOfTheScreen(unittest.TestCase):
    """Android can give nothing or a part of a picture. The check then takes another one, and does not judge what it does not have."""
    WHOLE = (2).to_bytes(4, "little") + (1).to_bytes(4, "little") + bytes(4) + b"abcdefgh"

    def take(self, *answers):
        device = mock.Mock()
        device.run.side_effect = [mock.Mock(stdout=raw) for raw in answers]
        return widget.picture(device)([0, 0, 2, 1])

    def test_it_takes_another_one(self):
        self.assertEqual([b"abcdefgh"], self.take(self.WHOLE))
        self.assertEqual([b"abcdefgh"], self.take(b"", self.WHOLE[:-3], self.WHOLE))

    def test_it_stops_after_three(self):
        with self.assertRaises(widget.Fail):
            self.take(b"", b"", b"", self.WHOLE)


class HowSlowIsTheMachine(unittest.TestCase):
    """A late hour on a slow machine is not the same as one on a fast machine, so the report says how long the screen stood still."""
    def test_the_drawings_and_the_start_of_the_home_screen(self):
        name = "D AppWidgetServiceImpl: Trying to notify widget update for package"
        log = "\n".join([
            f"  999.500   645  1045 {name} {widget.PACKAGE} with widget id: 5", f"  1002.720   645  1045 {name} {widget.PACKAGE} with widget id: 5",
            f"  1002.800   645  1045 {name} android with widget id: 5", f"  1002.900   645  1045 {name} {widget.PACKAGE}.other with widget id: 5",
            "  1003.050  1396  1396 I wm_on_start_called: [1,com.google.android.apps.nexuslauncher.NexusLauncherActivity,handleStartActivity,1]",
            "  1003.060  1396  1396 I wm_on_resume_called: [1,com.google.android.apps.nexuslauncher.NexusLauncherActivity,RESUME_ACTIVITY,0]",
            "  1003.070  1396  1396 I wm_on_start_called: [1,com.example.OtherActivity,handleStartActivity,1]",
            f"  1007.750   645  1045 {name} {widget.PACKAGE} with widget id: 5", f"  1012.750   645  1045 {name} {widget.PACKAGE} with widget id: 5"])
        self.assertEqual(([0.72, 5.75], [1.05]), widget.drawings_and_home(log, 1002))
        self.assertEqual(([], []), widget.drawings_and_home("", 1002))

    def test_no_check_hides_a_function_that_it_calls(self):
        """A variable with the name of a function of the same file breaks the check only when it runs on the emulator."""
        hidden = []
        for file in sorted(Path(widget.__file__).parent.glob("*.py")):
            tree = ast.parse(file.read_text())
            functions = {node.name for node in tree.body if isinstance(node, ast.FunctionDef)}
            for check in (node for node in tree.body if isinstance(node, ast.FunctionDef)):
                own = {name for node in ast.walk(check) if isinstance(node, ast.FunctionDef) for name in [node.name] if node is not check}
                names = [node for node in ast.walk(check) if isinstance(node, ast.Name)]
                set_here = {node.id for node in names if isinstance(node.ctx, ast.Store)}
                called = {node.func.id for node in ast.walk(check) if isinstance(node, ast.Call) and isinstance(node.func, ast.Name)}
                hidden += [f"{file.name}: {check.name} hides {name}" for name in set_here & called & functions - own]
        self.assertEqual([], hidden)

    def test_the_older_picture_of_the_home_screen(self):
        times = {"request": -0.5, "answer": 0.6, "file": 0.74, "drawings": [0.05, 0.08, 0.72, 5.75, 5.79], "home": [1.05]}
        pictures = [(0.43, "other"), (1.47, "old"), (5.66, "old"), (6.05, "new"), (8.62, "new")]

        def missing(shots=pictures, **changed):
            return widget.not_proved({**times, **changed}, shots)
        self.assertEqual([], missing())
        self.assertEqual([], missing(home=[0.72]))
        self.assertEqual(["a request within 1 second"], missing(request=1.1))
        self.assertEqual([], missing(file=1.72))
        for file in (1.73, 0.39, None):
            self.assertEqual(["the new file at most 1 second after the drawing"], missing(file=file))
        self.assertEqual(["the answer of the site is there before the drawing"], missing(answer=0.73))
        for home in ([], [0.7], [6]):
            self.assertEqual(["the drawing is there before the home screen starts"], missing(home=home))
        for drawings in ([0.05, 0.72], [0.72, 3, 5.75], [0.72, 9], []):
            self.assertEqual(["a drawing, and the next one about 5 seconds later"], missing(drawings=drawings))
        self.assertEqual(["the old hour after both"], missing([(1.0, "old"), (1.47, "other"), (6.05, "new")]))
        for last in ("old", "other"):
            self.assertEqual(["the new hour in every picture after the second drawing"], missing([*pictures, (9, last)]))
            self.assertEqual(["the new hour in every picture after the second drawing"], missing([*pictures[:3], (6.0, last), *pictures[3:]]))
        self.assertEqual(["the new hour in every picture after the second drawing"], missing(pictures[:3]))

    def test_only_the_time_after_the_unlock_counts(self):
        log = ("  1798663489.135 2122 2415 I OpenGLRenderer: Davey! duration=9000ms; Flags=1\n  1798663500.500  2122  2415 I OpenGLRenderer: Davey! duration=1396ms; Flags=1\n"
               "  1798663501.100  900  950 I HWUI    : Davey! duration=800ms; Flags=0\n  1798663599.100  900  950 I HWUI    : Davey! duration=7000ms; Flags=0\n")
        self.assertEqual(1.4, widget.longest_stop(log, 1798663500.0))

    def test_no_stop(self):
        self.assertEqual(0, widget.longest_stop("", 1798663500.0))


class NothingFromAdb(unittest.TestCase):
    """adb can give nothing back. A command that only reads is asked again, a command that changes something is not."""
    def ask(self, command, *answers):
        phone = Device.__new__(Device)
        with mock.patch.object(phone, "run", side_effect=[mock.Mock(stdout=said, stderr=b"") for said in answers]) as run:
            return phone.shell(command), run.call_count

    def test_a_reading_is_asked_again(self):
        self.assertEqual(("12.5 40.1", 2), self.ask("cat /proc/uptime", b"", b"12.5 40.1\n", b"no"))
        self.assertEqual(("", 3), self.ask("wm density", b"", b"", b"", b"no"))

    def test_a_change_is_done_once(self):
        for command in ("input tap 5 5", "wm density 480", "settings put system font_scale 1.0; sleep 2", "dumpsys battery unplug"):
            self.assertEqual(("", 1), self.ask(command, b"", b"no"))


class HourThatMoves(unittest.TestCase):
    """While the widget slides into its place the check reads its hour. Only a clear new hour counts: close to both hours, or cut, is not the new one."""
    FORMS = {"0": "0E 11 13 15 19 11 0E", "1": "04 0C 04 04 04 04 0E", "2": "0E 11 01 02 04 08 1F", "3": "1F 02 04 02 01 11 0E", "7": "1F 01 02 04 08 08 08",
             "8": "0E 11 11 0E 11 11 0E", "9": "0E 11 11 0F 01 02 0C", "o": "0E 11 10 17 13 11 0E"}  # o is the arrow

    def draw(self, hour, dark=False, left=8.0, top=12.0, size=3.0, light=1.0, height=52):
        """The hour in dots of this size, on a field of one colour. A pixel at the edge of a dot has a part of its colour."""
        field, text = (32, 205) if dark else (255, 85)
        dots = set()
        for place, sign in enumerate(hour.replace(":", "") + "o"):
            begin = place * 6 + (2 if place > 1 else 0) + (3 if place > 3 else 0)
            dots |= {(begin + x, y) for y, line in enumerate(self.FORMS[sign].split()) for x in range(5) if int(line, 16) >> (4 - x) & 1}
        dots |= {(12, 2), (12, 4)}  # the two dots between the hour and the minutes
        rows = []
        for y in range(height):
            row = b""
            for x in range(124):
                part = sum(((x + a - left) // size, (y + b - top) // size) in dots for a in (0.17, 0.5, 0.83) for b in (0.17, 0.5, 0.83)) / 9
                row += bytes([int((field + (text - field) * part) * light)] * 3 + [255])
            rows.append(row)
        return rows

    def test_the_new_hour_is_read_and_the_old_one_is_not(self):
        for old, new in (("23:01", "23:07"), ("23:07", "23:01"), ("20:09", "20:00"), ("20:00", "20:09"), ("23:09", "23:10")):
            for dark in (False, True):
                was, now = self.draw(old, dark), self.draw(new, dark)
                for moved in ({"left": 5.4, "top": 17.3}, {"size": 2.9, "top": 8.6}, {"size": 3.2, "left": 3.5}, {"light": 0.7}):
                    with self.subTest(old=old, new=new, dark=dark, **moved):
                        self.assertTrue(widget.reads_new(self.draw(new, dark, **moved), was, now))
                        self.assertFalse(widget.reads_new(self.draw(old, dark, **moved), was, now))

    def test_close_to_both_is_not_the_new_hour(self):
        old, new = self.draw("23:08"), self.draw("23:03")
        self.assertFalse(widget.reads_new(self.draw("23:08", left=5.4, size=2.7), old, new))
        # Old to new is 0.3, the picture is near enough to the new hour with 0.2, but to the old one it is only 0.25
        with mock.patch.object(widget, "far", side_effect=[0.3] * 4 + [0.2] * 4 + [0.2, 0.25] * 4):
            self.assertFalse(widget.reads_new(self.draw("23:03", left=5.4), old, new))

    def test_another_hour_is_not_the_new_one(self):
        for other in ("23:02", "20:07"):
            self.assertFalse(widget.reads_new(self.draw(other, left=5.4), self.draw("23:01"), self.draw("23:07")))

    def test_no_whole_hour(self):
        old, new = self.draw("23:01"), self.draw("23:07")
        for rows in (self.draw("23:07", top=36), self.draw("23:07", left=-9), [bytes([255] * 4) * 124] * 52, [bytes([0, 0, 0, 255]) * 124] * 52):
            self.assertFalse(widget.reads_new(rows, old, new))

    def test_the_rule_with_a_moving_widget(self):
        old, new, black = self.draw("23:01"), self.draw("23:07"), [bytes([0, 0, 0, 255]) * 124] * 52
        slides = {hour: self.draw(hour, left=5.4, top=17.3) for hour in ("23:01", "23:07")}
        self.assertEqual((2.0, 2.0, ""), widget.judge_unlock([(0.6, black), (2.0, slides["23:07"]), (3.0, new), (8.8, new)], old))
        self.assertIn("until 3.4", widget.judge_unlock([(0.6, black), (2.8, slides["23:01"]), (3.4, new), (8.8, new)], old)[2])


class OtherThings(unittest.TestCase):
    """What a failed try left on the home screen is removed, and nothing else."""
    def removed(self, before, after, **more):
        with mock.patch.object(widget, "things", return_value=after), mock.patch.object(widget, "pull_away", **more) as pull, \
                contextlib.redirect_stdout(io.StringIO()) as said:
            widget.take_away_others(mock.Mock(), before)
        return [one.args[1]() for one in pull.call_args_list], said.getvalue()

    def test_only_the_new_thing_is_removed(self):
        chrome, weather, text = ("Chrome", [600, 1800, 700, 1900]), ("Weather", [50, 1500, 1000, 1700]), ("12 °C", [300, 1550, 700, 1600])
        self.assertEqual([weather[1]], self.removed([chrome], [chrome, weather, text])[0])
        self.assertEqual([], self.removed([chrome], [chrome])[0])

    def test_a_thing_that_android_moved_stays(self):
        self.assertEqual([], self.removed([("Chrome", [600, 1800, 700, 1900])], [("Chrome", [600, 900, 700, 1000])])[0])

    def test_our_own_widget_is_not_another_thing(self):
        def node(name, *box):
            return {"id": "", "text": name, "name": "", "class": "View", "clickable": True, "box": list(box)}
        screen = [node("Sofbus 24", 239, 1030, 1042, 1344), node("4", 300, 1100, 400, 1200), node("Weather", 239, 1400, 1042, 1600), node("", 0, 0, 1080, 2280)]
        with mock.patch.object(widget, "to_home"), mock.patch.object(widget, "nodes", return_value=screen), \
                mock.patch.object(widget, "all_views", return_value=[[{"box": [250, 1040, 1030, 1334]}]]):
            self.assertEqual([("Weather", [239, 1400, 1042, 1600])], widget.things(mock.Mock()))

    def test_a_thing_that_stays_is_named(self):
        self.assertIn("stays on the home screen", self.removed([], [("Music", [1, 2, 300, 400])], side_effect=Fail("Remove", "no"))[1])


class SideOfThePull(unittest.TestCase):
    """The side of the frame with free place next to it is pulled."""
    def test_a_widget_at_the_left_end_is_pulled_to_the_right(self):
        self.assertFalse(widget.gets_wider_to_the_left([45, 813, 622, 1115], 1193, 1080, 308))  # Android 8

    def test_a_widget_at_the_right_end_is_pulled_to_the_left(self):
        self.assertTrue(widget.gets_wider_to_the_left([252, 813, 1036, 1461], 1058, 1080, 274))


class StillList(unittest.TestCase):
    """The widget is taken from the list only when the list stands still."""
    def looks(self, *places):
        preview, left = [places[0]], list(places[1:])

        def is_found():
            preview[:] = [left.pop(0)] if left else []
            return preview

        def wait(condition, limit):
            while left:
                if condition():
                    return True
            return False
        device = mock.Mock()
        device.wait = wait
        widget.wait_still(device, is_found, preview)
        return preview[0], len(left)

    def test_it_waits_for_the_same_place_two_times(self):
        self.assertEqual((500, 1), self.looks(900, 700, 500, 500, 1))

    def test_a_list_that_never_stands_still_is_a_fail(self):
        with self.assertRaises(Fail):
            self.looks(900, 700, 500, 300)


class RemoveTheWidget(unittest.TestCase):
    """The word "Remove" can stay away once. After three tries it is a fail."""
    def removed(self, *found):
        app = mock.Mock()
        app.device.api, app.device.find.side_effect = 34, found
        with mock.patch.object(widget, "to_home"), mock.patch("time.sleep"), contextlib.redirect_stdout(io.StringIO()) as said, \
                mock.patch.object(widget, "views", return_value=[{"box": [0, 600, 1000, 1200]}]):
            widget.remove(app)
        return said.getvalue().count("NOTE")

    def test_a_second_try_is_named(self):
        self.assertEqual(0, self.removed([400, 100, 600, 160]))
        self.assertEqual(1, self.removed(None, [400, 100, 600, 160]))

    def test_three_misses_are_a_fail(self):
        with self.assertRaises(Fail):
            self.removed(None, None, None)


class OnlyAnEmulator(unittest.TestCase):
    """The checks delete the data of the app, so a real phone is refused. One empty answer of adb is not a real phone."""
    def made(self, *answers):
        """answers: what adb says each time it is asked for the mark of an emulator. The last one stays."""
        left = list(answers)

        def shell(device, command):
            if "qemu" in command:
                return left.pop(0) if len(left) > 1 else left[0]
            return "1" if "boot_completed" in command else "24"
        clock = iter(range(0, 10000, 2))
        with mock.patch.object(Device, "shell", shell), mock.patch("device.find_adb"), mock.patch("time.sleep"), mock.patch("time.time", lambda: next(clock)):
            return Device("emulator-5570", None).api

    def test_an_empty_answer_is_asked_again(self):
        self.assertEqual(24, self.made("1"))
        self.assertEqual(24, self.made("", "", "", "1"))

    def test_a_real_phone_is_refused(self):
        for said in ("", "0", "error: 1"):
            with self.assertRaises(SystemExit) as refused:
                self.made(said)
            self.assertIn("is not an emulator", str(refused.exception))


class TheDarkThemeOfAndroid(unittest.TestCase):
    """Android 10 refuses the command of the shell and says nothing, so the phone stays light and a check of the dark theme sees nothing."""
    def switched(self, api, refuses=lambda command: False):
        """The theme of the phone after set_night("yes")."""
        device = object.__new__(Device)
        device.api, phone = api, {"night": "no"}

        def shell(command):
            word = re.fullmatch(r"(?:su 0 )?cmd uimode night ?(\w*)", command)[1]
            if word and not refuses(command):
                phone["night"] = word
            return f"Night mode: {phone['night']}"
        device.shell = shell
        device.set_night("yes")
        return phone["night"]

    def test_android_10_needs_root(self):
        self.assertEqual("yes", self.switched(29, lambda command: not command.startswith("su 0 ")))
        self.assertEqual("yes", self.switched(36))

    def test_a_phone_that_stays_light_is_a_fail(self):
        with self.assertRaises(Fail):
            self.switched(36, lambda command: True)


class AScreenThatShowsNothing(unittest.TestCase):
    """Android can say that the app is in front, and hide it. The red check has to say so, and to keep the state of the windows."""
    def device(self, folder, *points):
        """A phone of 100 x 200 points. points: the colour of the whole screen each time it is looked at, None is a screen with two colours."""
        device, left = object.__new__(Device), list(points)
        device.out = Path(folder)
        device.shell = lambda command: "Physical size: 100x200" if command == "wm size" else f"the answer of {command}"

        def run(*words):
            if words[-1] != "screencap":
                return mock.Mock(stdout=b"bytes")
            point = left.pop(0) if len(left) > 1 else left[0]
            picture = bytes(point) * 20000 if point else (bytes(4) * 50 + bytes([255] * 4) * 50) * 200
            return mock.Mock(stdout=(100).to_bytes(4, "little") + (200).to_bytes(4, "little") + bytes(8) + picture)
        device.run = run
        return device

    def test_one_colour(self):
        self.assertEqual("the screen has one colour, (0, 0, 0, 0), the picture is transparent", self.device(".", (0, 0, 0, 0)).one_colour())
        self.assertEqual("the screen has one colour, (255, 255, 255, 255)", self.device(".", (255, 255, 255, 255)).one_colour())
        self.assertEqual("", self.device(".", None).one_colour())

    def kept(self, status, *points):
        """What is said, and the files."""
        with tempfile.TemporaryDirectory() as folder, mock.patch("time.sleep"):
            said = run_part.keep(self.device(folder, *points), "a-check", 1, status)
            return said, sorted(file.name for file in Path(folder).iterdir())

    def test_a_red_check_keeps_the_windows(self):
        said, files = self.kept("FAIL", (0, 0, 0, 0), None)
        self.assertEqual("the screen has one colour, (0, 0, 0, 0), the picture is transparent, 5 s later it shows something", said)
        self.assertEqual([f"a-check-1{end}" for end in ("-events.txt", "-input.txt", "-later.png", "-surfaces.txt", "-window.txt", ".png")], files)

    def test_a_drawn_screen_and_a_skip_say_nothing(self):
        for status, point in (("FAIL", None), ("SKIP", (0, 0, 0, 0))):
            self.assertEqual(("", ["a-check-1-events.txt", "a-check-1.png"]), self.kept(status, point))


class FileOfTheApp(unittest.TestCase):
    """adb can give nothing for a file of the app that is there."""
    def app(self):
        app = object.__new__(App)
        app.device = mock.Mock()
        app.device.wait = lambda condition, limit: any(condition() for _ in range(3))
        return app

    def read(self, *answers):
        """Return the bytes, how often the phone was asked, and what was named."""
        device = object.__new__(Device)
        device.run = mock.Mock(side_effect=[mock.Mock(stdout=one) for one in answers])
        with mock.patch("time.sleep"), contextlib.redirect_stdout(io.StringIO()) as said:
            data = device.file("a.db")
        return data, device.run.call_count, said.getvalue()

    def answer(self, data, came=None, after=None):
        """data: the file on the phone. came: the part that adb gives. after: the file after the reading."""
        first, last = (f"{hashlib.md5(one).hexdigest()} {len(one)}\n".encode() for one in (data, data if after is None else after))
        return first + (data if came is None else came) + last

    def test_a_whole_file_is_read_once(self):
        for data in (b"data", b"", b"\n", b"a line\n", bytes(range(256)) * 9):
            self.assertEqual((data, 1, ""), self.read(self.answer(data)))
        self.assertEqual((b"", 1, ""), self.read(b" \n \n"))  # no such file

    def test_a_cut_answer_is_asked_again_and_named(self):
        whole = self.answer(b"data" * 9)
        for bad in (b"", whole[:20], whole[:50], whole[:-1], whole[:-30], self.answer(b"data" * 9, b"data"), self.answer(b"data" * 9, b"data" * 8 + b"dada")):
            data, asked, said = self.read(bad, whole)
            self.assertEqual((b"data" * 9, 2, 1), (data, asked, said.count("NOTE")))

    def test_a_file_that_changes_is_read_again(self):
        data, asked, said = self.read(self.answer(b"old", b"old", b"newer"), self.answer(b"newer"))
        self.assertEqual((b"newer", 2), (data, asked))
        self.assertIn("3 and", said)

    def test_lost_bytes_are_read_up_to_five_times(self):
        lost, whole = self.answer(b"data", b"da"), self.answer(b"data")
        self.assertEqual((b"data", 5), self.read(*[lost] * 4, whole)[:2])
        with self.assertRaises(Fail) as said:
            self.read(*[lost] * 5, whole)
        self.assertIn("2 bytes came", str(said.exception))

    def test_every_other_bad_answer_is_a_fail_after_three(self):
        """The application writes the file all the time, or the phone does not say its sum."""
        for bad in (self.answer(b"old", b"old", b"newer"), b"", self.answer(b"data")[:-9], b" \nsome data \n"):
            self.assertEqual(3, self.read(bad, bad, self.answer(b"data"))[1])
            with self.assertRaises(Fail):
                self.read(bad, bad, bad, self.answer(b"data"))

    def test_a_wrong_database_after_the_restore_is_seen(self):
        """Also when it has the same number of stations: the hash is in the text."""
        app = mock.Mock()
        app.favourites.return_value, app.device.screen.return_value = ["a"], "Sofbus24"
        with mock.patch("time.sleep"):
            for now, good in (((2808, "a1"), True), ((2808, "b2"), False), ((0, "unreadable"), False)):
                app.stations.side_effect = [now]  # it is read only once
                same, expected, actual = checks.restored(app, "file", ["a"], (2808, "a1"))
                self.assertEqual((good, good), (same, expected == actual))

    def test_no_stations_are_never_a_base(self):
        app = self.app()
        app.stations = mock.Mock(side_effect=[(0, "unreadable"), (2808, "a")])
        self.assertEqual((2808, "a"), app.full_stations())
        app.stations = mock.Mock(return_value=(0, "unreadable"))
        with self.assertRaises(Fail) as said:
            app.full_stations()
        self.assertIn("unreadable", str(said.exception))


class PinAgain(unittest.TestCase):
    """Android can close the page for the PIN while it is typed. The phone stays locked then, so the PIN is typed again."""
    def unlocked(self, unlock, *locked):
        """locked: what the phone says each time it is asked. Return the answer, how often the PIN was typed, and how often this was named."""
        device = mock.Mock()
        times = iter(["100.5", "200.5", "300.5"])
        device.shell.side_effect = lambda command: next(times) if "input text" in command else ""
        device.api = 37
        device.wait = lambda condition, limit: condition()
        with mock.patch.object(widget, "is_locked", side_effect=locked), contextlib.redirect_stdout(io.StringIO()) as said:
            answer = unlock(device)
        done = ["pin" if "input text" in one[0][0] else "back" if "KEYCODE_BACK" in one[0][0] else "?" for one in device.shell.call_args_list]
        self.assertEqual((["pin", "back"] * 3)[:len(done)], done)  # the page for the PIN is closed before the next try
        return answer, done.count("pin"), said.getvalue().count("NOTE")

    def test_the_time_is_the_one_of_the_real_unlock(self):
        self.assertEqual((100.5, 1, 0), self.unlocked(widget.unlock_time, False))
        self.assertEqual((300.5, 3, 2), self.unlocked(widget.unlock_time, True, True, False))

    def test_a_phone_that_stays_locked_is_a_skip(self):
        with self.assertRaises(Skip):
            self.unlocked(widget.unlock_time, True, True, True)

    def test_the_unlock_without_a_time(self):
        self.assertEqual((None, 0, 0), self.unlocked(widget.unlock_screen, False))
        self.assertEqual((None, 2, 1), self.unlocked(widget.unlock_screen, True, True, True, False))
        self.assertEqual((None, 3, 3), self.unlocked(widget.unlock_screen, *[True] * 6))


class EmptyList(unittest.TestCase):
    """The list of the widgets on Android 17 can be empty soon after the start of the phone."""
    NAME = "ProviderId{uid:10229, app:10229, cmp:ComponentInfo{bg.znestorov.sofbus24.main/bg.znestorov.sofbus24.widget.ArrivalsWidget}, profile:UserHandle{0}}"
    PROVIDER = f"Providers:\n  [0] provider {NAME}\n \nWidgets:\n  [0] id=4\n"

    def opened(self, *rows):
        """rows: the row of the application each time the list is open. Return the row, how often the list was opened, and how often this was named."""
        app = mock.MagicMock()
        app.device.shell.return_value = self.PROVIDER
        app.device.find.side_effect, app.device.views.return_value = rows, [{"text": "No widgets or shortcuts found"}]
        with mock.patch.object(widget, "launcher_menu") as menu, mock.patch.object(widget, "search_list"), mock.patch.object(widget, "to_home"), \
                contextlib.redirect_stdout(io.StringIO()) as said:
            row = widget.open_found(app)
        return row, menu.call_count, said.getvalue().count("NOTE")

    def test_the_list_is_opened_again_and_named(self):
        self.assertEqual(([1, 2, 3, 4], 1, 0), self.opened([1, 2, 3, 4], None))
        self.assertEqual(([1, 2, 3, 4], 2, 1), self.opened(None, [1, 2, 3, 4]))

    def test_it_says_if_android_knows_the_widget(self):
        self.assertTrue(widget.knows_widget(self.PROVIDER))
        self.assertFalse(widget.knows_widget(f"Providers:\n  [0] provider ProviderId{{cmp:other/.A}}\n \nWidgets:\n  [0] id=4\n    provider {self.NAME}\n"))
        self.assertFalse(widget.knows_widget(""))

    def test_a_missing_widget_is_a_fail(self):
        with self.assertRaises(Fail):
            self.opened(None, None, None, [1, 2, 3, 4])


class DeveloperOption(unittest.TestCase):
    """The search for "Don't keep activities" in the settings of Android, and the settings after it."""
    NAME = "Don't keep activities"

    def phone(self, *pages, first=0, rows=True):
        """pages: the box of the option on each page of the list, or None. A swipe goes one page down or up. Return the phone and its place."""
        place = [first]

        def shell(command):
            if command.startswith("input swipe"):
                down = int(command.split()[3]) > int(command.split()[5])
                place[0] = min(len(pages) - 1, place[0] + 1) if down else max(0, place[0] - 1)
            return "Physical size: 1080x2280" if command == "wm size" else ""

        def views():
            box = pages[place[0]]
            return [{"text": f"row {place[0]}", "box": [0, 300, 1080, 400]}] * rows + ([{"text": self.NAME, "box": box}] if box else [])
        device = mock.Mock(api=30)
        device.shell.side_effect, device.views.side_effect = shell, views
        device.find.side_effect = lambda text, limit: pages[place[0]]
        device.box.side_effect = Fail("it is there", "it is not")
        return device, place

    def found(self, *pages, **more):
        """Return the box that is tapped, and how often a box without a size was named."""
        with contextlib.redirect_stdout(io.StringIO()) as said:
            box = start.find_option(self.phone(*pages, **more)[0], "Don.t keep activities")
        return box, said.getvalue().count("NOTE")

    def test_a_row_that_is_not_visible_yet_is_never_tapped(self):
        self.assertEqual(([70, 900, 600, 960], 1), self.found(None, [0, 0, 0, 0], [70, 900, 600, 960]))
        self.assertEqual(([70, 900, 600, 960], 1), self.found([70, 2300, 600, 2148], [70, 900, 600, 960]))

    def test_a_row_under_the_buttons_or_under_the_title_is_never_tapped(self):
        self.assertEqual(([70, 900, 600, 960], 0), self.found([70, 2060, 600, 2140], [70, 900, 600, 960]))
        self.assertEqual(([70, 900, 600, 960], 0), self.found([70, 900, 600, 960], [70, 100, 600, 160], first=1))

    def test_a_long_list_is_read_to_its_end(self):
        self.assertEqual(([70, 900, 600, 960], 0), self.found(*[None] * 40, [70, 900, 600, 960]))

    def test_an_option_above_the_first_place_is_found(self):
        self.assertEqual(([70, 900, 600, 960], 0), self.found(None, [70, 900, 600, 960], None, None, None, first=3))

    def test_an_option_that_is_not_there_is_a_fail(self):
        with self.assertRaises(Fail):
            self.found(None, None, None)
        with self.assertRaises(Fail):
            self.found(None, [0, 0, 0, 0])
        with self.assertRaises(Fail):  # adb gives no views at all
            self.found(None, None, rows=False)

    def test_the_settings_are_closed_before_the_developer_options_go_off(self):
        """When they are open at that moment, they switch off adb, and every check after this one fails."""
        for pages, error in (([None, None], Fail), ([[70, 900, 600, 960]], Skip)):
            device, done = self.phone(*pages)[0], []
            shell = device.shell.side_effect
            device.shell.side_effect = lambda command: done.append(command) or shell(command)
            device.wait.return_value = False

            @contextlib.contextmanager
            def kept(*_):
                try:
                    yield
                finally:
                    done.append("the developer options go off")
            device.kept = kept
            with self.assertRaises(error), contextlib.redirect_stdout(io.StringIO()), start.no_kept_activities(device):
                pass
            self.assertEqual(["am force-stop com.android.settings", "the developer options go off"], done[-2:])


class SearchInTheList(unittest.TestCase):
    """Android 17 can lose the text that is written in the list of the widgets."""
    def written(self, *arrives):
        """arrives: what comes in the field each time the text is written. Return the text in the field, how often it was written and how often this was named."""
        text, comes = [], list(arrives)

        def shell(command):
            if command.startswith("input text "):
                text.append(comes.pop(0))
            for _ in range(command.count("KEYCODE_DEL")):
                text[:] = ["".join(text)[:-1]]
        device = mock.Mock()
        device.wait = lambda condition, limit: condition()
        device.shell.side_effect = shell
        device.find.side_effect = lambda text=None, limit=0, written=text: [1, 2, 3, 4] if re.fullmatch(text, "".join(written)) else None
        field = {"name": "Search", "clickable": True, "box": [0, 300, 1080, 440]}
        with mock.patch.object(widget, "nodes", return_value=[field]), contextlib.redirect_stdout(io.StringIO()) as said:
            widget.search_list(device)
        self.assertEqual(1, device.tap_box.call_count)
        return "".join(text), len(arrives) - len(comes), said.getvalue().count("NOTE")

    def test_a_lost_text_is_written_again_and_named(self):
        self.assertEqual(("24", 1, 0), self.written("24", "24", "24"))
        self.assertEqual(("24", 2, 1), self.written("", "24", "24"))

    def test_a_part_of_the_text_goes_away_before_the_next_try(self):
        self.assertEqual(("24", 2, 1), self.written("4", "24", "24"))
        self.assertEqual(("24", 3, 2), self.written("2", "4", "24"))

    def test_it_ends_after_three(self):
        self.assertEqual(("", 3, 2), self.written("", "", ""))


class WholeText(unittest.TestCase):
    """Android can stop its keyboard while a text is written. Every check writes with this one step."""
    def written(self, text, *arrives):
        """arrives: what is in the field after each time. Return how often it was written, and what was named."""
        now, comes = [""], list(arrives)

        def shell(command):
            if command.startswith("input text "):
                now[0] = comes.pop(0)
            return ""
        device = object.__new__(Device)
        device.shell = mock.Mock(side_effect=shell)
        device.wait = lambda condition, limit: condition()
        device.views = lambda: [{"text": "1287", "in use": False}, {"text": now[0], "in use": True}]
        with contextlib.redirect_stdout(io.StringIO()) as said:
            device.type(text)
        return len(arrives) - len(comes), said.getvalue()

    def test_a_whole_text_is_written_once(self):
        self.assertEqual((1, ""), self.written(1287, "1287", "1287"))

    def test_a_part_is_written_again_and_named(self):
        times, said = self.written("1287", "12", "1287")
        self.assertEqual((2, 1), (times, said.count("NOTE")))
        self.assertIn("['12'] and not '1287'", said)

    def test_it_ends_after_three_and_never_fails(self):
        times, said = self.written("1287", "", "12", "12", "1287")
        self.assertEqual((3, 3), (times, said.count("NOTE")))

    def test_it_knows_what_the_shell_makes_of_a_text(self):
        for text, comes in {"My%sjob": "My job", "%s%s": "  ", "'HOME%s<to%sthe%spark>%s5'": "HOME <to the park> 5", "100%%sPARK": "100% PARK"}.items():
            self.assertEqual((1, ""), self.written(text, comes, comes))


class TextsAndPictureOfOneMoment(unittest.TestCase):
    """The widget can draw the next minute between the reading of its texts and the picture. A whole number then looks cut."""
    HUNDRED, NINETY = ("100", [2, 2, 16, 10]), ("99", [2, 2, 11, 10])

    def views(self, text, box):
        return [{"id": "minutes", "text": text, "box": box, "name": ""}]

    def screen(self, *drawn):
        """A white screen of 30 x 14 with a black rectangle in each of these places."""
        rows = [[b"\xff\xff\xff\xff"] * 30 for _ in range(14)]
        for left, top, right, bottom in drawn:
            for row in rows[top:bottom]:
                row[left:right] = [b"\0\0\0\xff"] * (right - left)
        return (30).to_bytes(4, "little") + (14).to_bytes(4, "little") + bytes(8) + b"".join(b"".join(row) for row in rows)

    def cut(self, screens, *readings, found=None):
        """Return what is cut, the number of readings and pictures, the notes, and the saved picture."""
        app = mock.Mock()
        app.device.shell.return_value = "mDisplayFrozen=false"
        app.device.run.side_effect = [mock.Mock(stdout=raw) for raw in screens]
        with tempfile.TemporaryDirectory() as folder, mock.patch.object(widget, "views", side_effect=readings) as read, \
                mock.patch.object(widget, "is_narrow", return_value=False), contextlib.redirect_stdout(io.StringIO()) as said:
            app.device.out = Path(folder)
            try:
                bad = widget.cut(app, "shot", found)
            except Fail as problem:
                bad = problem
            saved = Path(folder) / "shot.png"
            return bad, read.call_count, app.device.run.call_count, said.getvalue(), saved.read_bytes() if saved.exists() else b""

    WHOLE_HUNDRED, WHOLE_NINETY = [4, 4, 11, 8], [4, 4, 7, 8]
    BESIDE = [13, 4, 20, 8]  # the next number. It moved to the left, into the old place of "100"

    def test_a_widget_that_stays_the_same_is_looked_at_once(self):
        same = self.views(*self.NINETY)
        self.assertEqual(([], 2, 1, "", b""), self.cut([self.screen(self.WHOLE_NINETY, self.BESIDE)], same, same))
        self.assertEqual(([], 1, 1, "", b""), self.cut([self.screen(self.WHOLE_NINETY, self.BESIDE)], same, found=same))

    def test_a_minute_between_the_texts_and_the_picture_is_no_cut_text(self):
        old, new = self.views(*self.HUNDRED), self.views(*self.NINETY)
        screen = self.screen(self.WHOLE_NINETY, self.BESIDE)
        self.assertTrue(widget.touches(widget.cut_out(screen)(old[0]["box"]), "minutes"))  # so the old way was a FAIL
        bad, readings, pictures, said, saved = self.cut([screen] * 2, new, new, new, found=old)
        self.assertEqual(([], 3, 2, b""), (bad, readings, pictures, saved))
        self.assertIn("look 1 of 3, before: minutes '100' [2, 2, 16, 10]", said)
        self.assertIn("same moment at look 2 of 3", said)

    def test_only_another_place_is_a_change_too(self):
        old, new = self.views("99", [9, 2, 18, 10]), self.views(*self.NINETY)
        screen = self.screen(self.WHOLE_NINETY, self.BESIDE)
        self.assertTrue(widget.touches(widget.cut_out(screen)(old[0]["box"]), "minutes"))
        self.assertEqual([], self.cut([screen] * 2, old, new, new, new)[0])

    def test_a_text_that_is_really_cut_stays_a_problem(self):
        same = self.views(*self.NINETY)
        screen = self.screen([4, 4, 7, 14])  # it goes on below its view
        bad, _, pictures, said, saved = self.cut([screen], same, same)
        self.assertEqual((["minutes '99' [2, 2, 11, 10]"], 1, ""), (bad, pictures, said))
        self.assertTrue(saved.startswith(b"\x89PNG"))

    def test_a_text_that_is_cut_after_a_change_stays_a_problem(self):
        old, new = self.views(*self.HUNDRED), self.views(*self.NINETY)
        self.assertEqual(["minutes '99' [2, 2, 11, 10]"], self.cut([self.screen([4, 4, 7, 14])] * 2, old, new, new, new)[0])

    def test_a_widget_that_changes_each_time_is_a_fail_with_this_reason(self):
        readings = [self.views(str(number), [2, 2, 11, 10]) for number in range(20, 26)]
        bad, read, pictures, _, saved = self.cut([self.screen(self.WHOLE_NINETY)] * 3, *readings)
        self.assertIsInstance(bad, Fail)
        self.assertIn("it changed in 3 looks of 3", str(bad))
        self.assertEqual((6, 3, True), (read, pictures, saved.startswith(b"\x89PNG")))

    def test_the_saved_picture_is_the_judged_one(self):
        screen = self.screen([4, 4, 7, 14])
        same = self.views(*self.NINETY)
        saved, place, pixels = self.cut([screen], same, same)[4], 8, b""
        while place < len(saved):
            size, kind = int.from_bytes(saved[place:place + 4], "big"), saved[place + 4:place + 8]
            pixels += saved[place + 8:place + 8 + size] if kind == b"IDAT" else b""
            place += size + 12
        rows = zlib.decompress(pixels)
        self.assertEqual(screen[16:], b"".join(rows[start + 1:start + 121] for start in range(0, len(rows), 121)))



class TheSignInTheCornerOfTheWidget(unittest.TestCase):
    """The field of the refresh sign ends in the round corner of the widget. The picture behind the corner is no text that is cut."""

    def rows(self, sign, corner=(12, 9, 7, 5, 4, 3, 2, 2, 1, 1)):
        """A white field of 40 x 24. The corner has so many dark pixels in its first rows, and the sign is a black rectangle."""
        rows = [[b"\xff\xff\xff\xff"] * 40 for _ in range(24)]
        for row, behind in zip(rows, corner):
            row[40 - behind:] = [b"\x10\x10\x18\xff"] * behind
        left, top, right, bottom = sign
        for row in rows[top:bottom]:
            row[left:right] = [b"\0\0\0\xff"] * (right - left)
        return [b"".join(row) for row in rows]

    def test_a_whole_sign_beside_the_corner_is_whole(self):
        self.assertFalse(widget.touches(self.rows([20, 7, 32, 17]), "refresh"))
        self.assertFalse(widget.touches(self.rows([20, 7, 32, 17], corner=()), "refresh"))

    def test_a_sign_that_is_cut_is_found_on_each_side(self):
        for side, sign in {"right": [28, 7, 40, 17], "right, under the corner": [28, 11, 40, 17], "left": [0, 7, 12, 17], "up": [14, 0, 26, 8],
                           "down": [20, 14, 32, 24]}.items():
            self.assertTrue(widget.touches(self.rows(sign), "refresh"), side)

    def test_only_the_corner_is_filled(self):
        sign = [20, 7, 32, 17]
        self.assertEqual(self.rows(sign, corner=()), widget.fill_corner(self.rows(sign)))


class TheNewestAddress(unittest.TestCase):
    """The lists of Android also have the pages that were opened before, and in any order."""
    INTENTS = "".join(f"act=android.intent.action.VIEW cat=[x] dat={address} cmp=chrome\n" for address in
                      ("https://maps.google.com/help/terms_maps/", "https://policies.google.com/privacy", "https://www.sofiatraffic.bg"))

    def log(self, *addresses):
        return "".join(f"I ActivityTaskManager: START u0 {{act=android.intent.action.VIEW dat={address} cmp=chrome}} from uid 1\n" for address in addresses)

    def test_the_log_knows_which_one_is_new(self):
        self.assertEqual(["https://policies.google.com/privacy"], pages.newest_address(self.log("https://policies.google.com/..."), self.INTENTS))
        self.assertEqual(["https://www.sofiatraffic.bg"], pages.newest_address(self.log("https://www.sofiatraffic.bg"), self.INTENTS))
        self.assertEqual(["https://maps.google.com/help/terms_maps/"],
                         pages.newest_address(self.log("https://www.sofiatraffic.bg/...", "https://maps.google.com/help/terms_maps/"), self.INTENTS))

    def test_an_old_page_is_not_taken_for_the_new_one(self):
        self.assertEqual([], pages.newest_address("", self.INTENTS))
        self.assertEqual([], pages.newest_address(self.log("https://creativecommons.org/..."), self.INTENTS))


class TheTapOnTheWidget(unittest.TestCase):
    """What Android did after a tap on the widget while the app starts. The events are from 41 taps on Android 14."""
    TAPS = json.loads(Path(__file__).with_name("taps-android-14.json").read_text())

    def test_the_icon_came_last(self):
        taps = [tap for tap in self.TAPS if tap["kind"] == "icon last"]
        self.assertEqual(34, len(taps))
        for tap in taps:
            self.assertTrue(second.icon_last("\n".join(tap["events"])), tap)

    def test_the_home_screen_was_over_the_arrivals(self):
        taps = [tap for tap in self.TAPS if tap["kind"] == "over and shown"]
        self.assertEqual(7, len(taps))
        for tap in taps:
            events = "\n".join(tap["events"])
            self.assertFalse(second.icon_last(events), tap)
            self.assertEqual((True, True), second.came_over(events, tap["home"]), tap)

    def test_the_home_screen_closed_itself_or_is_under_the_arrivals(self):
        arrivals, home, created, shown = (line.format("bg.znestorov.sofbus24.main") for line in (
            "wm_create_activity: [0,1,20,{}/bg.znestorov.sofbus24.widget.ArrivalsWidgetStationActivity,NULL]", "wm_create_activity: [0,2,20,{}/.Sofbus24,NULL]",
            "wm_on_create_called: [2,{}.Sofbus24,performCreate,3]", "wm_on_resume_called: [2,{}.Sofbus24,RESUME_ACTIVITY,1]"))
        for events, wanted in (((arrivals, home, created), (True, False)), ((home, arrivals, shown), (False, False)), ((arrivals, home, created, shown), (True, True))):
            self.assertEqual(wanted, second.came_over("\n".join(events), "Sofbus24"))

    def test_arrivals_that_go_away_without_the_icon_are_a_fault(self):
        events = "wm_create_activity: [0,1,20,a/b.ArrivalsWidgetStationActivity,NULL]\nwm_finish_activity: [0,1,20,a/b.ArrivalsWidgetStationActivity,app-request]"
        self.assertTrue(second.asked_for(events))
        self.assertFalse(second.icon_last(events))

    ICON = "01-02 12:45:09.523   549  3019 I ActivityTaskManager: START u0 {act=android.intent.action.MAIN flg=0x10200000 cmp=a/.HomeScreenSelect} with X from uid 2000 (Y) result code=2\n"
    PAIR = ("01-02 12:45:09.{} 549 562 I ActivityTaskManager: START u0 {{act=android.intent.action.MAIN flg=0x10000000 cmp=a/.HomeScreenSelect}} from uid 10193\n"
            "01-02 12:45:09.{} 549 562 I ActivityTaskManager: START u0 {{flg=0x14000000 cmp=a/b.ArrivalsWidgetStationActivity (has extras)}} from uid 10193\n")

    def test_the_order_of_the_two_starts(self):
        self.assertAlmostEqual(0.041, second.ahead(self.ICON + self.PAIR.format("561", "564")))
        self.assertAlmostEqual(-0.123, second.ahead(self.PAIR.format("398", "400") + self.ICON))
        self.assertIsNone(second.ahead(self.ICON))

    def test_the_next_tap_comes_closer_to_the_wanted_order(self):
        later = gap = 0.2
        for _ in range(8):  # an emulator where the icon needs 0.17 s more than the tap
            gap = -0.17 - later
            later = second.next_start(later, 0, gap)
        self.assertAlmostEqual(second.AIM, -0.17 - later, 3)
        self.assertEqual([0.015, 0.03, 0.06], [round(second.next_start(0, missed, None), 3) for missed in (1, 2, 3)])

    def test_closed_screens_are_not_open(self):
        device = mock.Mock()
        device.shell.return_value = ("    * Hist  #2: ActivityRecord{1 u0 bg.znestorov.sofbus24.main/.Sofbus24 t10}\n"
                                     "    * Hist  #1: ActivityRecord{2 u0 bg.znestorov.sofbus24.main/bg.znestorov.sofbus24.widget.ArrivalsWidgetStationActivity t10 f}\n"
                                     "    * Hist #0: ActivityRecord{3 u0 bg.znestorov.sofbus24.main/.HomeScreenSelect t10}}\n")
        self.assertEqual(["Sofbus24", "HomeScreenSelect"], second.stack(device))


class TheWidgetAfterAnUnlock(unittest.TestCase):
    """One time on Android 11 the widget kept the old minutes for 10 seconds, and nothing that was saved could say why."""

    def look(self, shown):
        """What after_unlock says when the widget shows these minutes, one look each 2 seconds and the last one again and again, and the files it leaves."""
        now, looks = [1000.0], iter(shown)
        last = [None]

        def minutes(app):
            now[0] += 2
            last[0] = next(looks, last[0])
            return [("4", last[0])]
        with tempfile.TemporaryDirectory() as place:
            out = Path(place)
            (out / "times.log").write_text("100.0 100.2\n")
            device = mock.Mock(out=out)
            device.shell.side_effect = lambda command: f"said: {command}"
            app = mock.Mock(device=device)
            app.read.return_value = b"<map>the saved arrivals</map>"
            with (mock.patch.object(widget, "minutes", minutes), mock.patch.object(widget.time, "time", lambda: now[0]),
                  mock.patch.object(widget, "loads", return_value=[0]), mock.patch.object(widget, "clock", return_value=3)):
                result = widget.after_unlock(app, mock.Mock(folder=out), 0, 8)[0]
            return result, [file.read_text() for file in out.glob("*-late-*")]

    PACKETS = """computer 100.000, phone 101.000
tcpdump: verbose output suppressed
104.100000 IP 10.0.2.16.54328 > 10.0.2.2.8300: Flags [S], seq 1, win 1, options [mss 1460], length 0
104.200000 wlan0 In  IP 10.0.2.2.8300 > 10.0.2.16.54328: Flags [S.], seq 1, ack 2, win 1, length 0
104.200100 IP 10.0.2.16.54328 > 10.0.2.2.8300: Flags [.], ack 1, win 1, length 0
104.300000 IP 10.0.2.16.54328 > 10.0.2.2.8300: Flags [P.], seq 1:185, ack 1, win 1, length 184
104.310000 IP 10.0.2.2.8300 > 10.0.2.16.54328: Flags [.], ack 185, win 1, length 0
{first} IP 10.0.2.2.8300 > 10.0.2.16.54328: Flags [P.], seq 1:199, ack 185, win 1, length 198
{last} IP 10.0.2.2.8300 > 10.0.2.16.54328: Flags [FP.], seq 199:299, ack 185, win 1, length 100

The file of the app
<string name="2">{{&quot;checkedAt&quot;:{saved},&quot;updatedAt&quot;:104000}}</string>"""

    def late(self, first, last, saved):
        parts = widget.parts_of_load(self.PACKETS.format(first=first, last=last, saved=saved), 102.0)
        return widget.late_unlock("running", parts)

    def test_late_unlock_because_of_the_network(self):
        line, is_slow = self.late("114.900000", "115.000000", 115050)
        self.assertIn("12.0 s to the new arrivals. 1.0 s before the load, 10.8 s in the network (the slowest answer 10.7 s), 0.25 s in the app", line)
        self.assertFalse(is_slow)

    def test_late_unlock_because_of_the_app(self):
        line, is_slow = self.late("104.500000", "104.600000", 115050)
        self.assertIn("10.65 s in the app: the APP is slow", line)
        self.assertTrue(is_slow)

    def test_unlock_in_time_and_one_without_packets(self):
        self.assertEqual((None, False), self.late("104.500000", "104.600000", 104650))
        self.assertIsNone(widget.parts_of_load("computer 1.0, phone 1.0\nsu: not found\n" + self.PACKETS.format(first="1.0", last="1.0", saved=9).split("\n\n")[1], 1.0))
        self.assertEqual((None, False), widget.late_unlock("running", None))

    def test_new_minutes_in_time(self):
        self.assertEqual(("fresh", []), self.look([3, 3, 8]))

    def test_late_minutes_are_not_fresh_and_say_who_was_late(self):
        result, files = self.look([3] * 7 + [8])
        self.assertIn("and not 8 at first, then 8 after", result)
        self.assertEqual(1, len(files))
        for word in ("the saved arrivals", "said: dumpsys appwidget", "said: dumpsys activity broadcasts", "said: logcat"):
            self.assertIn(word, files[0])

    def test_minutes_that_never_come(self):
        result, files = self.look([3])
        self.assertTrue(result.endswith("the same for 60 s"), result)
        self.assertEqual(1, len(files))


class TheDeveloperOptions(unittest.TestCase):
    """Android 7 and 8 show them only after 7 taps on the build number. Android 8 without the taps left adb waiting for 60 seconds."""

    def taps(self, api):
        device = mock.Mock(api=api)
        device.find.return_value = (10, 20, 30, 40)
        device.kept.return_value = mock.MagicMock()
        said = {"settings get global always_finish_activities": iter(["0", "1", "0"])}
        device.shell.side_effect = lambda command: next(said[command]) if command in said else ""
        device.wait.side_effect = lambda ready, limit: ready()
        with mock.patch.object(start, "find_option", return_value=(0, 0, 1, 1)), start.no_kept_activities(device):
            pass
        return [call.args[0] for call in device.shell.call_args_list if "input tap 20 30" in call.args[0]]

    def test_the_taps(self):
        self.assertEqual([2, 2, 0, 0], [len(self.taps(api)) for api in (24, 26, 29, 36)])


class TheProcessOfTheApp(unittest.TestCase):
    """On Android 8 pidof gave a wrong answer once, and the process lived the whole time. So the events of Android say it."""
    START = "I/am_proc_start( 1698): [0,10432,10083,bg.znestorov.sofbus24.main,activity,bg.znestorov.sofbus24.main/.HomeScreenSelect]"

    def test_a_process_that_lives(self):
        other = "I/am_proc_died( 1698): [0,5557,com.android.mtp,906,19]"
        self.assertEqual([], data.ends_of_process(f"{self.START}\n{other}"))

    def test_a_process_that_ends(self):
        for line in ("I/am_proc_died( 1698): [0,10432,bg.znestorov.sofbus24.main,900,16]", "I/am_kill ( 1698): [0,10432,bg.znestorov.sofbus24.main,900,kill background]",
                     "I/am_crash( 1698): [10432,0,bg.znestorov.sofbus24.main,948452932,java.lang.RuntimeException,x,y,1]", self.START.replace("10432", "10877")):
            with self.subTest(line):
                self.assertEqual([line], data.ends_of_process(f"{self.START}\n{line}"))


class TheNameOfTheStopComesLater(unittest.TestCase):
    """The rows of the arrivals were there on Android 11 before the name of the stop, and the check read the screen too early."""

    def test_it_waits_for_the_name(self):
        device = mock.Mock()
        device.find.return_value = {"id": "vb_time_current_time"}
        with mock.patch.object(pages, "boxes", return_value="the boxes") as boxes:
            self.assertEqual("the boxes", pages.boxes_with_name(device))
            device.find.assert_called_once_with(id="vb_time_current_time", limit=40)
            device.find.return_value = None
            boxes.reset_mock()
            with self.assertRaises(Fail):
                pages.boxes_with_name(device)
            boxes.assert_not_called()


class TheTestProviderForOldVersions(unittest.TestCase):
    """Below Android 12 a small program of our own sends the positions."""

    def test_it_is_made_from_this_source(self):
        source = Path(__file__).resolve().parent.parent / "checks" / "Places.java"
        self.assertEqual("4c4a6ce45e1dd6985990cc3d079aba8cfc024e7e4e8d6271c5f547c583cf035f", hashlib.sha256(source.read_bytes()).hexdigest(),
                         "make places.dex again, the way is in Places.java")

    def asked(self, api, user, said):
        device, asked = mock.Mock(api=api), []
        device.shell.side_effect = lambda command: asked.append(command) or (user if command == "id -u" else said)
        return closest.test_provider(device, "set", "gps", "42.6,23.3", "5"), asked[-1]

    def test_the_way_for_each_version(self):
        self.assertEqual(("", "cmd location providers set-test-provider-location gps --location 42.6,23.3 --accuracy 5"), self.asked(31, "2000", ""))
        self.assertEqual(("", "CLASSPATH=/data/local/tmp/places.dex app_process / Places set gps 42.6,23.3 5"), self.asked(30, "2000", "done"))
        self.assertEqual(("", "su shell sh -c 'CLASSPATH=/data/local/tmp/places.dex app_process / Places set gps 42.6,23.3 5'"), self.asked(24, "0", "done"))

    def test_a_place_that_android_refuses(self):
        self.assertEqual("refused: no right", self.asked(30, "2000", "refused: no right")[0])
        self.assertEqual("no answer", self.asked(30, "2000", "")[0])


class TheLogOfAndroid7(unittest.TestCase):
    def test_each_log_has_a_b_of_its_own(self):
        """logcat of Android 7 does not know "-b system,main". It gives no log then, and the check says that the links open nothing it knows."""
        for file in sorted((Path(__file__).resolve().parent.parent / "checks").glob("*.py")):
            self.assertEqual([], re.findall(r"logcat[^\n]*? -b \w+,\w+", file.read_text(encoding="utf-8")), file.name)


class ThePictureAfterANewFont(unittest.TestCase):
    """Android 7 held the old picture for 5.4 seconds, and the check took it after 3: the green dot of the widget seemed to touch the numbers."""

    def done(self, *held):
        device, done, answers = mock.Mock(), [], list(held)
        device.shell.side_effect = lambda command: done.append("held" if answers[0] else "free") or f"mDisplayFrozen={str(answers.pop(0)).lower()} windows=1"
        device.wait = lambda condition, limit: any(condition() for _ in range(3))
        device.run.side_effect = lambda *words: done.append("picture") or mock.Mock(stdout=bytes(16))
        with mock.patch.object(widget, "views", lambda app: []), mock.patch.object(widget, "is_whole", lambda raw: True), mock.patch("time.sleep"):
            widget.one_moment(mock.Mock(device=device), "test")
        return done

    def test_no_picture_while_android_holds_the_old_one(self):
        self.assertEqual(["held", "held", "free", "picture"], self.done(True, True, False))
        self.assertEqual(["free", "picture"], self.done(False))

    def test_the_old_picture_does_not_go_away(self):
        with self.assertRaises(widget.Fail):
            self.done(True, True, True, True)


class ThePlaceOnTheScreenshot(unittest.TestCase):
    """A tablet of 1200 x 1920 on a real screen of 1080 x 2280."""

    def place(self, width, height, sizes="Physical size: 1080x2280\nOverride size: 1200x1920"):
        device = mock.Mock()
        device.shell.return_value = sizes
        device.run.return_value = mock.Mock(stdout=width.to_bytes(4, "little") + height.to_bytes(4, "little") + bytes(20))
        return look.on_picture(device, [100, 200, 300, 400])

    def test_a_smaller_screen_in_the_middle_of_the_real_one(self):
        self.assertEqual(([90, 456, 270, 636], 0.9), self.place(1080, 2280))

    def test_a_screenshot_of_the_changed_screen(self):
        self.assertEqual(([100, 200, 300, 400], 1), self.place(1200, 1920))
        self.assertEqual(([100, 200, 300, 400], 1), self.place(1080, 2280, "Physical size: 1080x2280"))


class TheRoutesAsTheAppShowsThem(unittest.TestCase):
    def test_which_route_is_left_out(self):
        long = [1, 2, 3, 4, 5]
        for route, same in {(1, 2, 3, 4, 5): True, (2, 3): True, (1, 3, 5): True, (1, 3, 2, 4, 5): True,
                            (5, 4, 3, 2, 1): False, (1, 3, 2, 5): False, (1, 2, 6, 4, 5): False, (1, 2, 3, 5, 4): False}.items():
            self.assertEqual(same, lines.is_same(list(route), long), route)


class Picture(unittest.TestCase):
    """Android sometimes gives an empty picture of the screen, or a part of it."""
    SIZE = (4).to_bytes(4, "little") + (3).to_bytes(4, "little") + bytes(8)
    WHOLE = SIZE + bytes(range(48))

    def pixels(self, *pictures, box=(1, 1, 3, 2)):
        device = object.__new__(Device)
        device.run = mock.Mock(side_effect=[mock.Mock(stdout=one) for one in pictures])
        with mock.patch("time.sleep"):
            return device.pixels(box, border=0)

    def test_a_second_picture_is_taken(self):
        for broken in (b"", self.WHOLE[:30]):
            self.assertEqual(self.pixels(broken, self.WHOLE), [bytes(range(20, 28))])

    def test_no_picture_is_a_fail_with_a_reason(self):
        with self.assertRaises(Fail):
            self.pixels(b"", b"", b"")

    def test_a_view_outside_the_screen_is_a_fail_with_a_reason(self):
        for box in ((1, 1, 1, 2), (1, 2, 3, 9)):
            with self.assertRaises(Fail):
                self.pixels(self.WHOLE, box=box)


class ThePictureInTheFilm(unittest.TestCase):
    MODEL = bytes((line // 9 * 53 + column // 12 * 31) % 200 for line in range(start.HIGH) for column in range(start.WIDE))

    def lower(self, lines_down, light=1.0):
        """The film with the picture this many lines lower, under a black bar, and with a dark layer over it."""
        return bytes(lines_down * start.WIDE) + bytes(int(one * light) for one in self.MODEL[:len(self.MODEL) - lines_down * start.WIDE])

    def test_the_picture_in_its_place_or_lower_by_the_status_bar(self):
        for down in (0, 3, start.LOWER):
            for light in (1.0, 0.4):
                self.assertTrue(start.shows(self.lower(down, light), self.MODEL), (down, light))

    def test_when_android_takes_its_icon_away(self):
        log = ("01-02 14:41:06.992 13108 13108 I viewroot_draw_event: [VRI[HomeScreenSelect]b8745fb,reportDrawFinished seqId=1]\n"
               "01-02 14:41:07.033  1107  1216 I jank_cuj_events_begin_request: [39,1798893667033414000,543758717474,543758717605,]\n"
               "01-02 14:41:07.464  1107  1216 I jank_cuj_events_end_request: [39,1798893667464254000,544189557990,544189558090]\n")
        self.assertEqual(start.icon_goes(log), "the animation of Android starts 0.04 s after the app is drawn and takes 0.43 s")
        self.assertEqual(start.icon_goes(log.replace("[39,", "[38,")), "no times of the animation in the log")

    def test_an_empty_screen_another_picture_or_a_far_place_is_not_the_picture(self):
        for film in (bytes([247]) * len(self.MODEL), bytes(len(self.MODEL)), self.MODEL[::-1], self.lower(start.LOWER + 8)):
            self.assertFalse(start.shows(film, self.MODEL))


if __name__ == "__main__":
    unittest.main()
