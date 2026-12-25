#!/usr/bin/env bash
# Captures the asr4all screens on the emulator that run-device-tests.sh started.
# Usage: capture-asr4all-screens.sh <model.gguf> <folder for pictures>
set -euo pipefail

MODEL="$1"
OUT="$2"
SDK="${ANDROID_HOME:?}"
ADB="$SDK/platform-tools/adb"
PKG=io.github.benstream.benboard
FILES=/sdcard/Android/data/$PKG/files
mkdir -p "$OUT"

# Center of the first node whose text contains the given words, or nothing.
find_text() {
  local needle="$1"
  for i in 1 2 3; do
    "$ADB" shell uiautomator dump /sdcard/asr4all-window.xml >/dev/null 2>&1 || true
    local xml
    xml=$("$ADB" shell cat /sdcard/asr4all-window.xml 2>/dev/null | tr -d '\r')
    if [ -n "$xml" ]; then
      printf '%s' "$xml" | python3 -c '
import re, sys, xml.etree.ElementTree as ET
needle = sys.argv[1]
try:
    root = ET.fromstring(sys.stdin.read())
except Exception:
    sys.exit(0)
for node in root.iter("node"):
    if needle in node.attrib.get("text", ""):
        x1, y1, x2, y2 = map(int, re.findall(r"\d+", node.attrib["bounds"]))
        print((x1 + x2) // 2, (y1 + y2) // 2)
        break
' "$needle"
      return 0
    fi
    sleep 0.5
  done
}

# Import the model through the real import screen
"$ADB" push "$MODEL" "$FILES/asr4all.gguf" >/dev/null
"$ADB" shell am start -W -n "$PKG/org.futo.inputmethod.latin.uix.ImportResourceActivity" -a android.intent.action.VIEW -d "file://$FILES/asr4all.gguf" -t application/octet-stream >/dev/null
sleep 3
"$ADB" exec-out screencap -p > "$OUT/01-import-asr4all.png"
TAP=$(find_text "English")
if [ -z "$TAP" ]; then echo "English is not on the import screen" >&2; exit 1; fi
"$ADB" shell input tap $TAP
sleep 10

# Languages: the asr4all row shows the imported model
"$ADB" shell am start -W -n "$PKG/org.futo.inputmethod.latin.uix.settings.SettingsActivity" --es navDest languages >/dev/null
sleep 4
"$ADB" exec-out screencap -p > "$OUT/02-languages-asr4all.png"

# Voice settings: the download button
"$ADB" shell am start -W -n "$PKG/org.futo.inputmethod.latin.uix.settings.SettingsActivity" --es navDest voiceInput >/dev/null
sleep 4
"$ADB" exec-out screencap -p > "$OUT/03-voice-settings.png"

# Credits: scroll to the asr4all-m entry
"$ADB" shell am start -W -n "$PKG/org.futo.inputmethod.latin.uix.settings.SettingsActivity" --es navDest credits >/dev/null
sleep 4
for i in $(seq 1 20); do
  if "$ADB" shell uiautomator dump /sdcard/asr4all-window.xml >/dev/null 2>&1 && "$ADB" shell cat /sdcard/asr4all-window.xml 2>/dev/null | grep -q 'asr4all-m'; then
    break
  fi
  "$ADB" shell input swipe 720 2400 720 900 300
  sleep 1
done
"$ADB" exec-out screencap -p > "$OUT/04-credits-asr4all.png"
echo "Screenshots saved in $OUT"
