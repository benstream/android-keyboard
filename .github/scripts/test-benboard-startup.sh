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
OUT="startup-test"
UI=".github/scripts/ui_helper.py"
AVD_NAME="benboard-startup"
FRESH_RUNS="${BENBOARD_FRESH_RUNS:-25}"
PLAIN_RUNS="${BENBOARD_PLAIN_RUNS:-50}"
SLOW_MS="${BENBOARD_SLOW_MS:-10000}"
EXTRA_WAIT="${BENBOARD_EXTRA_WAIT:-30}"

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

now_ms() {
  date +%s%3N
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
  return 1
}

open_text_box() {
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-textbox.log" 2>&1 || true
  if ! wait_keyboard; then
    enable_ime
    "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
    sleep 1
    "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-textbox.log" 2>&1 || true
    wait_keyboard || return 1
  fi
  return 0
}

settings_visible() {
  python3 "$UI" has "Text Prediction" 2 >/dev/null 2>&1 && return 0
  python3 "$UI" has "Voice Input" 2 >/dev/null 2>&1 && return 0
  "$ADB" shell dumpsys activity activities 2>/dev/null | tr -d '\r' | grep -E 'mResumedActivity|topResumedActivity' | grep -q 'SettingsActivity' && return 0
  return 1
}

RESULTS="$OUT/results.tsv"
printf 'app\ttest\trun\twait_s\tt_s\twall_ms\tstatus\twait_time_ms\ttotal_time_ms\tslow\tscreen_after_extra\tstack_saved\tnote\n' > "$RESULTS"
TEST_START_MS=$(now_ms)

