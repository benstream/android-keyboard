#!/usr/bin/env bash
set -u

SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK_ROOT" ]; then
  echo "ANDROID_HOME/ANDROID_SDK_ROOT is not set" >&2
  exit 1
fi

ADB="$SDK_ROOT/platform-tools/adb"
EMULATOR="$SDK_ROOT/emulator/emulator"
SDKMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/sdkmanager"
AVDMANAGER="$SDK_ROOT/cmdline-tools/latest/bin/avdmanager"

PACKAGE="io.github.benstream.benboard"
IME_ID="$PACKAGE/org.futo.inputmethod.latin.LatinIME"
ACTIVITY="$PACKAGE/org.futo.inputmethod.latin.uix.TextEditPopupActivity"

OUT="screenshots"
mkdir -p "$OUT"

# Coordinates for 1440x3120 at density 560 with gesture navigation.
# These y values sit inside the same key rows for gesture nav bar heights
# between 24 dp and 48 dp, covering both the phone measurements and the emulator.
SHIFT_X=84
SHIFT_Y=2730
BOTTOM_Y=2900
SYMBOLS_ROW2_Y=2730
SYMBOLS_BOTTOM_Y=2900
KEY_123_X=62
PERIOD_X=1142
SYMBOLS_PAGE2_X=62
ABC_X=84

EMULATOR_PID=""
cleanup() {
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

echo no | "$AVDMANAGER" create avd -n benboard -k "system-images;android-30;google_apis;x86_64" --force > "$OUT/avd-create.log" 2>&1

"$EMULATOR" -avd benboard -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data -accel on -memory 4096 -partition-size 4096 > "$OUT/emulator.log" 2>&1 &
EMULATOR_PID=$!

if ! timeout 180 "$ADB" wait-for-device; then
  echo "adb wait-for-device timed out" >&2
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

"$ADB" shell wm size 1440x3120
"$ADB" shell wm density 560
"$ADB" shell settings put global window_animation_scale 0
"$ADB" shell settings put global transition_animation_scale 0
"$ADB" shell settings put global animator_duration_scale 0
"$ADB" shell settings put secure navigation_mode 2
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
  "$ADB" shell ime enable "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" shell ime set "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" shell settings put secure enabled_input_methods "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" shell settings put secure default_input_method "$IME_ID" >/dev/null 2>&1 || true
  "$ADB" logcat -c >/dev/null 2>&1 || true
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-$label.log" 2>&1 || true
  for i in $(seq 1 30); do
    if "$ADB" shell dumpsys input_method 2>/dev/null | grep -q 'mInputShown=true'; then
      if "$ADB" shell dumpsys input_method 2>/dev/null | grep -q "$PACKAGE"; then
        echo "Keyboard visible for $label"
        "$ADB" shell ime list -s > "$OUT/ime-list.txt" 2>&1 || true
        return 0
      fi
    fi
    sleep 1
  done
  echo "Keyboard did not become visible for $label" >&2
  "$ADB" shell dumpsys input_method > "$OUT/input-method-$label.txt" 2>&1 || true
  "$ADB" logcat -d -v threadtime > "$OUT/logcat-$label.txt" 2>&1 || true
  return 1
}

APK="dist/benboard.apk"
if ! try_apk "$APK" arm64; then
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
"$ADB" exec-out screencap -p > "$OUT/01-first-open-immediate.png"
sleep 5
"$ADB" exec-out screencap -p > "$OUT/02-first-open-5s.png"

"$ADB" exec-out screencap -p > "$OUT/03-shift-off.png"

"$ADB" shell input tap "$SHIFT_X" "$SHIFT_Y"
sleep 1
"$ADB" exec-out screencap -p > "$OUT/04-shift-on.png"

"$ADB" shell "input tap $SHIFT_X $SHIFT_Y; input tap $SHIFT_X $SHIFT_Y"
sleep 1
"$ADB" exec-out screencap -p > "$OUT/05-caps-lock.png"

"$ADB" shell input tap "$KEY_123_X" "$BOTTOM_Y"
sleep 1
"$ADB" exec-out screencap -p > "$OUT/06-symbols-page-1.png"

"$ADB" shell input tap "$SYMBOLS_PAGE2_X" "$SYMBOLS_ROW2_Y"
sleep 1
"$ADB" exec-out screencap -p > "$OUT/07-symbols-page-2.png"

"$ADB" shell input tap "$ABC_X" "$SYMBOLS_BOTTOM_Y"
sleep 1

"$ADB" shell input swipe "$PERIOD_X" "$BOTTOM_Y" "$PERIOD_X" "$BOTTOM_Y" 1500 &
SWIPE_PID=$!
sleep 0.8
"$ADB" exec-out screencap -p > "$OUT/08-period-held.png"
wait "$SWIPE_PID" || true
sleep 0.5

"$ADB" logcat -d -v threadtime > "$OUT/logcat.txt" 2>&1 || true
"$ADB" shell dumpsys input_method > "$OUT/input_method.txt" 2>&1 || true
"$ADB" shell dumpsys window windows > "$OUT/window-windows.txt" 2>&1 || true
"$ADB" shell wm size > "$OUT/wm-size.txt" 2>&1 || true
"$ADB" shell wm density > "$OUT/wm-density.txt" 2>&1 || true

ls -lh "$OUT"
