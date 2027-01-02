#!/usr/bin/env python3
"""Run some checks as run_checks.py does, and write the result and the seconds of every check in OUT/results.json.

Usage: run_part.py LABEL [the options of run_checks.py]

Exit code: 0 = no check failed (a skipped check is in the table of the run), 1 = a check failed or did not run. With TRIAL=true in the
environment the code is always 0: a failed check, and a part that broke, are only in the table.
"""
import contextlib
import json
import os
import re
import subprocess
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "checks"))
import run_checks  # noqa: E402
from device import Fail  # noqa: E402

rows, BEGAN = [], time.time()  # the emulator is ready just before
REPEAT = int(os.environ.get("REPEAT") or 1)  # to find a check that fails only sometimes
GOOGLE_RESTART = "Module config changed, forcing restart"  # Google Play services say it before they close the app


class Notes:
    """The output of a check. It keeps the lines that begin with NOTE."""
    def __init__(self, out):
        self.out, self.seen = out, []

    def write(self, text):
        self.seen += [line for line in text.splitlines() if line.startswith("NOTE")]
        return self.out.write(text)

    def flush(self):
        self.out.flush()


def run(name, app, options, check=run_checks.run):
    """One check. An error in the check itself is a FAIL with its place, and the checks after it still run. What the check had to do again (it
    prints a line with NOTE) is a part of the result, so a check that passes at the second try is seen in the table."""
    notes = Notes(sys.stdout)
    try:
        with contextlib.redirect_stdout(notes):
            status, text = check(name, app, options)
        return status, text + "".join(f" || {note}" for note in notes.seen)
    except Exception as error:  # Fail and Skip are caught in run_checks.py
        traceback.print_exc()
        last = traceback.extract_tb(error.__traceback__)[-1]
        return "FAIL", f"the check itself broke: {type(error).__name__}: {str(error)[:300]}, in {Path(last.filename).name} line {last.lineno}"


def died_alone(events):
    """Did our app end and nobody stopped it? The log of Android names every process that it or a check stops, before that process is gone."""
    stopped = set()
    for word, process in re.findall(r"(am_kill|am_proc_died)\s*: \[\d+,(\d+),bg\.znestorov\.", events):
        if word == "am_kill":
            stopped.add(process)
        elif process not in stopped:
            return True
    return False


def closed_by_google(device):
    """Google Play services updated their maps, and the app was really gone in this time. The update alone is no reason to try a check again:
    then the app was alive and gave its answer."""
    try:
        return GOOGLE_RESTART in device.shell(f"logcat -d -b main | grep -m 1 '{GOOGLE_RESTART}'") and died_alone(device.shell("logcat -d -b events"))
    except subprocess.TimeoutExpired:  # adb hangs: the FAIL stays as it is
        return False


STATE = {}  # how the screen was when the part began


def put_back(device):
    """The screen as it was at the begin of the part: its rotation, size and density. Return what an earlier check left changed."""
    changed = []
    for name in ("system user_rotation", "system accelerometer_rotation"):
        now = device.shell(f"settings get {name}")
        if STATE.setdefault(name, now) != now:
            device.shell(f"settings delete {name}" if STATE[name] == "null" else f"settings put {name} {STATE[name]}")
            changed.append(f"{name} {now}")
    for kind in ("size", "density"):
        now = " ".join(device.shell(f"wm {kind}").split())
        if STATE.setdefault(kind, now) != now:
            device.shell(f"wm {kind} reset")
            changed.append(now)
    if changed:
        time.sleep(3)
    return ", ".join(changed)


