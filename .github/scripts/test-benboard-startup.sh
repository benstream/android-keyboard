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

APP="${BENBOARD_APP:?}"
SHARD="${BENBOARD_SHARD:?}"
TARGET="${BENBOARD_TARGET:?}"
CANARY="${BENBOARD_CANARY:-off}"
CANARY_AFTER="${BENBOARD_CANARY_AFTER:-2}"
APK="${BENBOARD_APK:?}"
MAPPING="${BENBOARD_MAPPING:-}"
WAIT_MIN=9
WAIT_MAX=12
STUCK_MS=15000
OUT="startup-test"
SCREEN="$(dirname "$0")/screen_state.py"
AVD_NAME="benboard-startup"

mkdir -p "$OUT"
if [ -n "$MAPPING" ] && [ -f "$MAPPING" ]; then
  cp "$MAPPING" "$OUT/mapping-release.txt"
fi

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
  local i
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

main_pid() {
  "$ADB" shell pidof "$PACKAGE" 2>/dev/null | tr -d '\r'
}

keyboard_shown() {
  local dump
  dump=$("$ADB" shell dumpsys input_method 2>/dev/null || true)
  echo "$dump" | grep -Eq 'mInputShown=true|mIsInputViewShown=true' && echo "$dump" | grep -q "$PACKAGE" && [ -n "$(main_pid)" ]
}

wait_keyboard() {
  local deadline=$(( $(now_ms) + $1 * 1000 ))
  while true; do
    keyboard_shown && return 0
    [ "$(now_ms)" -ge "$deadline" ] && return 1
    sleep 1
  done
}

open_text_box() {
  "$ADB" shell am start -W -n "$ACTIVITY" > "$OUT/start-textbox.log" 2>&1 || true
}

save_stuck() {
  local tag="$1"
  local dir="$OUT/$tag"
  mkdir -p "$dir"
  screenshot "$tag"
  "$ADB" logcat -d -v threadtime > "$dir/logcat.txt" 2>&1 || true
  "$ADB" logcat -d -b crash -v threadtime > "$dir/crash.txt" 2>&1 || true
  "$ADB" shell cat /proc/loadavg > "$dir/loadavg.txt" 2>&1 || true
  "$ADB" shell dumpsys cpuinfo > "$dir/cpuinfo.txt" 2>&1 || true
  "$ADB" shell dumpsys activity activities > "$dir/activities.txt" 2>&1 || true
  "$ADB" shell dumpsys window windows > "$dir/window-windows.txt" 2>&1 || true
  "$ADB" shell ps -A > "$dir/ps.txt" 2>&1 || true
  "$ADB" root > "$dir/adb-root.txt" 2>&1 || true
  sleep 2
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
  "$ADB" shell ls -la "/data/data/$PACKAGE" > "$dir/app-data-list.txt" 2>&1 || true
  local sub
  for sub in files shared_prefs databases; do
    "$ADB" pull "/data/data/$PACKAGE/$sub" "$dir/app-$sub" > "$dir/pull-$sub.txt" 2>&1 || true
  done
  echo "saved data to $dir"
  cat "$dir"/anr/trace_* "$dir"/anr/anr/trace_* "$dir"/anr/anr_* 2>/dev/null | grep -m1 -A40 '^"main"' || echo "no main thread trace found in $dir"
}

RESULTS="$OUT/results.tsv"
printf 'app\tshard\tattempt\twait_s\tkb_try\tt_s\twall_ms\tstatus\tlaunch_state\twait_time_ms\ttotal_time_ms\tscreen\trender_ms\tresult\tnote\n' > "$RESULTS"
TEST_START_MS=$(now_ms)

echo "=== $APP shard $SHARD: install $APK ==="
"$ADB" uninstall "$PACKAGE" >/dev/null 2>&1 || true
if ! "$ADB" install -r "$APK" > "$OUT/install-$APP.log" 2>&1; then
  echo "install failed for $APP" >&2
  cat "$OUT/install-$APP.log" >&2
  exit 1
fi
enable_ime

VALID=0
INVALID=0
STUCK=0
i=0

record() {
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' \
    "$APP" "$SHARD" "$i" "$wait_s" "$kb_try" "$t_s" "$wall" "$status" "$launch" "$wait_time" "$total_time" "$screen" "$render" "$1" "$2" >> "$RESULTS"
  echo "$APP-$SHARD-$i: result=$1 note=$2 valid=$VALID/$TARGET wait=${wait_s}s kb_try=$kb_try wall=${wall}ms status=$status launch=$launch total=${total_time}ms screen=$screen render=${render}ms"
}

invalid() {
  INVALID=$((INVALID + 1))
  record invalid "$1"
}

