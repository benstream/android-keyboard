#!/usr/bin/env python3
"""Starts the keyboard with new data and again after a force-stop, and checks it is drawn and types.

A start counts only if Android really asked benboard to show."""
import os
import re
import struct
import subprocess
import sys
import time
from pathlib import Path

SDK = os.environ["ANDROID_HOME"]
ADB = f"{SDK}/platform-tools/adb"
PACKAGE = "io.github.benstream.benboard"
IME_ID = f"{PACKAGE}/org.futo.inputmethod.latin.LatinIME"
SETTINGS = f"{PACKAGE}/org.futo.inputmethod.latin.uix.settings.SettingsActivity"
BOX = "benboard.keyboardbox"
WIDTH, HEIGHT = 1440, 3120
KEY_H = (854, 2691)
ROWS = (2522, 2691, 2860, 3028)
MIN_EDGES = int(os.environ.get("MIN_EDGES", "60"))
STUCK_S = 15.0

OUT = Path(os.environ.get("OUT", "keyboard-start"))
SHARD = int(os.environ.get("SHARD", "1"))
CYCLES = int(os.environ.get("CYCLES", "26"))
EXPECT = os.environ.get("EXPECT", "ok")
MODE = os.environ.get("MODE", "normal")
APKS = [item.split(":", 1) for item in os.environ["APKS"].split(",")]
BOX_APK = os.environ["BOX_APK"]


