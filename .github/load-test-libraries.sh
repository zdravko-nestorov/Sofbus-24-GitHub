#!/usr/bin/env bash
# Load the Android systems that the unit tests run on, one for each "sdk" in the tests, to the place
# where Robolectric looks for them. A file that is already there is not loaded again. When a test uses
# one more version, add it here, or the test loads it by itself.
# The names come from DefaultSdkProvider of the Robolectric version in "sofbus24/build.gradle".
set -euo pipefail

VERSIONS="
7.0.0_r1-robolectric-r1-i7
11-robolectric-6757853-i7
12-robolectric-7732740-i7
14-robolectric-10818077-i7
15-robolectric-13954326-i7
"
NAME=android-all-instrumented
SITE=${SITE:-https://repo1.maven.org/maven2}/org/robolectric/$NAME
FOLDER=$HOME/.m2/repository/org/robolectric/$NAME

is_right() {
  [ "$(cat "$1.sha512")" = "$(shasum -a 512 "$1" | cut -d ' ' -f 1)" ]
}

load() {
  local part
  for part in "$2.sha512" "$2"; do
    curl --fail --silent --show-error --connect-timeout 20 --max-time 300 --create-dirs --output "$1/$part.part" "$3/$part" || return 1
    mv "$1/$part.part" "$1/$part"
  done
  is_right "$1/$2"
}

for version in $VERSIONS; do
  for file in "$NAME-$version.pom" "$NAME-$version.jar"; do
    if [ -f "$FOLDER/$version/$file" ] && [ -f "$FOLDER/$version/$file.sha512" ] && is_right "$FOLDER/$version/$file"; then
      echo "there: $file"
      continue
    fi
    for try in 1 2 3; do
      if load "$FOLDER/$version" "$file" "$SITE/$version"; then
        echo "loaded: $file"
        continue 2
      fi
      echo "try $try of 3 failed: $file"
      sleep $((try * 5))
    done
    exit 1
  done
done
