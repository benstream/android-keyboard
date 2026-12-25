#!/usr/bin/env bash
set -u

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_ROOT" ]; then
  echo "ANDROID_HOME/ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi

ADB="$SDK_ROOT/platform-tools/adb"
export ADB
EMULATOR="$SDK_ROOT/emulator/emulator"
SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
AVDMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/avdmanager"

PACKAGE="io.github.benstream.benboard"
IME_ID="$PACKAGE/org.futo.inputmethod.latin.LatinIME"
ACTIVITY="$PACKAGE/org.futo.inputmethod.latin.uix.TextEditPopupActivity"

OUT="screenshots"
mkdir -p "$OUT"
SKIP_STATE_CHECKS="${BENBOARD_SKIP_STATE_CHECKS:-0}"
UI=".github/scripts/ui_helper.py"

export ANDROID_USER_HOME="$HOME/.android"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"

# Coordinates for 1440x3120 at density 560 on the emulator.
SHIFT_X=84
SHIFT_Y=2859
BOTTOM_Y=3028
SYMBOLS_ROW2_Y=2859
SYMBOLS_BOTTOM_Y=3028
KEY_123_X=62
PERIOD_X=1142
SYMBOLS_PAGE2_X=62
ABC_X=84

EMULATOR_PID=""
mark_step() {
  "$ADB" shell log -t BENBOARD_STEP "$1" >/dev/null 2>&1 || true
}
save_logs() {
  "$ADB" logcat -d -v threadtime > "$OUT/logcat.txt" 2>&1 || true
  "$ADB" shell dumpsys input_method > "$OUT/input_method.txt" 2>&1 || true
  "$ADB" shell dumpsys window windows > "$OUT/window-windows.txt" 2>&1 || true
  "$ADB" shell wm size > "$OUT/wm-size.txt" 2>&1 || true
  "$ADB" shell wm density > "$OUT/wm-density.txt" 2>&1 || true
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
  ls -l /dev/kvm > "$OUT/kvm.txt" 2>&1 || true
else
  echo "/dev/kvm not present" > "$OUT/kvm.txt"
fi

if ! printf 'no\n' | "$AVDMANAGER" create avd -n benboard -k "system-images;android-30;google_apis;x86_64" --force > "$OUT/avd-create.log" 2>&1; then
  echo "avdmanager failed to create the AVD" >&2
  cat "$OUT/avd-create.log" >&2
  exit 1
fi
"$AVDMANAGER" list avd > "$OUT/avd-list.txt" 2>&1 || true
CONFIG="$ANDROID_AVD_HOME/benboard.avd/config.ini"
if [ -f "$CONFIG" ]; then
  sed -i -E 's/^hw\.lcd\.width=.*/hw.lcd.width=1440/; s/^hw\.lcd\.height=.*/hw.lcd.height=3120/; s/^hw\.lcd\.density=.*/hw.lcd.density=560/; s/^skin\.name=.*/skin.name=1440x3120/; s/^skin\.path=.*/skin.path=_no_skin/' "$CONFIG"
  grep -q '^hw\.lcd\.width=' "$CONFIG" || echo 'hw.lcd.width=1440' >> "$CONFIG"
  grep -q '^hw\.lcd\.height=' "$CONFIG" || echo 'hw.lcd.height=3120' >> "$CONFIG"
  grep -q '^hw\.lcd\.density=' "$CONFIG" || echo 'hw.lcd.density=560' >> "$CONFIG"
  grep -q '^skin\.name=' "$CONFIG" || echo 'skin.name=1440x3120' >> "$CONFIG"
  grep -q '^skin\.path=' "$CONFIG" || echo 'skin.path=_no_skin' >> "$CONFIG"
fi
if [ ! -f "$ANDROID_AVD_HOME/benboard.ini" ]; then
  echo "AVD ini was not created in $ANDROID_AVD_HOME" >&2
  cat "$OUT/avd-create.log" >&2
  cat "$OUT/avd-list.txt" >&2
  exit 1
fi
"$EMULATOR" -list-avds > "$OUT/emulator-list-avds.txt" 2>&1 || true
if ! grep -qx benboard "$OUT/emulator-list-avds.txt"; then
  echo "emulator -list-avds does not list benboard" >&2
  cat "$OUT/emulator-list-avds.txt" >&2
  exit 1
fi

"$EMULATOR" -avd benboard -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data -accel on -memory 4096 -partition-size 4096 > "$OUT/emulator.log" 2>&1 &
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
WM_SIZE_OUTPUT=$("$ADB" shell wm size | tr -d '\r')
if ! echo "$WM_SIZE_OUTPUT" | grep -q '1440x3120'; then
  echo "wm size did not report 1440x3120: $WM_SIZE_OUTPUT" >&2
  exit 1
fi
WM_DENSITY_OUTPUT=$("$ADB" shell wm density | tr -d '\r')
if ! echo "$WM_DENSITY_OUTPUT" | grep -q '560'; then
  echo "wm density did not report 560: $WM_DENSITY_OUTPUT" >&2
  exit 1
fi
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell settings put secure navigation_mode 2
"$ADB" shell settings put secure show_ime_with_hard_keyboard 1
"$ADB" shell cmd overlay enable com.android.internal.systemui.navbar.gestural >/dev/null 2>&1 || true
"$ADB" shell cmd overlay disable com.android.internal.systemui.navbar.threebutton >/dev/null 2>&1 || true
"$ADB" shell cmd overlay disable com.android.internal.systemui.navbar.twobutton >/dev/null 2>&1 || true
"$ADB" shell svc power stayon true >/dev/null 2>&1 || true
"$ADB" shell input keyevent 82 >/dev/null 2>&1 || true
"$ADB" shell wm dismiss-keyguard >/dev/null 2>&1 || true
sleep 3

{
  echo "wm size: $("$ADB" shell wm size | tr -d '\r')"
  echo "wm density: $("$ADB" shell wm density | tr -d '\r')"
  echo "navigation_mode: $("$ADB" shell settings get secure navigation_mode | tr -d '\r')"
  echo "default_input_method: $("$ADB" shell settings get secure default_input_method | tr -d '\r')"
} > "$OUT/device-info.txt"

tap_text() {
  local text="$1" timeout="${2:-20}" coords
  if ! coords=$(python3 "$UI" wait_text "$text" "$timeout"); then
    echo "UI text not found: $text" >&2
    return 1
  fi
  "$ADB" shell input tap $coords
  sleep 1
}

scroll_tap() {
  local text="$1" coords
  for i in $(seq 1 8); do
    if coords=$(python3 "$UI" wait_text "$text" 2); then
      "$ADB" shell input tap $coords
      sleep 1
      return 0
    fi
    "$ADB" shell input swipe 720 2400 720 900 300
    sleep 1
  done
  echo "UI text not found after scrolling: $text" >&2
  return 1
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

wait_keyboard_visible() {
  local label="$1"
  for i in $(seq 1 30); do
    IME_DUMP=$("$ADB" shell dumpsys input_method 2>/dev/null || true)
    if echo "$IME_DUMP" | grep -Eq 'mInputShown=true|mIsInputViewShown=true'; then
      if echo "$IME_DUMP" | grep -q "$PACKAGE"; then
        echo "Keyboard visible for $label"
        "$ADB" shell ime list -s > "$OUT/ime-list.txt" 2>&1 || true
        return 0
      fi
    fi
    sleep 1
  done
  return 1
}

try_apk() {
  local apk="$1"
  local label="$2"
  echo "Trying $label APK: $apk"
  "$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
  if ! "$ADB" install -r "$apk" > "$OUT/install-$label.log" 2>&1; then
    echo "Install failed for $label" >&2
    cat "$OUT/install-$label.log" >&2
    return 1
  fi
  enable_ime
  "$ADB" logcat -c >/dev/null 2>&1 || true
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-$label.log" 2>&1 || true
  if wait_keyboard_visible "$label"; then
    return 0
  fi
  echo "Keyboard did not become visible for $label, retrying" >&2
  enable_ime
  "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
  sleep 1
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-$label.log" 2>&1 || true
  if wait_keyboard_visible "$label"; then
    return 0
  fi
  echo "Keyboard did not become visible for $label" >&2
  "$ADB" shell dumpsys input_method > "$OUT/input-method-$label.txt" 2>&1 || true
  "$ADB" logcat -d -v threadtime > "$OUT/logcat-$label.txt" 2>&1 || true
  return 1
}

APK="${BENBOARD_APK:-dist/benboard.apk}"
APK_LABEL="${BENBOARD_APK_LABEL:-arm64}"
if ! try_apk "$APK" "$APK_LABEL"; then
  if [ -n "${BENBOARD_APK:-}" ]; then
    echo "Provided APK failed on emulator: $APK" >&2
    exit 1
  fi
  echo "arm64 APK failed on emulator; building x86_64 fallback APK"
  "$ADB" logcat -d -v threadtime > "$OUT/logcat-arm64-failure.txt" 2>&1 || true
  yes | "$SDKMANAGER" --licenses > /dev/null 2>&1 || true
  "$SDKMANAGER" "platforms;android-37.1" "build-tools;37.0.0" "ndk;28.2.13676358" "cmake;3.22.1" > "$OUT/sdkmanager-build.log" 2>&1
  BENBOARD_ABI=x86_64 ./gradlew assembleSwiftkeyDebug --stacktrace > "$OUT/gradle-x86_64.log" 2>&1
  APK_X86=$(ls build/outputs/apk/swiftkey/debug/*.apk | head -n 1)
  if ! try_apk "$APK_X86" x86_64; then
    echo "x86_64 fallback APK also failed on emulator" >&2
    exit 1
  fi
fi

sleep 0.2
mark_step "01-first-open-immediate"
"$ADB" exec-out screencap -p > "$OUT/01-first-open-immediate.png"
sleep 5
mark_step "02-first-open-5s"
"$ADB" exec-out screencap -p > "$OUT/02-first-open-5s.png"

# The empty box starts with automatic shift, so name that state first.
mark_step "03-first-open-auto-shift"
"$ADB" exec-out screencap -p > "$OUT/03-first-open-auto-shift.png"

# Tap Shift once to turn automatic shift off.
"$ADB" shell input tap "$SHIFT_X" "$SHIFT_Y"
sleep 1
mark_step "04-shift-off"
"$ADB" exec-out screencap -p > "$OUT/04-shift-off.png"

# Tap Shift again to turn it on manually.
"$ADB" shell input tap "$SHIFT_X" "$SHIFT_Y"
sleep 1
mark_step "05-shift-on"
"$ADB" exec-out screencap -p > "$OUT/05-shift-on.png"

# Long-pressing Shift triggers its first more-key, Caps Lock.
"$ADB" shell input swipe "$SHIFT_X" "$SHIFT_Y" "$SHIFT_X" "$SHIFT_Y" 2000
sleep 1
mark_step "06-caps-lock"
"$ADB" exec-out screencap -p > "$OUT/06-caps-lock.png"

"$ADB" shell input tap "$KEY_123_X" "$BOTTOM_Y"
sleep 1
mark_step "07-symbols-page-1"
"$ADB" exec-out screencap -p > "$OUT/07-symbols-page-1.png"

"$ADB" shell input tap "$SYMBOLS_PAGE2_X" "$SYMBOLS_ROW2_Y"
sleep 1
mark_step "08-symbols-page-2"
"$ADB" exec-out screencap -p > "$OUT/08-symbols-page-2.png"

"$ADB" shell input tap "$ABC_X" "$SYMBOLS_BOTTOM_Y"
sleep 1

"$ADB" shell input swipe "$PERIOD_X" "$BOTTOM_Y" "$PERIOD_X" "$BOTTOM_Y" 1500 &
SWIPE_PID=$!
sleep 0.8
mark_step "09-period-held"
"$ADB" exec-out screencap -p > "$OUT/09-period-held.png"
wait "$SWIPE_PID" || true
sleep 0.5

# Warm up suggestions by typing a word, then clear the box, close it, reopen it, and wait 3s.
"$ADB" shell input tap 854 2691
"$ADB" shell input tap 350 2522
"$ADB" shell input tap 1286 2691
"$ADB" shell input tap 1286 2691
"$ADB" shell input tap 1214 2522
sleep 5
mark_step "10-hello-typed"
"$ADB" exec-out screencap -p > "$OUT/10-hello-typed.png"
"$ADB" shell input keyevent KEYCODE_MOVE_END
for i in 1 2 3 4 5 6; do
  "$ADB" shell input keyevent KEYCODE_DEL
done
sleep 3
mark_step "11-hello-deleted-3s"
"$ADB" exec-out screencap -p > "$OUT/11-hello-deleted-3s.png"
sleep 0.5
"$ADB" shell input keyevent KEYCODE_BACK
sleep 0.5
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1
"$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-reopen.log" 2>&1 || true
for i in $(seq 1 30); do
  IME_DUMP=$("$ADB" shell dumpsys input_method 2>/dev/null || true)
  if echo "$IME_DUMP" | grep -Eq 'mInputShown=true|mIsInputViewShown=true' && echo "$IME_DUMP" | grep -q "$PACKAGE"; then
    break
  fi
  sleep 1
done
sleep 3
mark_step "12-reopen-after-suggestions-3s"
"$ADB" exec-out screencap -p > "$OUT/12-reopen-after-suggestions-3s.png"

"$ADB" shell am start -W -n "$PACKAGE/org.futo.inputmethod.latin.uix.settings.SettingsActivity" > "$OUT/start-settings.log" 2>&1 || true
sleep 2
mark_step "13-settings"
"$ADB" exec-out screencap -p > "$OUT/13-settings.png"

# Turn off "Auto-stop on silence" so the voice window stays open long enough
# to be captured on the silent emulator.
if tap_text "Voice Input" 10; then
  if scroll_tap "Auto-stop on silence" 10; then
    STATE=$(python3 "$UI" checked "Auto-stop on silence" 5 || true)
    echo "auto-stop on silence after tap: $STATE"
    if [ "$STATE" = "true" ]; then
      tap_text "Auto-stop on silence" 5 || true
      STATE=$(python3 "$UI" checked "Auto-stop on silence" 5 || true)
      echo "auto-stop on silence after second tap: $STATE"
    fi
  fi
  "$ADB" shell input keyevent KEYCODE_BACK
  sleep 1
fi
"$ADB" shell input keyevent KEYCODE_BACK
sleep 1

"$ADB" shell pm grant "$PACKAGE" android.permission.RECORD_AUDIO >/dev/null 2>&1 || true
"$ADB" shell am start -W --activity-clear-top -n "$ACTIVITY" > "$OUT/start-voice.log" 2>&1 || true
for i in $(seq 1 30); do
  IME_DUMP=$("$ADB" shell dumpsys input_method 2>/dev/null || true)
  if echo "$IME_DUMP" | grep -Eq 'mInputShown=true|mIsInputViewShown=true' && echo "$IME_DUMP" | grep -q "$PACKAGE"; then
    break
  fi
  sleep 1
done
sleep 1
"$ADB" shell input motionevent DOWN 318 3028
sleep 0.6
"$ADB" shell input motionevent MOVE 318 2900
sleep 0.05
"$ADB" shell input motionevent MOVE 318 2800
sleep 0.05
"$ADB" shell input motionevent MOVE 318 2700
sleep 0.8
"$ADB" exec-out screencap -p > "$OUT/14-voice-window.png"
mark_step "14-voice-window"
"$ADB" shell input motionevent UP 318 2700
sleep 0.5
"$ADB" shell input keyevent KEYCODE_BACK
sleep 0.5
mark_step "END"

save_logs
if grep -q 'Failed to load element' "$OUT/logcat.txt"; then
  echo "FUTO layout error detected in logcat:" >&2
  grep 'Failed to load element' "$OUT/logcat.txt" >&2 || true
  exit 1
fi
grep 'Time taken for suggestions update' "$OUT/logcat.txt" > "$OUT/time-taken.txt" || true

state_between() {
  local start="$1"
  local end="$2"
  awk -v s="BENBOARD_STEP: $start" -v e="BENBOARD_STEP: $end" '
    index($0, s) {flag=1; next}
    index($0, e) {flag=0}
    flag && /KeyboardState/ {print}
  ' "$OUT/logcat.txt"
}
require_state() {
  if [ "$SKIP_STATE_CHECKS" = "1" ]; then
    return 0
  fi
  local start="$1"
  local end="$2"
  local pattern="$3"
  local state
  state=$(state_between "$start" "$end")
  if ! echo "$state" | grep -q "$pattern"; then
    echo "Expected KeyboardState '$pattern' between $start and $end" >&2
    echo "$state" >&2
    exit 1
  fi
}
require_state "03-first-open-auto-shift" "04-shift-off" "page=Base"
require_state "04-shift-off" "05-shift-on" "page=ManuallyShifted"
require_state "05-shift-on" "06-caps-lock" "code=capslock"
require_state "06-caps-lock" "07-symbols-page-1" "kind=Symbols, page=Base"
require_state "07-symbols-page-1" "08-symbols-page-2" "kind=Symbols, page=ManuallyShifted"
require_state "08-symbols-page-2" "09-period-held" "kind=Alphabet0"

check_different() {
  local a="$1"
  local b="$2"
  if [ ! -s "$OUT/$a" ] || [ ! -s "$OUT/$b" ]; then
    echo "Missing screenshot for comparison: $a / $b" >&2
    exit 1
  fi
  if cmp -s "$OUT/$a" "$OUT/$b"; then
    echo "Screenshots $a and $b are identical" >&2
    exit 1
  fi
}
check_different 01-first-open-immediate.png 02-first-open-5s.png
check_different 03-first-open-auto-shift.png 04-shift-off.png
check_different 04-shift-off.png 05-shift-on.png
check_different 05-shift-on.png 06-caps-lock.png
check_different 06-caps-lock.png 07-symbols-page-1.png
check_different 07-symbols-page-1.png 08-symbols-page-2.png
check_different 08-symbols-page-2.png 09-period-held.png

ls -lh "$OUT"
