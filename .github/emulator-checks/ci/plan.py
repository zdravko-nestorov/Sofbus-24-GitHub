#!/usr/bin/env python3
"""Split the emulator checks into parts of nearly the same length, from the measured seconds of every check.

Prints two lines for GITHUB_OUTPUT: parts=[...] and live=[...]. Each entry has api, part and checks.

The parts of "live" ask the real transport site. They run one after the other, so the site never gets many questions at once.
"""
import argparse
import json
import math
import statistics
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.dont_write_bytecode = True
sys.path.insert(0, str(HERE.parent / "checks"))
import checks  # noqa: E402

# These checks open arrivals or a page of the real site. All others run with the site blocked, so a wrong list is seen at once
LIVE = ("arrivals", "favourites", "data-message", "walk-lines-", "walk-stops-", "pages-web-", "small-webpage", "stations-server", "routes-live", "themes-phone")
# The order is the order of the start, the most useful first: GitHub runs only some parts at once
FULL, WIDGET = ("36", "30", "24", "37"), ("34", "31", "29", "26")
ON_REQUEST = ("33", "35")  # not in "all": Android 13 is needed only for the themed icons, and 16 has them too. 35 is for a fault that only its users see

# They take 70 minutes and 3 times 9, and run only when they are asked for by name. The list of parts says so
ONLY_BY_NAME = ("live-hour", "start-speed-standard", "start-speed-map", "start-speed-vehicles")


def is_live(name):
    return name.startswith(LIVE)


def seconds_of(api, measured):
    """The seconds of every check on this version, else on another version of GitHub, else on the Mac."""
    others = [measured[key] for key in measured if key not in (api, "mac")]
    known = {**measured.get("mac", {})}
    for table in (*others, measured.get(api, {})):
        known.update(table)
    middle = statistics.median(known.values())
    return {name: known.get(name, middle) for name in checks.ALL}


def split(names, seconds, target):
    """The longest check first, always into the shortest part. No part can be shorter than its longest check."""
    count = max(1, math.ceil(sum(seconds[name] for name in names) / target))
    parts = [[] for _ in range(min(count, len(names)))]
    for name in sorted(names, key=lambda name: (-seconds[name], name)):
        min(parts, key=lambda part: sum(seconds[done] for done in part)).append(name)
    order = list(checks.ALL)
    return [sorted(part, key=order.index) for part in parts]


def is_meant(name, word):
    """A word is a check or a group. With "=" at its end it is only the check with this name: "widget-first-tap=" without widget-first-tap-map."""
    return name == word.rstrip("=") or not word.endswith("=") and name.startswith(f"{word}-")


def plan(apis, words, target, measured, repeat=1):
    """words are names or groups, as in run_checks.py. Without them: all checks, and only the widget on the versions in WIDGET."""
    parts, live = [], []
    for api in apis:
        wanted = words or (["widget"] if api in WIDGET else [name for name in checks.ALL if name not in ONLY_BY_NAME])
        names = [name for name in checks.ALL if any(is_meant(name, word) for word in wanted)]
        seconds = {name: time * repeat for name, time in seconds_of(api, measured).items()}
        for table, chosen in ((parts, [n for n in names if not is_live(n)]), (live, [n for n in names if is_live(n)])):
            for number, part in enumerate(split(chosen, seconds, target if table is parts else float("inf")) if chosen else [], 1):
                table.append({"api": api, "part": f"{'live' if table is live else number}", "checks": ",".join(part),
                              "minutes": round(sum(seconds[name] for name in part) / 60)})
    return parts, live


def main():
    parser = argparse.ArgumentParser(description="Split the emulator checks into parts.")
    parser.add_argument("--apis", default="all", help="versions with commas, or all")
    parser.add_argument("--checks", default="", help="names or groups, with commas, \"NAME=\" is one check and not its group. Empty: all")
    parser.add_argument("--first-part", action="store_true", help="only the first part of the first version, for a trial")
    parser.add_argument("--target", type=float, default=900, help="seconds of one part. Fewer parts are fewer check runs on the commit")
    parser.add_argument("--repeat", type=int, default=1, help="how many times each check runs")
    options = parser.parse_args()
    apis = [*FULL, *WIDGET] if options.apis.strip() == "all" else options.apis.replace(" ", "").split(",")
    unknown = set(apis) - {*FULL, *WIDGET, *ON_REQUEST}
    if unknown:
        raise SystemExit(f"unknown versions: {', '.join(sorted(unknown))}")
    if set(apis) & set(ON_REQUEST) and not options.checks.strip():
        raise SystemExit(f"name the checks for {', '.join(ON_REQUEST)}")
    words = [word for word in options.checks.replace(" ", "").split(",") if word]
    wrong = [word for word in words if not any(is_meant(name, word) for name in checks.ALL)]
    if wrong:
        raise SystemExit(f"unknown checks: {', '.join(wrong)}")
    parts, live = plan(apis, words, options.target, json.loads((HERE / "seconds.json").read_text()), options.repeat)
    if options.first_part:
        parts, live = parts[:1], []
    if len(parts) > 256:
        raise SystemExit("more than 256 parts, GitHub does not start them")
    print("parts=" + json.dumps(parts))
    print("live=" + json.dumps(live))
    if not words:
        print(f"not in this run, only by name: {', '.join(ONLY_BY_NAME)}", file=sys.stderr)
    for entry in parts + live:
        print(f"API {entry['api']} part {entry['part']}: {entry['minutes']} min, {entry['checks'].count(',') + 1} checks", file=sys.stderr)


if __name__ == "__main__":
    main()
