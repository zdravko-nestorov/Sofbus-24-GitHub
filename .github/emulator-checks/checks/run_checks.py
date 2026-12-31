#!/usr/bin/env python3
"""Check a debug APK of Sofbus 24 on an Android emulator.

Exit code: 0 = every check passed, 1 = a check failed, 2 = nothing failed, but a check was skipped.
"""
import argparse
import re
import subprocess
import traceback
from pathlib import Path

from app import PACKAGE, App
from checks import ALL
from device import Device, Fail, Skip


def names(text):
    """The chosen checks. The first word of a name chooses the whole group: walk is all checks that start with walk-. With a = before the
    name it is only this check: =widget-pace is without widget-pace-locked."""
    chosen = []
    for word in text.split(","):
        found = [name for name in ALL if name == word.lstrip("=") or name.startswith(f"{word}-")]
        if not found:
            raise argparse.ArgumentTypeError(f"unknown: {word}. The checks are: {', '.join(ALL)}")
        chosen += [name for name in found if name not in chosen]
    return chosen


def apk(text):
    if not Path(text).is_file():
        raise argparse.ArgumentTypeError(f"no such file: {text}")
    return Path(text)


def run(name, app, options):
    """Run one check and return PASS, FAIL or SKIP with the text for the user."""
    old_crashes = len(app.device.crashes(PACKAGE))
    try:
        passed, expected, actual = ALL[name](app, options)
    except Skip as skip:
        return "SKIP", f"reason: {skip}"
    except Fail as fail:
        passed, expected, actual = False, fail.expected, fail.actual
    except subprocess.TimeoutExpired as error:
        passed, expected, actual = False, "adb answers", f"no answer in {error.timeout} seconds to: {' '.join(map(str, error.cmd[3:]))[:160]}"
    except Exception as error:  # a mistake in one check must not stop the other ones
        traceback.print_exc()
        passed, expected, actual = False, "the check runs to its end", f"{type(error).__name__}: {error}"
    try:
        crashes = app.device.crashes(PACKAGE)[old_crashes:]
    except subprocess.TimeoutExpired:  # the result of the check must not get lost, and without this log nobody knows if the app crashed
        return "FAIL", f"expected: {expected} | actual: {actual}, and then adb gave no answer to the question for the crashes"
    if crashes:
        passed, actual = False, f"{actual}, the app crashed: {crashes[0]}"
    return "PASS" if passed else "FAIL", f"expected: {expected} | actual: {actual}"


def main():
    parser = argparse.ArgumentParser(description="Check a debug APK of Sofbus 24 on an emulator.")
    parser.add_argument("--serial", required=True, help="the emulator, for example emulator-5570")
    parser.add_argument("--apk", required=True, type=apk, help="the debug APK to check")
    parser.add_argument("--old-apk", type=apk, help="a debug APK of the live version, for the update check")
    parser.add_argument("--fake-apk", type=apk, help="the same version built for the fake site, for the site checks")
    parser.add_argument("--old-fake-apk", type=apk, help="the live version built for the fake site, for the update check")
    parser.add_argument("--app-repo", type=Path, help="a checkout of the app, for the old-backup check")
    parser.add_argument("--checks", type=names, default=list(ALL), help=f"some of: {','.join(ALL)}")
    parser.add_argument("--out", required=True, type=Path, help="a folder for the screenshots and the log")
    options = parser.parse_args()

    options.out.mkdir(parents=True, exist_ok=True)
    device = Device(options.serial, options.out)
    device.wait_started()
    app = App(device, options.apk)
    device.clear_crashes()
    device.shell("dumpsys battery reset; settings put global low_power 0")  # a stopped run can leave the battery saver on
    changed = " ".join(re.findall(r"Override (\w+: \S+)", device.shell("wm size; wm density")))  # a stopped run can leave the screen of a tablet
    if changed:
        # The home screen of Android keeps the old size and takes no widget, until it is started again
        device.shell("wm size reset; wm density reset; sleep 5; am force-stop $(cmd package resolve-activity --brief -a android.intent.action.MAIN "
                     "-c android.intent.category.HOME | tail -1 | cut -d/ -f1); input keyevent KEYCODE_HOME; sleep 10")
    print(f"{options.apk.name} on {options.serial}, Android API {device.api}" + (f", the screen was {changed} and is reset" if changed else ""), flush=True)

    results = []
    for name in options.checks:
        status, text = run(name, app, options)
        if status != "PASS":
            device.screenshot(name)
        app.stop()  # an open map keeps the processor busy
        results.append(status)
        print(f"{status}  {name:<22} {text}", flush=True)
    crashes = len(device.crashes(PACKAGE))
    results.append("FAIL" if crashes else "PASS")
    print(f"{results[-1]}  {'crashes':<22} expected: 0 crashes in the log | actual: {crashes}", flush=True)

    (options.out / "copy.db").unlink(missing_ok=True)
    (options.out / "logcat.txt").write_bytes(device.run("logcat", "-d").stdout)

    print(", ".join(f"{results.count(status)} {status}" for status in ("PASS", "FAIL", "SKIP")))
    return 1 if "FAIL" in results else 2 if "SKIP" in results else 0


if __name__ == "__main__":
    raise SystemExit(main())
