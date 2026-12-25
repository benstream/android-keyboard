#!/usr/bin/env bash
# Captures the asr4all screens on the emulator that run-device-tests.sh started. Asr4AllTest has
# already imported the model, so the Languages screen shows it. Fails if a screen lacks its text.
# Usage: capture-asr4all-screens.sh <folder for pictures>
set -euo pipefail

OUT="$1"
SDK="${ANDROID_HOME:?}"
ADB="$SDK/platform-tools/adb"
PKG=io.github.benstream.benboard
IME="$PKG/org.futo.inputmethod.latin.LatinIME"
SETTINGS="$PKG/org.futo.inputmethod.latin.uix.settings.SettingsActivity"
WINDOW=/sdcard/asr4all-window.xml
mkdir -p "$OUT"

# The emulator screen is 320x640, and Android allows at most twice that
"$ADB" shell wm size 640x1280
"$ADB" shell wm density 240
# Until benboard is the selected keyboard, the settings only show the setup steps
"$ADB" shell ime enable "$IME"
"$ADB" shell ime set "$IME"
sleep 3

# capture <navDest> <text> <picture>: opens a settings screen and scrolls down until the text is visible
capture() {
  "$ADB" shell am start -W -n "$SETTINGS" --es navDest "$1" > /dev/null
  sleep 5
  for _ in $(seq 1 40); do
    "$ADB" shell uiautomator dump "$WINDOW" > /dev/null 2>&1 || true
    "$ADB" shell cat "$WINDOW" > "$OUT/window.xml" 2> /dev/null || true
    if grep -qF "$2" "$OUT/window.xml"; then
      rm "$OUT/window.xml"
      sleep 1
      "$ADB" exec-out screencap -p > "$OUT/$3"
      return
    fi
    "$ADB" shell input swipe 320 1000 320 500 500
    sleep 1
  done
  "$ADB" exec-out screencap -p > "$OUT/failed-$3"
  echo "\"$2\" is not on the $1 screen" >&2
  return 1
}

capture languages "asr4all-m (English)" 01-languages-asr4all.png
capture voiceInput "Download asr4all-m" 02-voice-settings.png
capture credits "asr4all-m" 03-credits-asr4all.png
echo "Screenshots saved in $OUT"
