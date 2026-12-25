#!/usr/bin/env bash
set -u

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_ROOT" ]; then
  echo "ANDROID_HOME/ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi

ADB="$SDK_ROOT/platform-tools/adb"
EMULATOR="$SDK_ROOT/emulator/emulator"
AVDMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/avdmanager"
export ADB

PACKAGE="io.github.benstream.benboard"
IME_ID="$PACKAGE/org.futo.inputmethod.latin.LatinIME"
ACTIVITY="$PACKAGE/org.futo.inputmethod.latin.uix.TextEditPopupActivity"
SETTINGS="$PACKAGE/org.futo.inputmethod.latin.uix.settings.SettingsActivity"

DEBUG_APK="${BENBOARD_DEBUG_APK:-dist/benboard-debug-x86_64.apk}"
RELEASE_APK="${BENBOARD_RELEASE_APK:-dist/benboard-release-x86_64.apk}"
OUT="backup-test"
UI=".github/scripts/ui_helper.py"
WORD="zqxbenboard"
CLIP="clipboardtest"
AVD_NAME="benboard-backup"

mkdir -p "$OUT"

export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"

EMULATOR_PID=""
save_logs() {
  "$ADB" logcat -d -v threadtime > "$OUT/logcat.txt" 2>&1 || true
  "$ADB" shell dumpsys input_method > "$OUT/input_method.txt" 2>&1 || true
  "$ADB" shell dumpsys window windows > "$OUT/window-windows.txt" 2>&1 || true
}
cleanup() {
  save_logs
  "$ADB" emu kill >/dev/null 2>&1 || true
  if [ -n "$EMULATOR_PID" ]; then
    kill "$EMULATOR_PID" >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

if [ -e /dev/kvm ]; then
  sudo chmod 666 /dev/kvm || true
fi

if ! printf 'no\n' | "$AVDMANAGER" create avd -n "$AVD_NAME" -k "system-images;android-30;google_apis;x86_64" --force > "$OUT/avd-create.log" 2>&1; then
  echo "avdmanager failed to create the AVD" >&2
  cat "$OUT/avd-create.log" >&2
  exit 1
fi
CONFIG="$ANDROID_AVD_HOME/$AVD_NAME.avd/config.ini"
if [ -f "$CONFIG" ]; then
  sed -i -E 's/^hw\.lcd\.width=.*/hw.lcd.width=1440/; s/^hw\.lcd\.height=.*/hw.lcd.height=3120/; s/^hw\.lcd\.density=.*/hw.lcd.density=560/; s/^skin\.name=.*/skin.name=1440x3120/; s/^skin\.path=.*/skin.path=_no_skin/' "$CONFIG"
  grep -q '^hw\.lcd\.width=' "$CONFIG" || echo 'hw.lcd.width=1440' >> "$CONFIG"
  grep -q '^hw\.lcd\.height=' "$CONFIG" || echo 'hw.lcd.height=3120' >> "$CONFIG"
  grep -q '^hw\.lcd\.density=' "$CONFIG" || echo 'hw.lcd.density=560' >> "$CONFIG"
  grep -q '^skin\.name=' "$CONFIG" || echo 'skin.name=1440x3120' >> "$CONFIG"
  grep -q '^skin\.path=' "$CONFIG" || echo 'skin.path=_no_skin' >> "$CONFIG"
fi

"$EMULATOR" -avd "$AVD_NAME" -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data -accel on -memory 4096 -partition-size 4096 > "$OUT/emulator.log" 2>&1 &
EMULATOR_PID=$!

DEVICE_READY=0
for i in $(seq 1 180); do
  if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
    echo "emulator exited before adb device appeared" >&2
    cat "$OUT/emulator.log" >&2
    exit 1
  fi
  if [ "$("$ADB" get-state 2>/dev/null | tr -d '\r')" = "device" ]; then
    DEVICE_READY=1
    break
  fi
  sleep 1
done
if [ "$DEVICE_READY" != "1" ]; then
  echo "adb device did not appear" >&2
  cat "$OUT/emulator.log" >&2
  exit 1
fi

BOOTED=0
for i in $(seq 1 180); do
  BOOT=$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  if [ "$BOOT" = "1" ]; then
    BOOTED=1
    break
  fi
  if ! kill -0 "$EMULATOR_PID" 2>/dev/null; then
    echo "emulator exited before boot" >&2
    exit 1
  fi
  sleep 2
done
if [ "$BOOTED" != "1" ]; then
  echo "emulator did not finish booting" >&2
  exit 1
fi
sleep 5

"$ADB" shell wm size 1440x3120 > "$OUT/wm-size-set.log" 2>&1 || true
"$ADB" shell wm density 560 > "$OUT/wm-density-set.log" 2>&1 || true
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell settings put secure navigation_mode 2
"$ADB" shell settings put secure show_ime_with_hard_keyboard 1
"$ADB" shell svc power stayon true >/dev/null 2>&1 || true
"$ADB" shell input keyevent 82 >/dev/null 2>&1 || true
"$ADB" shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 3

screenshot() {
  "$ADB" exec-out screencap -p > "$OUT/$1.png"
}

enable_ime() {
  for i in $(seq 1 30); do
    if "$ADB" shell ime list -a -s 2>/dev/null | tr -d '\r' | grep -qx "$IME_ID"; then
      break
    fi
    sleep 1
  done
  for i in $(seq 1 10); do
    "$ADB" shell ime enable "$IME_ID" >/dev/null 2>&1 || true
    "$ADB" shell ime set "$IME_ID" >/dev/null 2>&1 || true
    if "$ADB" shell settings get secure default_input_method 2>/dev/null | tr -d '\r' | grep -qx "$IME_ID"; then
      break
    fi
    sleep 1
  done
  "$ADB" shell settings put secure enabled_input_methods "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" shell settings put secure default_input_method "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" shell settings put secure show_ime_with_hard_keyboard 1 >/dev/null 2>&1 || true
}

wait_keyboard() {
  for i in $(seq 1 30); do
    IME_DUMP=$("$ADB" shell dumpsys input_method 2>/dev/null || true)
    if echo "$IME_DUMP" | grep -Eq 'mInputShown=true|mIsInputViewShown=true' && echo "$IME_DUMP" | grep -q "$PACKAGE"; then
      return 0
    fi
    sleep 1
  done
  echo "keyboard did not become visible" >&2
  return 1
}

tap_text() {
  local text="$1" timeout="${2:-20}" coords
  if ! coords=$(python3 "$UI" wait "$text" "$timeout"); then
    echo "UI text not found: $text" >&2
    "$ADB" shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
    "$ADB" shell cat /sdcard/window.xml > "$OUT/ui-fail-$(echo "$text" | tr ' /' '__').xml" 2>/dev/null || true
    screenshot "fail-$(echo "$text" | tr ' /' '__')"
    return 1
  fi
  "$ADB" shell input tap $coords
  sleep 1
}

tap_exact() {
  local text="$1" timeout="${2:-20}" coords
  if ! coords=$(python3 "$UI" wait_exact "$text" "$timeout"); then
    echo "UI exact text not found: $text" >&2
    "$ADB" shell uiautomator dump /sdcard/window.xml >/dev/null 2>&1 || true
    "$ADB" shell cat /sdcard/window.xml > "$OUT/ui-fail-$(echo "$text" | tr ' /' '__').xml" 2>/dev/null || true
    screenshot "fail-$(echo "$text" | tr ' /' '__')"
    return 1
  fi
  "$ADB" shell input tap $coords
  sleep 1
}

scroll_tap() {
  local text="$1" coords
  for i in $(seq 1 8); do
    if coords=$(python3 "$UI" wait "$text" 2); then
      "$ADB" shell input tap $coords
      sleep 1
      return 0
    fi
    "$ADB" shell input swipe 720 2400 720 900 300
    sleep 1
  done
  echo "UI text not found after scrolling: $text" >&2
  screenshot "fail-scroll-$(echo "$text" | tr ' /' '__')"
  return 1
}
scroll_find() {
  local text="$1"
  for i in $(seq 1 8); do
    if python3 "$UI" has "$text" 2; then
      return 0
    fi
    "$ADB" shell input swipe 720 2400 720 900 300
    sleep 1
  done
  echo "UI text not found after scrolling: $text" >&2
  screenshot "fail-scroll-$(echo "$text" | tr ' /' '__')"
  return 1
}
ime_top() {
  "$ADB" shell dumpsys window windows 2>/dev/null | tr -d '\r' | grep -o 'ITYPE_IME, mFrame=\[[0-9]*,[0-9]*\]' | head -n 1 | sed -n 's/.*,\([0-9]*\)\]/\1/p'
}

fail() {
  echo "$1" >&2
  save_logs
  exit 1
}

warmup_keyboard() {
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-warmup.log" 2>&1 || true
  if ! wait_keyboard; then
    enable_ime
    "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
    sleep 1
    "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-warmup.log" 2>&1 || true
    wait_keyboard || fail "keyboard not visible during warm-up"
  fi
  sleep 1
  "$ADB" shell input keyevent KEYCODE_BACK
  sleep 1
}

# 1. Install the old-key debug build (same shared.keystore as build 40).
"$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
"$ADB" install -r "$DEBUG_APK" > "$OUT/install-debug.log" 2>&1 || fail "debug APK install failed"
enable_ime
warmup_keyboard

# 2. Add a personal word: Text Prediction -> Personal dictionary -> Add.
"$ADB" shell am start -S -W -n "$SETTINGS" > "$OUT/start-settings-debug.log" 2>&1 || true
sleep 2
tap_text "Text Prediction" || fail "Text Prediction not found"
scroll_tap "Personal dictionary" || fail "Personal dictionary not found"
tap_text "English (United States)" || fail "English (United States) not found"
tap_exact "Add" || fail "Add word item not found"
if coords=$(python3 "$UI" class "EditText" 5); then
  "$ADB" shell input tap $coords
else
  tap_text "Type a word" || fail "word field not found"
fi
sleep 0.5
"$ADB" shell input text "$WORD"
sleep 0.5
tap_exact "OK" || fail "OK button not found"
sleep 1
python3 "$UI" has "$WORD" 10 || fail "personal word not listed after adding"
screenshot "02-word-added"

# 3. Change a setting: Text Prediction -> Quick prediction insert on.
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
scroll_tap "Quick prediction insert" || fail "Quick prediction insert not found"
sleep 1
screenshot "01-setting-changed"
CHECKED=$(python3 "$UI" checked "Quick prediction insert" 5) || CHECKED="unknown"
echo "quick prediction insert checked after toggle: $CHECKED"
[ "$CHECKED" = "true" ] || fail "setting did not turn on"

# 4. Add a clipboard item: type text in the test box, select it, copy.
"$ADB" shell am start -W --activity-clear-top -n "$ACTIVITY" > "$OUT/start-textedit.log" 2>&1 || true
wait_keyboard || fail "keyboard not visible for clipboard test"
"$ADB" shell input text "$CLIP"
sleep 1
if coords=$(python3 "$UI" class_left "EditText" 5); then
  "$ADB" shell input swipe $coords $coords 900
else
  "$ADB" shell input swipe 200 168 200 168 900
fi
sleep 1
"$ADB" shell input keyevent KEYCODE_COPY
sleep 1
screenshot "03-clipboard-copied"

# 5. Export the backup.
"$ADB" shell am start -S -W -n "$SETTINGS" > "$OUT/start-settings-export.log" 2>&1 || true
sleep 2
scroll_tap "Miscellaneous" || fail "Miscellaneous not found"
tap_text "Export configuration" || fail "Export configuration not found"
tap_exact "Save" 20 || fail "Save button not found in export picker"
sleep 8
screenshot "04-exported"
BACKUP_PATH=$("$ADB" shell 'ls /sdcard/Download/*.backup /sdcard/Documents/*.backup /sdcard/*.backup 2>/dev/null' | tr -d '\r' | head -n 1)
if [ -z "$BACKUP_PATH" ]; then
  BACKUP_PATH=$("$ADB" shell 'find /sdcard -name "*.backup" 2>/dev/null' | tr -d '\r' | head -n 1)
fi
[ -n "$BACKUP_PATH" ] || fail "backup file not found on device"
BACKUP_NAME=$(basename "$BACKUP_PATH")
echo "exported backup: $BACKUP_PATH"
"$ADB" pull "$BACKUP_PATH" "$OUT/backup.zip" > "$OUT/pull-backup.log" 2>&1 || fail "could not pull backup"
unzip -l "$OUT/backup.zip" > "$OUT/backup-contents.txt"
unzip -p "$OUT/backup.zip" sharedPreferences.json > "$OUT/backup-sharedprefs.json"
unzip -p "$OUT/backup.zip" userdictionary.json > "$OUT/backup-userdictionary.json"
unzip -p "$OUT/backup.zip" clipboard.json > "$OUT/backup-clipboard.json"
python3 - "$OUT/backup-sharedprefs.json" <<'PY' || fail "setting missing from backup"
import json, sys
data = json.load(open(sys.argv[1]))
assert data.get("pref_quick_prediction_insert", {}).get("v") is True, data.get("pref_quick_prediction_insert")
PY
python3 - "$OUT/backup-userdictionary.json" "$WORD" <<'PY' || fail "personal word missing from backup"
import json, sys
words = [w.get("word") for w in json.load(open(sys.argv[1]))]
assert sys.argv[2] in words, words
PY
python3 - "$OUT/backup-clipboard.json" "$CLIP" <<'PY' || fail "clipboard item missing from backup"
import json, sys
entries = json.load(open(sys.argv[1]))
texts = [e.get("text") or "" for e in entries]
assert any(sys.argv[2] in t for t in texts), texts
PY
echo "backup contains the setting, personal word and clipboard item"

# 6. Uninstall the debug build and check whether the personal dictionary survives.
"$ADB" uninstall "$PACKAGE" > "$OUT/uninstall-debug.log" 2>&1 || true
"$ADB" shell content query --uri content://user_dictionary/words > "$OUT/user-dictionary-after-uninstall.txt" 2>&1 || true
if grep -q "$WORD" "$OUT/user-dictionary-after-uninstall.txt"; then
  echo "personal dictionary survived uninstall (stored by Android)"
else
  echo "personal dictionary not readable or not present after uninstall"
fi

# 7. Install the release variant (signed with the temporary CI key).
"$ADB" install -r "$RELEASE_APK" > "$OUT/install-release.log" 2>&1 || fail "release APK install failed"
enable_ime
warmup_keyboard

# 8. Import the backup.
"$ADB" shell am start -S -W -n "$SETTINGS" > "$OUT/start-settings-import.log" 2>&1 || true
sleep 2
scroll_tap "Miscellaneous" || fail "Miscellaneous not found after release install"
tap_text "Import configuration" || fail "Import configuration not found"
if ! python3 "$UI" has_text "FUTOKeyboardSettings" 10; then
  tap_text "Show roots" 3 || tap_text "Open navigation drawer" 3 || true
  sleep 1
  tap_text "Downloads" 5 || true
  sleep 1
  python3 "$UI" has_text "FUTOKeyboardSettings" 10 || fail "backup file not found in import picker"
fi
echo "backup file is listed in the import picker"
screenshot "04b-import-picker"
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
# DocumentsUI item taps are unreliable on the emulator, so hand the same
# backup file to ImportResourceActivity through its MediaStore URI.
"$ADB" shell "content query --uri content://media/external/file --projection _id:_display_name --where \"_display_name LIKE 'FUTOKeyboardSettings%'\"" > "$OUT/media-query.txt" 2>&1 || true
MEDIA_ID=$(tr -d '\r' < "$OUT/media-query.txt" | grep -F "$BACKUP_NAME" | sed -n 's/.*_id=\([0-9]*\).*/\1/p' | head -n 1)
[ -n "$MEDIA_ID" ] || fail "backup file not found in MediaStore"
echo "backup file MediaStore id: $MEDIA_ID"
"$ADB" shell am start -W -a android.intent.action.VIEW -d "content://media/external/file/$MEDIA_ID" --grant-read-uri-permission -n "$PACKAGE/org.futo.inputmethod.latin.uix.ImportResourceActivity" > "$OUT/start-import-activity.log" 2>&1 || true
tap_exact "Import" 20 || fail "Import confirm button not found"
sleep 10
screenshot "05-imported"

# 9. Verify the personal word, setting and clipboard item came back.
"$ADB" shell am start -S -W -n "$SETTINGS" > "$OUT/start-settings-verify.log" 2>&1 || true
sleep 2
tap_text "Text Prediction" || fail "Text Prediction not found after import"
scroll_tap "Personal dictionary" || fail "Personal dictionary not found after import"
tap_text "English (United States)" || fail "English (United States) not found after import"
python3 "$UI" has "$WORD" 10 || fail "personal word not restored"
screenshot "07-word-restored"

"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
scroll_find "Quick prediction insert" || fail "Quick prediction insert not found after import"
CHECKED=$(python3 "$UI" checked "Quick prediction insert" 10) || CHECKED="unknown"
echo "quick prediction insert checked after import: $CHECKED"
[ "$CHECKED" = "true" ] || fail "setting not restored"
screenshot "06-setting-restored"

"$ADB" shell am start -W --activity-clear-top -n "$ACTIVITY" > "$OUT/start-textedit-verify.log" 2>&1 || true
wait_keyboard || fail "keyboard not visible for clipboard verification"
IME_TOP=$(ime_top)
if [ -z "$IME_TOP" ]; then IME_TOP=2157; fi
"$ADB" shell input tap 50 $((IME_TOP + 60))
sleep 1
screenshot "08-action-bar"
"$ADB" shell input tap 1029 $((IME_TOP - 67))
sleep 1
screenshot "08b-clipboard-manager"
ACTION_TOP=$(ime_top)
if [ -z "$ACTION_TOP" ]; then ACTION_TOP=$((IME_TOP - 133)); fi
"$ADB" shell input tap 1066 $((ACTION_TOP + 133 + 147))
sleep 2
screenshot "09-clipboard-restored"
python3 "$UI" has "$CLIP" 10 || fail "clipboard item not restored"

echo "backup restore verified: setting, personal word and clipboard item all came back"