while [ "$VALID" -lt "$TARGET" ] && [ "$STUCK" = "0" ] && [ "$INVALID" -le 20 ]; do
  i=$((i + 1))
  wait_s=$(( WAIT_MIN + (i - 1 + SHARD - 1) % (WAIT_MAX - WAIT_MIN + 1) ))
  tag="$APP-$SHARD-$i"
  kb_try=1
  t_s=$(( ($(now_ms) - TEST_START_MS) / 1000 ))
  wall=- status=- launch=- wait_time=- total_time=- screen=- render=-

  if [ "$("$ADB" get-state 2>/dev/null | tr -d '\r')" != "device" ]; then
    invalid emulator-gone
    break
  fi
  "$ADB" shell setprop debug.bb.canary off
  cleared=$("$ADB" shell pm clear "$PACKAGE" 2>&1 | tr -d '\r')
  if [ "$cleared" != "Success" ]; then
    invalid clear-failed
    continue
  fi
  enable_ime
  open_text_box
  if ! wait_keyboard 12; then
    if [ -n "$(main_pid)" ]; then
      if ! wait_keyboard 18; then
        save_stuck "nokb-$tag"
        invalid keyboard-process-ran-but-not-shown
        continue
      fi
    else
      kb_try=2
      enable_ime
      "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
      sleep 1
      open_text_box
      if ! wait_keyboard 30; then
        save_stuck "nokb-$tag"
        invalid keyboard-never-shown
        continue
      fi
    fi
  fi
  sleep "$wait_s"
  if ! keyboard_shown; then
    save_stuck "nokb-$tag"
    invalid keyboard-gone-during-wait
    continue
  fi
  pid_before=$(main_pid)
  "$ADB" shell am force-stop "$PACKAGE" >/dev/null 2>&1 || true
  if [ "$CANARY" != "off" ] && [ "$VALID" = "$CANARY_AFTER" ]; then
    "$ADB" shell setprop debug.bb.canary "$CANARY"
    echo "planted canary: $CANARY"
  fi

  start=$(now_ms)
  out=$("$ADB" shell am start -S -W -n "$SETTINGS" 2>&1 | tr -d '\r')
  wall=$(( $(now_ms) - start ))
  printf '%s\n' "$out" > "$OUT/last-start.log"
  status=$(printf '%s\n' "$out" | sed -n 's/^Status: //p' | head -n 1)
  launch=$(printf '%s\n' "$out" | sed -n 's/^LaunchState: //p' | head -n 1)
  wait_time=$(printf '%s\n' "$out" | sed -n 's/^WaitTime: //p' | head -n 1)
  total_time=$(printf '%s\n' "$out" | sed -n 's/^TotalTime: //p' | head -n 1)
  status=${status:--} launch=${launch:--} wait_time=${wait_time:--} total_time=${total_time:--}
  if ! printf '%s\n' "$out" | grep -q '^Starting:'; then
    printf '%s\n' "$out"
    invalid settings-not-started
    continue
  fi

  while true; do
    screen=$(python3 "$SCREEN" "$PACKAGE")
    seen=$(( $(now_ms) - start ))
    if [ "$screen" = "main" ] || [ "$screen" = "setup" ]; then
      render=$seen
      break
    fi
    [ "$seen" -ge "$STUCK_MS" ] && break
    sleep 1
  done
  pid_after=$(main_pid)

  if [ "$render" = "-" ]; then
    STUCK=1
    VALID=$((VALID + 1))
    echo "STUCK $tag: no settings content ${seen}ms after the start (screen=$screen pid=${pid_after:-none})"
    printf '%s\n' "$out"
    save_stuck "stuck-$tag"
    sleep 30
    later=$(python3 "$SCREEN" "$PACKAGE")
    screenshot "stuck-$tag-later"
    record stuck "later=$later,pid=${pid_after:-none}"
  elif [ -z "$pid_after" ] || [ "$pid_after" = "$pid_before" ]; then
    invalid not-a-new-process
  else
    VALID=$((VALID + 1))
    record ok -
    [ "$VALID" = "1" ] && screenshot "first-ok"
  fi
done

python3 - "$RESULTS" "$OUT/results.md" "$APP" "$SHARD" "$TARGET" <<'PY'
import csv
import sys

results, out, app, shard, target = sys.argv[1:6]
rows = list(csv.DictReader(open(results, newline=""), delimiter="\t"))
ran = [r for r in rows if r["result"] in ("ok", "stuck")]
stuck = [r for r in rows if r["result"] == "stuck"]
bad = [r for r in rows if r["result"] == "invalid"]


def slowest(key):
    values = [int(r[key]) for r in ran if r[key].isdigit()]
    return max(values) if values else "-"


lines = [
    f"# Startup soak: {app} shard {shard}",
    "",
    f"- starts that ran: {len(ran)} of {target}, stuck: {len(stuck)}, not counted: {len(bad)}",
    f"- slowest: am start wall {slowest('wall_ms')} ms, TotalTime {slowest('total_time_ms')} ms, content seen {slowest('render_ms')} ms",
    f"- settings screen: main {sum(r['screen'] == 'main' for r in ran)}, setup {sum(r['screen'] == 'setup' for r in ran)}",
    f"- keyboard shown only on the second open: {sum(r['kb_try'] == '2' for r in ran)}",
]
lines += [f"- not counted: attempt {r['attempt']} {r['note']}" for r in bad]
lines += [f"- STUCK: attempt {r['attempt']} wait {r['wait_s']} s {r['note']}" for r in stuck]
open(out, "w").write("\n".join(lines) + "\n")
print("\n".join(lines))
PY

if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
  cat "$OUT/results.md" >> "$GITHUB_STEP_SUMMARY"
fi

if [ "$STUCK" = "1" ]; then
  exit 10
fi
if [ "$VALID" -lt "$TARGET" ]; then
  exit 11
fi
if grep -Eq 'keyboard-process-ran-but-not-shown|keyboard-gone-during-wait' "$RESULTS"; then
  echo "the keyboard process ran but the keyboard was not on screen; see the nokb folders" >&2
  exit 12
fi
