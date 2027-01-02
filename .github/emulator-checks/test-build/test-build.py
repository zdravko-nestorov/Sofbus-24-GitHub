#!/usr/bin/env python3
"""Build a debug APK of one commit and, if wanted, let it ask a fake transport site.

The checkout is only read. The changes are made in a copy, so they can never be committed.
"""
import argparse
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

RES = "sofbus24/src/main/res"
CONSTANTS = "sofbus24/src/main/java/bg/znestorov/sofbus24/utils/Constants.java"
START_SCREEN = "sofbus24/src/main/java/bg/znestorov/sofbus24/main/HomeScreenSelect.java"
PAUSE = ('        android.util.EventLog.writeEvent(24, "pause-before-home");\n'
         '        android.os.SystemClock.sleep(1000 * new java.io.File(getFilesDir(), "pause-before-home").length());\n')


def output(*command):
    done = subprocess.run(command, capture_output=True, text=True)
    if done.returncode != 0:
        raise SystemExit(f"failed: {' '.join(command[:5])} ...\n{done.stderr[-500:]}")
    return done.stdout.strip()


def replace(path, pattern, new, count):
    text = path.read_text(encoding="utf-8")
    text, found = re.subn(pattern, lambda match: new(match) if callable(new) else new, text)
    if found != count:
        raise SystemExit(f"{path.name}: {found} places changed, expected {count}")
    path.write_text(text, encoding="utf-8")


def use_fake_site(source, port):
    """The app asks this computer (10.0.2.2) and not the real site, also for the configuration and the new stops."""
    base = f"http://10.0.2.2:{port}"
    constants = source / CONSTANTS
    replace(constants, r"https://www\.sofiatraffic\.bg/bg/(get-envs|trip/getVirtualTable)", lambda m: f"{base}/{m[1]}", 2)
    replace(constants, r"https://raw\.githubusercontent\.com/\S+/(configuration\.xml|sofbus24\.db)", lambda m: f"{base}/{m[1]}", 2)
    # The route changes are new in 4.4.4, so an older commit has another address
    text = constants.read_text(encoding="utf-8")
    constants.write_text(text.replace("https://gtfs.sofiatraffic.bg/api/v1/alerts", f"{base}/alerts"), encoding="utf-8")
    (source / RES / "xml/network_security_config.xml").write_text(
        '<?xml version="1.0" encoding="utf-8"?>\n<network-security-config>\n'
        '    <base-config cleartextTrafficPermitted="true" />\n</network-security-config>\n')


def pause_before_home(source):
    """The app waits just before it opens its home screen, one second for each letter in the file "pause-before-home".

    The events of Android say when it begins.
    Android can create the arrivals of the widget in this moment. Without the pause it is 10 to 30 ms, and a tap comes there only by luck.
    An old commit has no such place, and there nothing is changed
    """
    screen = source / START_SCREEN
    text = screen.read_text(encoding="utf-8")
    screen.write_text(text.replace("        return homeScreenLauncher;\n", PAUSE + "        return homeScreenLauncher;\n"), encoding="utf-8")


def main():
    parser = argparse.ArgumentParser(description="Build a test APK of Sofbus 24.")
    parser.add_argument("checkout", type=Path)
    parser.add_argument("ref")
    parser.add_argument("work", type=Path, help="a folder outside every repository")
    parser.add_argument("--fake-site", type=int, metavar="PORT", help="ask fake_site.py on this port of the computer")
    options = parser.parse_args()

    began = time.time()
    commit = output("git", "-C", str(options.checkout), "rev-parse", "--short", f"{options.ref}^{{commit}}")
    name = f"{commit}{f'-fake{options.fake_site}' if options.fake_site else ''}"
    source = options.work.resolve() / f"source-{name}"
    source.mkdir(parents=True, exist_ok=True)
    archive = subprocess.Popen(["git", "-C", str(options.checkout), "archive", commit], stdout=subprocess.PIPE)
    subprocess.run(["tar", "-x", "-C", str(source)], stdin=archive.stdout, check=True)
    if archive.wait() != 0:
        raise SystemExit("git archive failed")

    if options.fake_site:
        use_fake_site(source, options.fake_site)
        pause_before_home(source)
    env = {**os.environ, "ANDROID_HOME": os.environ.get("ANDROID_HOME", str(Path.home() / "Library/Android/sdk"))}
    with open(options.work / f"build-{name}.log", "w") as log:
        code = subprocess.run(["bash", "./gradlew", ":sofbus24:assembleDebug", "--max-workers=4", "--console=plain"],
                              cwd=source, env=env, stdout=log, stderr=subprocess.STDOUT).returncode
    if code != 0:
        print((options.work / f"build-{name}.log").read_text()[-3000:], file=sys.stderr)
        return 1
    apk = options.work.resolve() / f"sofbus24-{name}.apk"
    shutil.copy(source / "sofbus24/build/outputs/apk/debug/sofbus24-debug.apk", apk)
    print(f"{time.time() - began:.0f} s", file=sys.stderr)
    print(apk)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