def timed(name, app, options):
    if name.startswith("widget"):  # in its first minutes Android opens its home screen again, and a widget that is just added gets lost
        time.sleep(max(0, 240 - (time.time() - BEGAN)))
    left = put_back(app.device)
    seen, began = [], time.time()
    for number in range(1, REPEAT + 1):
        app.device.shell(f"logcat -b events -c; logcat -d -b main | grep -q '{GOOGLE_RESTART}' && logcat -b main -c")
        status, text = hidden_need(*run(name, app, options))
        if status == "FAIL" and closed_by_google(app.device):
            app.device.shell("logcat -b main -c")
            status, second = hidden_need(*run(name, app, options))
            text = f"{second} (second time: in the first one Google Play services updated their maps and closed the app. It was {text[:200]})"
        empty = keep(app.device, name, number, status)
        seen.append((status, f"{text} || NOTE {empty}" if empty else text))
        if number < REPEAT:
            print(f"      {status} {name}, time {number} of {REPEAT}: {text[:300]}", flush=True)
            app.stop()
    status, text = together(seen)
    if left:
        text += f" || NOTE a check before this one left {left}, put back"
    rows.append({"name": name, "status": status, "seconds": round((time.time() - began) / REPEAT), "text": text})
    save(options.out)
    return status, text


def together(seen):
    """One result of all repeats: the worst one, with the result of each time."""
    status = min((status for status, _ in seen), key=("FAIL", "SKIP", "PASS").index)
    if len(seen) == 1:
        return seen[0]
    return status, f"{sum(one == 'PASS' for one, _ in seen)} of {len(seen)} PASS || " + " || ".join(f"{one} {text}" for one, text in seen)


def keep(device, name, number, status):
    """After a check that did not pass: what Android did in this time, and the pictures of its steps or the film of them (NAME-step-*).

    Return what one_colour() says about the screen. A screen that shows nothing also gets the state of all windows, and a second picture after 5 s."""
    empty = ""
    steps = sorted(device.out.glob(f"{name}-step-*"))
    for picture in steps:
        picture.unlink() if status == "PASS" else picture.replace(device.out / f"{name}-{number}{picture.name[len(name):]}")
    if status != "PASS":
        try:
            device.screenshot(f"{name}-{number}")
            (device.out / f"{name}-{number}-events.txt").write_bytes(device.run("logcat", "-d", "-b", "events").stdout)
            empty = device.one_colour() if status == "FAIL" else ""
            if empty:
                for what, command in {"window": "dumpsys window", "surfaces": "dumpsys SurfaceFlinger", "input": "dumpsys input"}.items():
                    (device.out / f"{name}-{number}-{what}.txt").write_text(device.shell(command), encoding="utf-8")
                time.sleep(5)
                device.screenshot(f"{name}-{number}-later")
                empty += ", 5 s later " + (device.one_colour() or "it shows something")
        except (subprocess.TimeoutExpired, Fail) as error:
            print(f"      no picture or log of {name}: {error}", flush=True)
    return empty


def hidden_need(status, text):
    """The site is blocked in every part but "live". A check that is skipped for this reason is in the wrong part, and nobody would see it."""
    if status == "SKIP" and "sofiatraffic.bg does not answer" in text and not label.endswith("-live"):
        return "FAIL", f"it needs the real site, so it belongs to LIVE in plan.py | {text}"
    return status, text


def save(out):
    """After every check, so a job that is stopped keeps what it has."""
    (Path(out) / "results.json").write_text(json.dumps({"label": label, "wanted": wanted, "rows": rows, "broke": broke}, ensure_ascii=False, indent=1), encoding="utf-8")


label, wanted, broke = "", [], ""  # broke: why the part stopped before its end


def main():
    global label, wanted, broke
    label = sys.argv.pop(1)
    wanted = sys.argv[sys.argv.index("--checks") + 1].split(",")
    out = sys.argv[sys.argv.index("--out") + 1]
    Path(out).mkdir(parents=True, exist_ok=True)
    save(out)
    run_checks.run = timed
    run_checks.names = lambda text: text.split(",")  # exactly these: the name of a check can be the beginning of another one
    try:
        code = run_checks.main()
    except (Exception, SystemExit) as error:  # SystemExit: a check of the emulator itself says no, before the first row
        traceback.print_exc()
        code, last = 1, traceback.extract_tb(error.__traceback__)[-1]
        broke = f"{type(error).__name__}: {str(error)[:200]}, in {Path(last.filename).name} line {last.lineno}"
        save(out)
    missing = set(wanted) - {row["name"] for row in rows}
    if missing:
        print(f"did not run: {', '.join(sorted(missing))}")
    return 1 if (missing or code == 1) and os.environ.get("TRIAL") != "true" else 0


if __name__ == "__main__":
    sys.exit(main())
