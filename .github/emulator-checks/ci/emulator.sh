#!/bin/bash
# Make and start an emulator on a Linux runner of GitHub, and wait until it is ready.
# Usage: emulator.sh API OUT_FOLDER
set -euo pipefail

api=$1
out=$2
mkdir -p "$out"

# The same kinds of images and the same screens as on the computer where the checks were made
case $api in
  24) image="android-24;google_apis"; height=1920; density=420 ;;
  30) image="android-30;google_apis"; height=2280; density=440 ;;
  36) image="android-36;google_apis_playstore"; height=2400; density=420 ;;
  37) image="android-37.1;google_apis_playstore_ps16k"; height=2400; density=420 ;;
  *) image="android-$api;google_apis"; height=2280; density=440 ;;
esac
more=()
# The graphics service of Android 17 reads the screen in a way that the emulator offers only with these two, and without them it
# crashes every 20 s. The first one is off in the emulator by default
if [ "$api" -ge 37 ]; then more=(-feature "GLDirectMem,HasSharedSlotsHostMemoryAllocator"); fi
image="system-images;$image;x86_64"
ram=4096
if [ "$api" -lt 28 ]; then ram=2048; fi   # the old systems were made for phones with less memory

# The user of the runner may use KVM. Without it the emulator is many times slower, so stop here
echo 'KERNEL=="kvm", GROUP="kvm", MODE="0666", OPTIONS+="static_node=kvm"' | sudo tee /etc/udev/rules.d/99-kvm4all.rules > /dev/null
sudo udevadm control --reload-rules
sudo udevadm trigger --name-match=kvm
sleep 1
[ -w /dev/kvm ] || { echo "no KVM on this runner" >&2; exit 1; }

tools="$ANDROID_HOME/cmdline-tools/latest/bin"
export ANDROID_AVD_HOME="$HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
began=$SECONDS
yes | "$tools/sdkmanager" --licenses > /dev/null 2>&1 || true
"$tools/sdkmanager" "platform-tools" "emulator" "$image" > "$out/sdkmanager.log" 2>&1 || { tail -20 "$out/sdkmanager.log" >&2; exit 1; }
echo "the image is ready after $((SECONDS - began)) s"

echo no | "$tools/avdmanager" create avd --force --name checks --package "$image" > /dev/null
cat >> "$ANDROID_AVD_HOME/checks.avd/config.ini" <<END
hw.lcd.width=1080
hw.lcd.height=$height
hw.lcd.density=$density
hw.keyboard=yes
hw.mainKeys=no
hw.gps=yes
hw.cpu.ncore=4
hw.ramSize=$ram
disk.dataPartition.size=6442450944
END

# An image with Google Play accepts only the adb key that was there when the emulator started. A new runner has none
adb="$ANDROID_HOME/platform-tools/adb"
# Every question to the emulator ends after 20 s: adb waits for ever when Android hangs during its start
ask() { timeout 20 "$adb" -s emulator-5570 "$@"; }
mkdir -p "$HOME/.android"
"$adb" start-server > /dev/null 2>&1
[ -f "$HOME/.android/adbkey.pub" ] || { echo "adb made no key" >&2; exit 1; }

began=$SECONDS
nohup "$ANDROID_HOME/emulator/emulator" -avd checks -port 5570 -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -timezone Europe/Sofia -show-kernel ${more[@]+"${more[@]}"} > "$out/emulator.log" 2>&1 &
# Wait 60 times SECONDS for the command, and stop with the message when it never works
wait_for() {
  local pause=$1 message=$2
  shift 2
  for _ in $(seq 60); do
    if "$@"; then return 0; fi
    sleep "$pause"
  done
  echo "$message" >&2
  ask exec-out screencap -p > "$out/start-failed.png" || true
  ask logcat -d > "$out/logcat-start.txt" 2>&1 || true
  exit 1
}
# Android 7 can stop its status bar during the first start (a race in Android), and then a window about it lies over the home screen
home_screen() {
  local focus
  focus=$(ask shell dumpsys window 2> /dev/null | grep mCurrentFocus || true)
  case $focus in
    *"Application Error"*) ask shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true ;;
  esac
  echo "$focus" | grep -i launcher > /dev/null
}
network() { ask shell dumpsys connectivity 2> /dev/null | grep NetworkAgentInfo | grep -E "IS_VALIDATED|lastValidated\{true\}" > /dev/null; }
system() { ask shell pidof system_server 2> /dev/null | tr -d '\r' || true; }

until [ "$(ask shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; do
  if [ $((SECONDS - began)) -ge 300 ]; then
    echo "the emulator does not start in 300 s, adb says: $("$adb" devices | tail -n +2)" >&2
    ask logcat -d > "$out/logcat-start.txt" 2>&1 || true
    tail -40 "$out/emulator.log" >&2
    exit 1
  fi
  sleep 2
done

# When a service of Android crashes, all of Android starts again. So it is ready only when its system process stays the same for 15 s
for try in 1 2 3 4; do
  # The first minutes after the first start are busy, so wait until the home screen of Android is there
  wait_for 2 "Android is started, but its home screen is not there" home_screen
  before=$(system)
  sleep 15
  after=$(system)
  if [ -n "$before" ] && [ "$before" = "$after" ] && home_screen; then break; fi
  if [ -n "$before" ] && [ "$before" = "$after" ]; then
    echo "the home screen went away for a moment, try $try"
  else
    echo "Android started again by itself, try $try. The reason is in crash-$try.txt"
  fi
  ask logcat -d -b crash > "$out/crash-$try.txt" 2>&1 || true
  if [ "$try" = 4 ]; then echo "Android does not stay started" >&2; exit 1; fi
done
echo "the emulator is ready after $((SECONDS - began)) s"
ask shell getprop ro.build.fingerprint
echo "Google Play: $(ask shell dumpsys package com.android.vending | grep versionName || echo none)"

# A new image with Google Play updates Google Play services in its first ten minutes, and Android then closes every app that uses
# them. So Google Play gets no network. The other images have only an empty Google Play that updates nothing
case $image in
  *playstore*)
    ask shell "cmd connectivity set-chain3-enabled true; cmd connectivity set-package-networking-enabled false com.android.vending"
    ask shell am force-stop com.android.vending
    ask shell cmd connectivity get-package-networking-enabled com.android.vending ;;
esac
wait_for 1 "Android has no network 60 s after its start" network
echo "Android has a network after $((SECONDS - began)) s"
