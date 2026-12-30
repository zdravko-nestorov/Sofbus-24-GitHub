#!/usr/bin/env python3
"""One table from the results of all parts, in Markdown.

Usage: report.py FOLDER PLAN_JSON SECONDS_OUT

FOLDER has one folder for each part, with results.json. GitHub makes no folder when there is only one part. PLAN_JSON is the list of the parts that had to run: a part or a check without
a result is a FAIL, never silence. SECONDS_OUT gets the measured seconds, in the format of seconds.json.

Exit code: 1 = a check failed, has no result, or was skipped without a good reason, else 0. A good reason is that this version of Android cannot
do it ("API 24 ..."), or that it is checked only on the Mac. With TRIAL=true in the environment a failed or skipped check does not count for the
exit code, and neither does a missing result, but the title says TRIAL with the numbers. A run without any result is always red.
When the emulator of a part did not start, the part has a file no-emulator.txt with "API PART", and its checks are MISSING with that reason.
"""
import json
import os
import re
import sys
from pathlib import Path

TAP_AGAIN = "(80000000), so the tap is made again"  # from Device.tap_box
SIGNS = {"PASS": "✅", "FAIL": "❌", "SKIP": "➖", "MISSING": "❓"}


def cell(text):
    return text.replace("|", "\\|").replace("\n", " ").replace("<", "&lt;")[:400]


def collect(folder, plan):
    """{api: {check: row}}, with a row MISSING for a check without a result."""
    found, broke = {}, {}
    for file in sorted(Path(folder).rglob("results.json")):
        data = json.loads(file.read_text(encoding="utf-8"))
        api = data["label"].split("-")[0]
        if data.get("broke"):
            broke[tuple(data["label"].split("-", 1))] = data["broke"]
        for row in data["rows"]:
            found.setdefault(api, {})[row["name"]] = row
    dead = {tuple(file.read_text(encoding="utf-8").split()) for file in Path(folder).rglob("no-emulator.txt")}
    for part in plan:
        place = part["api"], part["part"]
        reason = "the emulator did not start" if place in dead else f"the part broke before this check, {broke[place]}" if place in broke else "no result"
        for name in part["checks"].split(","):
            found.setdefault(part["api"], {}).setdefault(name, {"name": name, "status": "MISSING", "seconds": 0, "text": f"{reason}, see part {part['part']}"})
    return found


def table(found):
    apis = sorted(found, key=int)
    lines = ["| Android API | " + " | ".join(f"{sign} {name}" for name, sign in SIGNS.items()) + " | Minutes of the checks |", "|---|" + "---|" * 5]
    for api in apis:
        rows = found[api].values()
        counts = [str(sum(row["status"] == status for row in rows)) for status in SIGNS]
        lines.append(f"| {api} | {' | '.join(counts)} | {sum(row['seconds'] for row in rows) / 60:.0f} |")
    names = list(dict.fromkeys(name for api in apis for name in found[api]))
    for title, chosen in (("Failed or missing", ("FAIL", "MISSING")), ("Skipped", ("SKIP",))):
        rows = [(api, found[api][name]) for name in names for api in apis if name in found[api] and found[api][name]["status"] in chosen]
        if rows:
            lines += ["", f"### {title}", "", "| Check | API | Why |", "|---|---|---|"]
            lines += [f"| `{row['name']}` | {api} | {cell(row['text'])} |" for api, row in rows]
    taps = {api: sum(row["text"].count(TAP_AGAIN) for row in found[api].values()) for api in apis}
    lines += ["", f"Taps repeated after a relaunch by Android: {sum(taps.values())}" + "".join(f", API {api}: {taps[api]}" for api in apis if taps[api])]
    again = [(api, found[api][name]) for name in names for api in apis if name in found[api] and found[api][name]["status"] == "PASS" and "NOTE" in found[api][name]["text"]]
    if again:
        lines += ["", "### Passed, but not at the first try", "", "| Check | API | Tries again | What |", "|---|---|---|---|"]
        lines += [f"| `{row['name']}` | {api} | {row['text'].count('NOTE')} | {cell(row['text'][row['text'].index('NOTE'):])} |" for api, row in again]
    lines += ["", "<details><summary>All checks, with seconds</summary>", "", "| Check | " + " | ".join(apis) + " |", "|---|" + "---|" * len(apis)]
    for name in names:
        cells = [found[api].get(name) for api in apis]
        lines.append(f"| `{name}` | " + " | ".join(f"{SIGNS[row['status']]} {row['seconds']}" if row else "" for row in cells) + " |")
    return "\n".join([*lines, "", "</details>"])


def verdict(found, trial):
    """The title of the table and the exit code."""
    rows = [row for checks in found.values() for row in checks.values()]
    count = {status: sum(row["status"] == status for row in rows) for status in SIGNS}
    title = "## " + ("TRIAL: " if trial else "") + ", ".join(f"{count[status]} {status}" for status in ("FAIL", "SKIP", "MISSING", "PASS"))
    bad = [row for row in rows if row["status"] == "FAIL" or row["status"] == "SKIP" and not re.search(r"\bAPI \d+\b|only on the Mac", row["text"])]
    dead = sorted({api for api, checks in found.items() for row in checks.values() if row["text"].startswith("the emulator did not start")}, key=int)
    if dead:
        title += f"\n\n**The emulator did not start: API {', '.join(dead)}.** These checks did not run"
    lost = sorted(((api, name) for api, checks in found.items() for name, row in checks.items() if row["status"] == "MISSING"
                   and not row["text"].startswith("the emulator did not start")), key=lambda one: int(one[0]))
    if lost:
        title += f"\n\n**A part broke or gave no result. {len(lost)} checks did not run:** {', '.join(f'{name} (API {api})' for api, name in lost)}"
    return title, 1 if not rows or (count["MISSING"] or bad) and not trial else 0


def main():
    folder, plan, seconds = sys.argv[1:]
    found = collect(folder, json.loads(plan))
    title, code = verdict(found, os.environ.get("TRIAL") == "true")
    print(f"{title}\n\nThe checked app: {os.environ.get('APP') or 'unknown'}\n\n{table(found)}")
    measured = {api: {name: row["seconds"] for name, row in rows.items() if row["status"] == "PASS"} for api, rows in found.items()}
    Path(seconds).write_text(json.dumps(measured, indent=1) + "\n")
    return code


if __name__ == "__main__":
    raise SystemExit(main())