def adb(*args, timeout=60, binary=False):
    try:
        result = subprocess.run([ADB, *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        return b"" if binary else ""
    if binary:
        return result.stdout
    return (result.stdout + result.stderr).decode("utf-8", "replace").replace("\r", "")


def shell(command, timeout=60):
    return adb("shell", command, timeout=timeout)


def boot():
    avdmanager = f"{SDK}/cmdline-tools/latest/bin/avdmanager"
    home = Path.home() / ".android"
    os.environ["ANDROID_USER_HOME"] = str(home)
    os.environ["ANDROID_AVD_HOME"] = str(home / "avd")
    (home / "avd").mkdir(parents=True, exist_ok=True)
    subprocess.run(
        [avdmanager, "create", "avd", "-n", "kb", "-k", "system-images;android-30;google_apis;x86_64", "--force"],
        input=b"no\n", check=True,
    )
    config = home / "avd/kb.avd/config.ini"
    wanted = {"hw.lcd.width": WIDTH, "hw.lcd.height": HEIGHT, "hw.lcd.density": 560,
              "skin.name": f"{WIDTH}x{HEIGHT}", "skin.path": "_no_skin"}
    lines = [l for l in config.read_text().splitlines() if l.split("=")[0].strip() not in wanted]
    config.write_text("\n".join(lines + [f"{k}={v}" for k, v in wanted.items()]) + "\n")
    if Path("/dev/kvm").exists():
        subprocess.run(["sudo", "chmod", "666", "/dev/kvm"])
    log = open(OUT / "emulator.log", "w")
    emulator = subprocess.Popen(
        [f"{SDK}/emulator/emulator", "-avd", "kb", "-no-window", "-no-audio", "-no-boot-anim",
         "-gpu", "swiftshader_indirect", "-no-snapshot", "-wipe-data", "-accel", "on",
         "-memory", "4096", "-partition-size", "4096"],
        stdout=log, stderr=subprocess.STDOUT,
    )
    deadline = time.time() + 600
    while time.time() < deadline:
        if emulator.poll() is not None:
            raise SystemExit("emulator exited during boot")
        if adb("get-state").strip() == "device" and shell("getprop sys.boot_completed").strip() == "1":
            break
        time.sleep(2)
    else:
        raise SystemExit("emulator did not boot")
    time.sleep(5)
    for command in (
        f"wm size {WIDTH}x{HEIGHT}", "wm density 560",
        "settings put global window_animation_scale 0", "settings put global transition_animation_scale 0",
        "settings put global animator_duration_scale 0", "settings put secure navigation_mode 2",
        "settings put secure show_ime_with_hard_keyboard 1", "svc power stayon true",
        "input keyevent 82", "wm dismiss-keyguard",
    ):
        shell(command)
    time.sleep(30)
    return emulator


def select_ime():
    deadline = time.time() + 30
    while time.time() < deadline:
        shell(f"ime enable {IME_ID}")
        shell(f"ime set {IME_ID}")
        if shell("settings get secure default_input_method").strip() == IME_ID:
            return True
        time.sleep(1)
    return False


def select_other():
    """Android may not restart a keyboard whose data was just cleared until another one has been selected."""
    others = [i for i in shell("ime list -s").split() if not i.startswith(PACKAGE + "/")]
    if not others:
        return False
    shell(f"ime set {others[0]}")
    return shell("settings get secure default_input_method").strip() == others[0]


def asked_to_show():
    dump = shell("dumpsys input_method")
    return f"mCurMethodId={IME_ID}" in dump and "mShowRequested=true" in dump


def first_process():
    """What made Android start benboard's process, to show whether settings or the keyboard came first."""
    log = adb("logcat", "-d", "-s", "ActivityManager:I")
    found = re.search(rf"Start proc (\d+):{re.escape(PACKAGE)}/\S+ for (.+)", log)
    if not found:
        return "benboard process was already running"
    return f"pid {found.group(1)} started for {found.group(2).strip()}"


def screen_edges():
    """Sharp brightness steps along each key row. A row with key labels has many; a flat one has none."""
    raw = adb("exec-out", "screencap", binary=True)
    if len(raw) < 12:
        return None
    width, height = struct.unpack_from("<II", raw, 0)
    offset = len(raw) - width * height * 4
    if (width, height) != (WIDTH, HEIGHT) or offset not in (12, 16):
        return None
    edges = []
    for center in ROWS:
        count = 0
        for y in range(center - 60, min(center + 60, height), 4):
            start = offset + y * width * 4
            previous = None
            for x in range(0, width, 3):
                i = start + x * 4
                light = (raw[i] * 3 + raw[i + 1] * 6 + raw[i + 2]) // 10
                if previous is not None and abs(light - previous) > 40:
                    count += 1
                previous = light
        edges.append(count)
    return edges


def box_log():
    return adb("logcat", "-d", "-s", "KBBOX:I")


def input_shown():
    return "mInputShown=true" in shell("dumpsys input_method")


def screenshot(path):
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def save_stuck(folder):
    folder.mkdir(parents=True, exist_ok=True)
    screenshot(folder / "screen.png")
    for name, args in {
        "logcat.txt": ("logcat", "-d", "-v", "threadtime"),
        "crash.txt": ("logcat", "-d", "-b", "crash", "-v", "threadtime"),
        "input_method.txt": ("shell", "dumpsys", "input_method"),
        "window.txt": ("shell", "dumpsys", "window", "windows"),
        "ps.txt": ("shell", "ps", "-A"),
        "loadavg.txt": ("shell", "cat", "/proc/loadavg"),
    }.items():
        (folder / name).write_text(adb(*args))
    adb("root")
    adb("wait-for-device")
    time.sleep(2)
    pid = shell(f"pidof {PACKAGE}").strip()
    (folder / "pid.txt").write_text(pid + "\n")
    if pid:
        shell("rm -f /data/anr/*")
        shell(f"kill -3 {pid}")
        time.sleep(4)
        adb("pull", "/data/anr", str(folder / "anr"), timeout=120)
        (folder / "native-stack.txt").write_text(shell(f"debuggerd -b {pid}", timeout=120))
    for name in ("files/datastore", "shared_prefs"):
        adb("pull", f"/data/data/{PACKAGE}/{name}", str(folder / name.replace("/", "-")))
    adb("unroot")
    adb("wait-for-device")
    time.sleep(2)
    for trace in sorted((folder / "anr").glob("*")) if (folder / "anr").is_dir() else []:
        match = re.search(r'^"main" .*?(?:\n\n|\Z)', trace.read_text(errors="replace"), re.S | re.M)
        if match:
            (folder / "main-thread.txt").write_text(match.group(0))
            print(match.group(0)[:4000], flush=True)
            if "runBlocking" in match.group(0):
                return "main thread in runBlocking"
            return "main thread idle" if "nativePollOnce" in match.group(0) else "main thread busy"
    return "no main thread stack"


def start(label, cycle, kind, keep_picture, settings_first=False):
    """Taps the text box and reports whether the keyboard appeared, was drawn and typed a letter."""
    row = {"apk": label, "shard": SHARD, "cycle": cycle, "kind": kind, "status": "ok",
           "taps": 0, "drawn_ms": "-", "edges": "-", "note": "-"}
    name = f"{label}-{SHARD}-{cycle}-{kind}"
    adb("logcat", "-c")
    other = select_other()
    if settings_first:
        shell(f"ime enable {IME_ID}")
        shell(f"am start -n {SETTINGS}")
        time.sleep(1.0)
        shell(f"ime set {IME_ID}; am start -n {BOX}/.BoxActivity")
        selected = shell("settings get secure default_input_method").strip() == IME_ID
    else:
        selected = select_ime()
        shell(f"am start -n {BOX}/.BoxActivity")
    box = None
    deadline = time.time() + 30
    while time.time() < deadline and box is None:
        found = re.search(r"ready (\d+) (\d+)", box_log())
        if found:
            box = found.group(1), found.group(2)
        else:
            time.sleep(0.3)
    if not other or not selected or box is None:
        row["status"] = "harness"
        row["note"] = "text box did not open" if box is None else "could not switch keyboards"
        save_stuck(OUT / f"harness-{name}")
        return row
    asked = False
    while not asked and row["taps"] < 4:
        shell(f"input tap {box[0]} {box[1]}")
        tapped = time.time()
        row["taps"] += 1
        while not asked and time.time() - tapped < 3:
            asked = asked_to_show()
            if not asked:
                time.sleep(0.2)
    if not asked:
        row["status"] = "not-asked"
        save_stuck(OUT / f"not-asked-{name}")
        return row
    shown = drawn = False
    edges = None
    while True:
        late = time.time() - tapped >= STUCK_S
        shown = input_shown()
        edges = screen_edges()
        drawn = shown and edges is not None and min(edges) >= MIN_EDGES
        if drawn or late:
            break
        time.sleep(0.3)
    row["edges"] = ",".join(map(str, edges)) if edges else "none"
    if drawn:
        row["drawn_ms"] = int((time.time() - tapped) * 1000)
        if keep_picture:
            screenshot(OUT / f"drawn-{name}.png")
        shell(f"input tap {KEY_H[0]} {KEY_H[1]}")
        deadline = time.time() + STUCK_S
        typed = None
        while time.time() < deadline and not typed:
            typed = re.search(r"text=(.+)", box_log())
            if not typed:
                time.sleep(0.3)
        if not typed or typed.group(1).strip().lower() != "h":
            row["status"] = "no-type"
            row["note"] = f"box has {typed.group(1)!r}" if typed else "nothing typed"
    else:
        row["status"] = "blank" if shown else "not-shown"
    if MODE == "forced":
        row["note"] = first_process()
    if PACKAGE in adb("logcat", "-d", "-b", "crash"):
        row["note"] = "crash in log"
        if row["status"] == "ok":
            row["status"] = "crash"
    if row["status"] != "ok":
        stack = save_stuck(OUT / f"stuck-{name}")
        row["note"] = stack if row["note"] == "-" else f"{row['note']}; {stack}"
    return row


def fresh():
    shell(f"am force-stop {BOX}")
    shell(f"pm clear {PACKAGE}")


def stopped():
    shell(f"am force-stop {PACKAGE}")
    shell(f"am force-stop {BOX}")


def normal_starts(label, record, rows):
    """Until CYCLES starts of each kind have counted, with a few spare cycles."""
    for cycle in range(1, CYCLES + 6):
        counted = [r for r in rows if r["apk"] == label and r["status"] not in ("not-asked", "harness")]
        if all(sum(r["kind"] == k for r in counted) >= CYCLES for k in ("new-data", "after-force-stop")):
            return
        wait_s = 9 + (cycle - 1 + SHARD - 1) % 4
        fresh()
        opened = time.time()
        keep = cycle % 10 == 1
        first = start(label, cycle, "new-data", keep)
        first["wait_s"] = wait_s
        record(first)
        time.sleep(max(0.0, wait_s - (time.time() - opened)))
        stopped()
        second = start(label, cycle, "after-force-stop", keep)
        second["wait_s"] = wait_s
        record(second)
        if sum(r["status"] == "harness" for r in rows) >= 5:
            raise SystemExit("too many test harness failures")


def forced_starts(label, record):
    """Ten keyboard-only starts, then ten with settings opened first. Half of each has new data."""
    for settings_first, what in ((False, "keyboard-alone"), (True, "settings-first")):
        for cycle in range(1, CYCLES + 1):
            for data in ("new-data", "after-force-stop"):
                if data == "new-data":
                    fresh()
                else:
                    stopped()
                row = start(label, cycle, f"{what}-{data}", cycle == 1, settings_first)
                row["wait_s"] = "-"
                record(row)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    emulator = boot()
    rows = []
    columns = ["apk", "shard", "cycle", "kind", "wait_s", "status", "taps", "drawn_ms", "edges", "note"]
    results = open(OUT / "results.tsv", "w")
    results.write("\t".join(columns) + "\n")

    def record(row):
        rows.append(row)
        line = "\t".join(str(row[c]) for c in columns)
        results.write(line + "\n")
        results.flush()
        print(line, flush=True)

    try:
        if "Success" not in adb("install", "-r", BOX_APK, timeout=300):
            raise SystemExit("could not install the text box app")
        for label, apk in APKS:
            adb("uninstall", PACKAGE)
            installed = adb("install", "-r", apk, timeout=600)
            if "Success" not in installed:
                raise SystemExit(f"could not install {apk}: {installed}")
            if MODE == "forced":
                forced_starts(label, record)
            else:
                normal_starts(label, record, rows)
    finally:
        (OUT / "logcat-end.txt").write_text(adb("logcat", "-d", "-v", "threadtime"))
        adb("emu", "kill")
        emulator.wait(timeout=60)
        summary = [f"## Keyboard starts, shard {SHARD}, expecting {EXPECT}"]
        for label, _ in APKS:
            for kind in dict.fromkeys(r["kind"] for r in rows if r["apk"] == label):
                mine = [r for r in rows if r["apk"] == label and r["kind"] == kind]
                counts = {}
                for r in mine:
                    counts[r["status"]] = counts.get(r["status"], 0) + 1
                times = sorted(r["drawn_ms"] for r in mine if r["drawn_ms"] != "-")
                timing = f", drawn after median {times[len(times) // 2]} ms, slowest {times[-1]} ms" if times else ""
                counted = sum(r["status"] not in ("not-asked", "harness") for r in mine)
                summary.append(f"- {label} {kind}: {counted} counted of {len(mine)} tried, {counts}{timing}")
        text = "\n".join(summary) + "\n"
        (OUT / "summary.md").write_text(text)
        print(text, flush=True)
        if os.environ.get("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
                f.write(text)

    counted = [r for r in rows if r["status"] not in ("not-asked", "harness")]
    for label, _ in APKS:
        have = sum(r["apk"] == label for r in counted)
        wanted = CYCLES * (4 if MODE == "forced" else 2)
        if have < wanted:
            sys.exit(f"{label}: only {have} of {wanted} starts counted")
    if EXPECT == "ok":
        sys.exit(0 if all(r["status"] == "ok" for r in counted) else "a start failed")
    wrong = [r for r in counted if r["status"] not in ("blank", "not-shown")]
    if wrong:
        sys.exit(f"the test missed a broken keyboard: {wrong}")
    if not any(r["status"] == "blank" for r in counted if r["apk"] == "canary-blank"):
        sys.exit("the shown-but-blank case was not seen")


main()
