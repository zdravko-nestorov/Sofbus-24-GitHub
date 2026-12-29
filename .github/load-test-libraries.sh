#!/usr/bin/env bash
# Load the Android systems that the unit tests run on, one for each "sdk" in the tests, to the place
# where Robolectric looks for them. A file that is already there is not loaded again. When a test uses
# one more version, add it here, or the test loads it by itself.
# The names come from DefaultSdkProvider of the Robolectric version in "sofbus24/build.gradle".
set -euo pipefail

# SHA-512, version/end of the name. The sums are here, so a wrong answer of a site is never used
FILES="
1e5b3481d1b361b2a8cdc5420c4e523f6ee68adb3266856bb444142448877264ae3ccfe614e37e4c4ff2e34adf36ead6b9a31e94883573d3e97a42dd0a926784 7.0.0_r1-robolectric-r1-i7/7.0.0_r1-robolectric-r1-i7.pom
0776aacfdcc10a0f11485b22016c04162697506b4c5b30678ca224cafc2550c1f4c0ab36a57f1ed899b1df02d5d8ee7d9130608dcf52173becd879a5689ad9a9 7.0.0_r1-robolectric-r1-i7/7.0.0_r1-robolectric-r1-i7.jar
a507fc0fee96fc28e37fc4bdd3140c8d8afcdc8cf562baa5f2879222b0c8ae06862274d0b62a41ed2c8b26095ba392e7c29e3f2e4964093a40fd6bd5fec21075 11-robolectric-6757853-i7/11-robolectric-6757853-i7.pom
686c3d5faf7772795fc28f356baf9a92dcd89dedc2f7a16720ce4eb8d7b5ee5932500c623c3028355cc13a14c855210bcba796180681a01b0a7f2a276eb5303d 11-robolectric-6757853-i7/11-robolectric-6757853-i7.jar
478406c439d99341d5b2a3712d0bef96eb7f3bf701c09985f42dca045202cab39ddca1cc82909f6c042cb75a82c30c2c0c72eebbbfc18da890d46ce94964a464 12-robolectric-7732740-i7/12-robolectric-7732740-i7.pom
1fe2738ae44f06ec77ddfd61a04ab80d6d070a7692724d983855157065b13d31a2dc98363846d7f6178e287b0a445a71adf4f6661e8443b21b4682b433ca5399 12-robolectric-7732740-i7/12-robolectric-7732740-i7.jar
fb97a3028bb1eb4c4b3d1ab9c23c8b6b245842139f76194afc16afe002a212c2f93baff400a83cb6f35e525d0753e5b13aeda172fbdf0f628b25d21aa4a065d6 14-robolectric-10818077-i7/14-robolectric-10818077-i7.pom
7cdc0b1306e7865f1acd25a363073149654caee5b8e278c5ae37ff4724185724eff39f0b0111800b521e640bb28698d9d2e655134a801569a0f07470e7b5f455 14-robolectric-10818077-i7/14-robolectric-10818077-i7.jar
e16eb42ba12b823ede906bec317f73688c58d05ebc7f6f4c39ff555c08926515aac59dbddddd888b87c85a022d756d6aa1520cc0276e2adee2caf946ad79e659 15-robolectric-13954326-i7/15-robolectric-13954326-i7.pom
5fc64ffccf4788154162686b3966ddd63abea8326542c465e2a7f0129fc92770d0e1e8ddcfabd7f1500e491ec02e3b4104b9e51b61fccd9cf08006c9dc02987c 15-robolectric-13954326-i7/15-robolectric-13954326-i7.jar
"
NAME=android-all-instrumented
FOLDER=$HOME/.m2/repository/org/robolectric/$NAME
# Maven Central and its copy at Google
SITES=${SITES:-https://repo1.maven.org/maven2 https://maven-central.storage-download.googleapis.com/maven2}
WAITS=${WAITS:-10 30 60}

is_right() {
  [ -f "$2" ] && [ "$1" = "$(shasum -a 512 "$2" | cut -d ' ' -f 1)" ]
}

# load SUM FILE ADDRESS: the file gets its real name only when the sum is right
load() {
  local answer
  answer=$(curl --location --silent --show-error --connect-timeout 20 --max-time 300 --create-dirs --output "$2.part" \
    --write-out 'status %{http_code}, %{size_download} bytes, type %{content_type}' "$3") || answer="$answer, curl error $?"
  if is_right "$1" "$2.part"; then
    mv "$2.part" "$2"
    return 0
  fi
  echo "wrong answer from $3: $answer"
  if [ -f "$2.part" ] && [ "$(wc -c < "$2.part")" -lt 5000 ]; then
    echo "it starts with: $(head -c 200 "$2.part" | tr -cd '[:print:]')"
  fi
  rm -f "$2.part"
  return 1
}

while read -r sum path; do
  [ -n "$sum" ] || continue
  version=${path%/*}
  file=$NAME-${path#*/}
  target=$FOLDER/$version/$file
  if is_right "$sum" "$target"; then
    echo "there: $file"
  else
    for wait in $WAITS end; do
      for site in $SITES; do
        if load "$sum" "$target" "$site/org/robolectric/$NAME/$version/$file"; then
          echo "loaded: $file"
          break 2
        fi
      done
      if [ "$wait" = end ]; then
        echo "::error::No site gave the right file $file"
        exit 1
      fi
      echo "next try in $wait seconds"
      sleep "$wait"
    done
  fi
  # Robolectric uses a file only when its sum is next to it
  printf '%s' "$sum" > "$target.sha512"
done <<< "$FILES"
