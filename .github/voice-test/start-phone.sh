#!/usr/bin/env bash
# Starts a virtual phone. run.py sends the sound for its microphone through PhoneMicrophone.
set -euo pipefail
OUT=voice-test/results
mkdir -p "$OUT"
export ANDROID_AVD_HOME="$HOME/.android/avd"
mkdir -p "$ANDROID_AVD_HOME"
sudo chmod 666 /dev/kvm

echo no | "$ANDROID_HOME/cmdline-tools/latest/bin/avdmanager" create avd -n voice \
    -k "system-images;android-34;google_apis;x86_64" --force > /dev/null
cat >> "$ANDROID_AVD_HOME/voice.avd/config.ini" << 'EOF'
hw.lcd.width=1440
hw.lcd.height=3120
hw.lcd.density=560
hw.audioInput=yes
hw.audioOutput=yes
hw.keyboard=yes
EOF

nohup "$ANDROID_HOME/emulator/emulator" -avd voice -no-window -no-boot-anim -no-snapshot \
    -wipe-data -gpu swiftshader_indirect -accel on -cores 4 -memory 4096 -partition-size 4096 \
    > "$OUT/emulator.log" 2>&1 &

ADB="$ANDROID_HOME/platform-tools/adb"
timeout 180 "$ADB" wait-for-device
for _ in $(seq 1 150); do
    [ "$("$ADB" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
done
"$ADB" shell wm size 1440x3120
"$ADB" shell wm density 560
for name in window_animation_scale transition_animation_scale animator_duration_scale; do
    "$ADB" shell settings put global $name 0
done
"$ADB" shell settings put secure show_ime_with_hard_keyboard 1
"$ADB" shell cmd overlay enable com.android.internal.systemui.navbar.gestural || true
"$ADB" shell svc power stayon true
"$ADB" shell wm dismiss-keyguard
"$ADB" logcat -G 16M
"$ADB" install -g voice-test/benboard.apk
"$ADB" install -g voice-test/voicebox.apk
for _ in $(seq 1 30); do
    "$ADB" shell ime list -a -s | grep -q io.github.benstream.benboard && break
    sleep 2
done
"$ADB" shell ime enable io.github.benstream.benboard/org.futo.inputmethod.latin.LatinIME
"$ADB" shell ime set io.github.benstream.benboard/org.futo.inputmethod.latin.LatinIME
