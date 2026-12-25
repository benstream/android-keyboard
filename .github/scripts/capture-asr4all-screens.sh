#!/usr/bin/env bash
# Captures the asr4all screens on the emulator that run-device-tests.sh started. Asr4AllTest has
# already imported the model, so the Languages screen shows it.
# Usage: capture-asr4all-screens.sh <folder for pictures>
set -euo pipefail

OUT="$1"
SDK="${ANDROID_HOME:?}"
ADB="$SDK/platform-tools/adb"
PKG=io.github.benstream.benboard
SETTINGS="$PKG/org.futo.inputmethod.latin.uix.settings.SettingsActivity"
mkdir -p "$OUT"

open_settings() {
  "$ADB" shell am start -W -n "$SETTINGS" --es navDest "$1" >/dev/null
  sleep 4
}

# Languages: the asr4all row shows the imported model
open_settings languages
"$ADB" exec-out screencap -p > "$OUT/01-languages-asr4all.png"

# Voice settings: the download button
open_settings voiceInput
"$ADB" exec-out screencap -p > "$OUT/02-voice-settings.png"

# Credits: scroll to the asr4all-m entry
open_settings credits
for i in $(seq 1 20); do
  if "$ADB" shell uiautomator dump /sdcard/asr4all-window.xml >/dev/null 2>&1 && "$ADB" shell cat /sdcard/asr4all-window.xml 2>/dev/null | grep -q 'asr4all-m'; then
    break
  fi
  "$ADB" shell input swipe 720 2400 720 900 300
  sleep 1
done
"$ADB" exec-out screencap -p > "$OUT/03-credits-asr4all.png"
echo "Screenshots saved in $OUT"
