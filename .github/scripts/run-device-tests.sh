#!/usr/bin/env bash
# Runs the tests in device-tests/ inside the benboard app on an emulator, with speech made by espeak-ng.
# Usage: run-device-tests.sh <benboard.apk> <device-tests.apk> <folder for logs> [asr4all model [screens folder]]
# With a model it only runs Asr4AllTest, which needs an x86_64 build. Without one it runs the others.
# With a screens folder it also captures the asr4all settings screens before the emulator stops.
set -euo pipefail

APK="$1"
TEST_APK="$2"
OUT="$3"
MODEL="${4:-}"
SCREENS="${5:-}"
ASR4ALL_TEST=io.github.benstream.benboard.devicetests.Asr4AllTest
SDK="${ANDROID_HOME:?}"
ADB="$SDK/platform-tools/adb"
IMAGE="system-images;android-30;google_apis;x86_64"
FOLDER=/data/local/tmp/benboard-tests
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$OUT" "$ANDROID_AVD_HOME"

sudo apt-get install -yq espeak-ng ffmpeg > /dev/null
echo "Could you please check whether the blue folder is still on my desk? I think I left it next to the printer." > "$OUT/speech.txt"
espeak-ng -v en-us -s 150 -w "$OUT/speech.wav" -f "$OUT/speech.txt"
ffmpeg -loglevel error -y -i "$OUT/speech.wav" -ar 16000 -ac 1 -f s16le "$OUT/speech.raw"

yes | "$SDK/cmdline-tools/latest/bin/sdkmanager" --licenses > /dev/null || true
"$SDK/cmdline-tools/latest/bin/sdkmanager" platform-tools emulator "$IMAGE" > /dev/null
[ -e /dev/kvm ] && sudo chmod 666 /dev/kvm
echo no | "$SDK/cmdline-tools/latest/bin/avdmanager" create avd -n device-tests -k "$IMAGE" --force > /dev/null
"$SDK/emulator/emulator" -avd device-tests -no-window -no-audio -no-boot-anim -no-snapshot \
  -gpu swiftshader_indirect -memory 4096 -partition-size 4096 > "$OUT/emulator.log" 2>&1 &

cleanup() {
  timeout 30 "$ADB" logcat -d -v threadtime > "$OUT/logcat.txt" 2>&1 || true
  timeout 30 "$ADB" emu kill > /dev/null 2>&1 || true
}
trap cleanup EXIT

timeout 300 "$ADB" wait-for-device shell 'until [ "$(getprop sys.boot_completed)" = 1 ]; do sleep 1; done'

"$ADB" install -r "$APK"
"$ADB" install -r "$TEST_APK"
"$ADB" shell mkdir -p "$FOLDER"
"$ADB" push "$OUT/speech.raw" "$OUT/speech.txt" "$FOLDER/"
TESTS=(-e notClass "$ASR4ALL_TEST")
if [ -n "$MODEL" ]; then
  "$ADB" push "$MODEL" "$FOLDER/asr4all.gguf"
  TESTS=(-e class "$ASR4ALL_TEST")
fi

RUNNER=$("$ADB" shell pm list instrumentation | tr -d '\r' | sed -n 's/^instrumentation:\(.*devicetests[^ ]*\) .*/\1/p')
"$ADB" shell am instrument -w "${TESTS[@]}" "$RUNNER" | tee "$OUT/result.txt"
"$ADB" logcat -d -s DeviceTests:I | tee -a "${GITHUB_STEP_SUMMARY:-/dev/null}"
grep -q '^OK (' "$OUT/result.txt"
if [ -n "$SCREENS" ] && [ -n "$MODEL" ]; then
  bash "$(dirname "$0")/capture-asr4all-screens.sh" "$MODEL" "$SCREENS"
fi