save_stacks() {
  local tag="$1"
  local dir="$OUT/stacks-$tag"
  mkdir -p "$dir"
  "$ADB" root > "$dir/adb-root.txt" 2>&1 || true
  sleep 2
  "$ADB" shell cat /proc/loadavg > "$dir/loadavg.txt" 2>&1 || true
  "$ADB" shell dumpsys cpuinfo > "$dir/cpuinfo.txt" 2>&1 || true
  "$ADB" shell dumpsys activity activities > "$dir/activities.txt" 2>&1 || true
  "$ADB" shell dumpsys window windows > "$dir/window-windows.txt" 2>&1 || true
  "$ADB" shell ps -A > "$dir/ps.txt" 2>&1 || true
  "$ADB" logcat -d -v threadtime > "$dir/logcat.txt" 2>&1 || true
  "$ADB" logcat -d -b crash -v threadtime > "$dir/crash.txt" 2>&1 || true
  screenshot "stuck-$tag"
  local pid
  pid=$("$ADB" shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r')
  echo "pid=$pid" > "$dir/pid.txt"
  if [ -n "$pid" ]; then
    "$ADB" shell kill -3 "$pid" > "$dir/kill-3.txt" 2>&1 || true
    sleep 3
    "$ADB" shell ls -l /data/anr > "$dir/anr-list.txt" 2>&1 || true
    "$ADB" pull /data/anr "$dir/anr" > "$dir/anr-pull.txt" 2>&1 || true
    "$ADB" shell debuggerd -b "$pid" > "$dir/native-stack.txt" 2>&1 || true
  fi
}

run_start() {
  local app="$1" test="$2" run="$3" wait_s="$4" note="$5"
  local tag="${app}-${test}-${run}"
  local start end wall out status wait_time total_time slow screen stack t_s
  start=$(now_ms)
  out=$("$ADB" shell am start -S -W -n "$SETTINGS" 2>&1 | tr -d '\r')
  end=$(now_ms)
  wall=$((end - start))
  t_s=$(( (start - TEST_START_MS) / 1000 ))
  printf '%s\n' "$out" > "$OUT/start-$tag.log"
  status=$(printf '%s\n' "$out" | sed -n 's/^Status: //p' | head -n 1)
  wait_time=$(printf '%s\n' "$out" | sed -n 's/^WaitTime: //p' | head -n 1)
  total_time=$(printf '%s\n' "$out" | sed -n 's/^TotalTime: //p' | head -n 1)
  slow=0
  screen="-"
  stack="-"
  if [ "$wall" -gt "$SLOW_MS" ] || [ "${status:-}" != "ok" ]; then
    slow=1
    echo "SLOW $tag: wall=${wall}ms status=${status:-?} wait=${wait_time:-?}ms total=${total_time:-?}ms"
    screenshot "slow-$tag"
    "$ADB" logcat -d -v threadtime > "$OUT/slow-$tag-logcat.txt" 2>&1 || true
    "$ADB" shell cat /proc/loadavg > "$OUT/slow-$tag-loadavg.txt" 2>&1 || true
    "$ADB" shell dumpsys cpuinfo > "$OUT/slow-$tag-cpuinfo.txt" 2>&1 || true
    sleep "$EXTRA_WAIT"
    if settings_visible; then
      screen="yes"
      screenshot "slow-$tag-after-wait"
    else
      screen="no"
      stack="yes"
      save_stacks "$tag"
    fi
  fi
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
    "$app" "$test" "$run" "$wait_s" "$t_s" "$wall" "${status:-?}" "${wait_time:-?}" "${total_time:-?}" "$slow" "$screen" "$stack" "$note" >> "$RESULTS"
  echo "$tag: t=${t_s}s wait=${wait_s}s wall=${wall}ms status=${status:-?} wait=${wait_time:-?}ms slow=$slow screen=$screen"
}

run_app() {
  local app="$1" apk="$2"
  echo "=== $app: install $apk ==="
  "$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
  if ! "$ADB" install -r "$apk" > "$OUT/install-$app.log" 2>&1; then
    echo "install failed for $app" >&2
    cat "$OUT/install-$app.log" >&2
    exit 1
  fi
  enable_ime

  echo "=== $app: fresh start x$FRESH_RUNS ==="
  local i wait_s note
  for i in $(seq 1 "$FRESH_RUNS"); do
    wait_s=$(( (i - 1) % 12 + 1 ))
    "$ADB" shell pm clear "$PACKAGE" > "$OUT/clear-$app-$i.log" 2>&1 || true
    enable_ime
    note="-"
    if ! open_text_box; then
      note="keyboard-missing"
      echo "WARN $app fresh $i: keyboard did not become visible"
    fi
    sleep "$wait_s"
    "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
    run_start "$app" "fresh" "$i" "$wait_s" "$note"
  done

  echo "=== $app: plain restart x$PLAIN_RUNS ==="
  for i in $(seq 1 "$PLAIN_RUNS"); do
    run_start "$app" "plain" "$i" "-" "-"
    sleep 1
  done
}

run_app debug "$DEBUG_APK"
run_app release "$RELEASE_APK"

python3 - "$RESULTS" "$OUT/results.md" "$SLOW_MS" <<'PY'
import csv
import sys

results, out, slow_ms = sys.argv[1], sys.argv[2], int(sys.argv[3])
rows = list(csv.DictReader(open(results, newline=""), delimiter="\t"))
lines = ["# Startup stress test", ""]
for app in ("debug", "release"):
    for test in ("fresh", "plain"):
        sel = [r for r in rows if r["app"] == app and r["test"] == test]
        if not sel:
            continue
        walls = [int(r["wall_ms"]) for r in sel]
        slowest = max(sel, key=lambda r: int(r["wall_ms"]))
        slow = [r for r in sel if r["slow"] == "1"]
        stuck = [r for r in sel if r["screen_after_extra"] == "no"]
        lines.append(
            f"- {app} {test}: {len(sel)} starts, slowest {slowest['wall_ms']} ms "
            f"(run {slowest['run']}, wait {slowest['wait_s']} s, status {slowest['status']}, t={slowest['t_s']} s), "
            f"over {slow_ms} ms: {len(slow)}, screen never appeared: {len(stuck)}"
        )
lines.append("")
lines.append("## Slow starts")
lines.append("")
slow_rows = [r for r in rows if r["slow"] == "1"]
if slow_rows:
    lines.append("| app | test | run | wait s | t s | wall ms | status | wait ms | total ms | screen after extra | stacks | note |")
    lines.append("|---|---|---|---|---|---|---|---|---|---|---|---|")
    for r in slow_rows:
        lines.append("| " + " | ".join(r[k] for k in ("app", "test", "run", "wait_s", "t_s", "wall_ms", "status", "wait_time_ms", "total_time_ms", "screen_after_extra", "stack_saved", "note")) + " |")
else:
    lines.append("None.")
lines.append("")
lines.append("## All starts")
lines.append("")
lines.append("| app | test | run | wait s | t s | wall ms | status | wait ms | total ms | slow | screen after extra | stacks | note |")
lines.append("|---|---|---|---|---|---|---|---|---|---|---|---|---|")
for r in rows:
    lines.append("| " + " | ".join(r[k] for k in ("app", "test", "run", "wait_s", "t_s", "wall_ms", "status", "wait_time_ms", "total_time_ms", "slow", "screen_after_extra", "stack_saved", "note")) + " |")
open(out, "w").write("\n".join(lines) + "\n")
print("\n".join(lines[:12]))
PY

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  cat "$OUT/results.md" >> "$GITHUB_STEP_SUMMARY"
fi
