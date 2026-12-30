# Emulator checks

They install the app on an Android emulator, use it like a person does, and give one PASS, FAIL or SKIP for every check. The workflow "Emulator checks" runs them on the free Linux runners of GitHub. It is started by hand.

| Folder | What it holds |
|---|---|
| `checks/` | The checks. `run_checks.py` runs them on an emulator that is already started |
| `test-build/` | `test-build.py` builds an APK of one commit, also one that asks the fake transport site `fake_site.py` |
| `ci/` | What only the workflow needs |

In `ci/`: `plan.py` splits the checks into parts of about 10 minutes, from the seconds in `seconds.json`. `emulator.sh` makes the emulator. `run_part.py` runs one part. `report.py` makes one table of all parts, and a new `seconds.json` as a file of the run. `test_ci.py` tests these tools without an emulator.

- **The real transport site is asked by one part at a time.** All other parts run with the site blocked. The checks that need the site are in `LIVE` in `plan.py`.
- **A check without a result is a failure** in the table, never silence.
- The pictures and the log of a part are a file of the run for 5 days.
