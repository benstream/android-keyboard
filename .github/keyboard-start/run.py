#!/usr/bin/env python3
"""Taps a text box and checks that the keyboard is drawn and types, with and without settings opening first.

A start counts only if Android really asked benboard to show. A stuck start has its stack taken at
once, and is then watched for 60 seconds to see whether the keyboard comes back by itself."""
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
KEY_SHIFT = (93, 2860)
ROWS = (2522, 2691, 2860, 3028)
MIN_EDGES = int(os.environ.get("MIN_EDGES", "60"))
STUCK_S = 15.0
EARLY_STACK_S = 10.0
RECOVERY_S = 60.0
DELAYS = (0, 0.2, 0.4, 0.6, 0.8, 1.0)

OUT = Path(os.environ.get("OUT", "keyboard-start"))
SHARD = int(os.environ.get("SHARD", "1"))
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
    adb("root")
    adb("wait-for-device")
    time.sleep(3)
    if shell("id -u").strip() != "0":
        raise SystemExit("adb root failed")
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


MARK = ""


def mark(name):
    """`logcat -c` can leave the last few seconds behind, so every start reads only what follows its own marker."""
    global MARK
    MARK = f"mark-{name}-{time.time_ns()}"
    shell(f"log -t KBMARK {MARK}")


def since_mark(buffers, *tags):
    filters = ["-s", "KBMARK:I", *tags] if tags else []
    log = adb("logcat", "-d", "-b", buffers, "-v", "threadtime", *filters)
    return log.split(MARK, 1)[1] if MARK in log else ""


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
    log = since_mark("main,system", "ActivityManager:I")
    found = re.search(rf"Start proc (\d+):{re.escape(PACKAGE)}/\S+ for (.+)", log)
    if not found:
        return "benboard process was already running"
    reason = "settings" if "SettingsActivity" in found.group(2) else "keyboard" if "LatinIME" in found.group(2) else found.group(2)
    return f"process started for {reason}"


def settings_created():
    return "yes" if re.search(r"on_create_called.*SettingsActivity", since_mark("main,events")) else "no"


def why_killed():
    log = since_mark("main,system", "ActivityManager:*")
    anr = re.search(rf"ANR in {re.escape(PACKAGE)}.*?Reason: ([^\n]+)", log, re.S)
    killed = re.search(rf"Killing \d+:{re.escape(PACKAGE)}/[^:]+: ([^\n]+)", log)
    parts = []
    if anr:
        parts.append(f"ANR: {anr.group(1).split('{')[0].strip()}")
    if killed:
        parts.append(f"killed: {killed.group(1).strip()}")
    return ", ".join(parts) or "not killed"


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
    return since_mark("main", "KBBOX:I")


def input_shown():
    return "mInputShown=true" in shell("dumpsys input_method")


def screenshot(path):
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))


def grab_stack(folder):
    """Thread dump of the running app. Returns what the main thread was doing, or None if the app is gone."""
    pid = shell(f"pidof {PACKAGE}").strip()
    if not pid:
        return None
    folder.mkdir(parents=True, exist_ok=True)
    shell(f"rm -f /data/anr/*; kill -3 {pid}")
    time.sleep(1.5)
    adb("pull", "/data/anr", str(folder / "anr"), timeout=60)
    for trace in sorted((folder / "anr").rglob("*")):
        if not trace.is_file():
            continue
        match = re.search(r'^"main" .*?(?:\n\n|\Z)', trace.read_text(errors="replace"), re.S | re.M)
        if match:
            main = match.group(0)
            (folder / "main-thread.txt").write_text(main)
            ours = [f.replace("$default", "") for f in re.findall(r"at org\.futo\.[\w.]*?\.(\w+\.[\w$]+)\(", main)]
            path = " < ".join(ours[:6])
            if "runBlocking" in main:
                return f"main in runBlocking: {path}"
            return "main idle" if "nativePollOnce" in main else f"main busy: {path}"
    return None


def save_evidence(folder):
    folder.mkdir(parents=True, exist_ok=True)
    screenshot(folder / "screen.png")
    for name, args in {
        "logcat.txt": ("logcat", "-d", "-v", "threadtime"),
        "events.txt": ("logcat", "-d", "-b", "events", "-v", "threadtime"),
        "crash.txt": ("logcat", "-d", "-b", "crash", "-v", "threadtime"),
        "input_method.txt": ("shell", "dumpsys", "input_method"),
        "window.txt": ("shell", "dumpsys", "window", "windows"),
        "ps.txt": ("shell", "ps", "-A"),
        "loadavg.txt": ("shell", "cat", "/proc/loadavg"),
    }.items():
        (folder / name).write_text(adb(*args))
    for name in ("files/datastore", "shared_prefs"):
        adb("pull", f"/data/data/{PACKAGE}/{name}", str(folder / name.replace("/", "-")))


def keys_drawn():
    edges = screen_edges()
    return edges is not None and min(edges) >= MIN_EDGES, edges


def types_h(key=KEY_H):
    global MARK
    start_mark = MARK
    mark("key")
    shell(f"input tap {key[0]} {key[1]}")
    deadline = time.time() + STUCK_S
    typed = None
    while time.time() < deadline and not typed:
        typed = re.search(r"text=(.+)", box_log())
        if not typed:
            time.sleep(0.3)
    text = typed.group(1).strip() if typed else ""
    MARK = start_mark
    return text.lower().endswith("h"), text


def wait_drawn(seconds):
    deadline = time.time() + seconds
    while time.time() < deadline:
        if keys_drawn()[0] and input_shown():
            return True
        time.sleep(1)
    return False


def watch_recovery(box, tapped):
    """Does the keyboard return with nobody touching anything? If not, does one more tap bring it?"""
    if wait_drawn(RECOVERY_S):
        seconds = int(time.time() - tapped)
        return f"by itself, {seconds} s after the tap, {'types' if types_h()[0] else 'does not type'}"
    dialog = "Application Not Responding" in shell("dumpsys window windows")
    note = "not by itself in 60 s" + (" (not-responding dialog up)" if dialog else "")
    shell(f"input tap {box[0]} {box[1]}")
    if wait_drawn(15):
        return f"{note}; back after another tap, {'types' if types_h()[0] else 'does not type'}"
    return f"{note}; still gone after another tap"


def open_box():
    deadline = time.time() + 30
    while time.time() < deadline:
        found = re.search(r"ready (\d+) (\d+)", box_log())
        if found:
            return found.group(1), found.group(2)
        time.sleep(0.3)
    return None


def start(label, number, kind, keep_picture, delay=None, key=KEY_H):
    """Taps the text box. With a delay, settings is opened first and benboard selected that long after."""
    row = {"apk": label, "shard": SHARD, "number": number, "kind": kind,
           "delay_s": "-" if delay is None else delay, "status": "ok", "taps": 0, "drawn_ms": "-",
           "edges": "-", "settings_created": "-", "recovery": "-", "note": "-"}
    name = f"{label}-{SHARD}-{number}-{kind}"
    adb("logcat", "-b", "all", "-c")
    mark(name)
    other = select_other()
    if delay is None:
        selected = select_ime()
        shell(f"am start -n {BOX}/.BoxActivity")
    else:
        shell(f"ime enable {IME_ID}")
        pause = f"sleep {delay}; " if delay else ""
        shell(f"am start -n {SETTINGS}; {pause}ime set {IME_ID}; am start -n {BOX}/.BoxActivity")
        selected = shell("settings get secure default_input_method").strip() == IME_ID
    box = open_box()
    if not other or not selected or box is None:
        row["status"] = "harness"
        row["note"] = "text box did not open" if box is None else "could not switch keyboards"
        save_evidence(OUT / f"harness-{name}")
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
        save_evidence(OUT / f"not-asked-{name}")
        return row

    folder = OUT / f"stuck-{name}"
    early = early_folder = None
    drawn = shown = False
    edges = None
    while True:
        ready, edges = keys_drawn()
        if ready and input_shown():
            drawn = shown = True
            break
        waited = time.time() - tapped
        if waited >= STUCK_S:
            break
        if waited >= EARLY_STACK_S and early_folder is None:
            early_folder = folder / "at-10s"
            early = grab_stack(early_folder)
        time.sleep(0.3)
    row["edges"] = ",".join(map(str, edges)) if edges else "none"

    if drawn:
        row["drawn_ms"] = int((time.time() - tapped) * 1000)
        if keep_picture:
            screenshot(OUT / f"drawn-{name}.png")
        typed, text = types_h(key)
        if not typed:
            row["status"] = "no-type"
            row["note"] = f"box has {text!r}"
            screenshot(OUT / f"no-type-{name}.png")
    else:
        stack = grab_stack(folder / "at-15s")
        shown = input_shown()
        row["status"] = "blank" if shown else "not-shown"
        if stack is None:
            stack = f"{early} (stack from 10 s; app gone at 15 s)" if early else "app gone, no stack"
        row["note"] = stack
        save_evidence(folder)
        row["recovery"] = watch_recovery(box, tapped)
        row["note"] += f"; {why_killed()}"
    if delay is not None:
        row["settings_created"] = settings_created()
        row["note"] = f"{first_process()}; {row['note']}"
    if re.search(rf"Process: {re.escape(PACKAGE)}|>>> {re.escape(PACKAGE)}", since_mark("main,crash")):
        row["note"] += "; crash in log"
        if row["status"] == "ok":
            row["status"] = "crash"
            save_evidence(folder)
    return row


def fresh():
    shell(f"am force-stop {BOX}")
    shell(f"pm clear {PACKAGE}")


def stopped():
    shell(f"am force-stop {PACKAGE}")
    shell(f"am force-stop {BOX}")


def counted_start(record, label, number, kind, keep_picture, delay=None, prepare=fresh, key=KEY_H):
    """Repeats a start that Android never asked for, so that the planned number is counted."""
    for _ in range(3):
        prepare()
        row = start(label, number, kind, keep_picture, delay, key)
        record(row)
        if row["status"] not in ("not-asked", "harness"):
            return
    raise SystemExit(f"could not get a counted start for {label} {kind} {number}")


def used_data():
    """New data used by the keyboard for about ten seconds, then a force-stop."""
    fresh()
    mark("prime")
    select_other()
    select_ime()
    opened = time.time()
    shell(f"am start -n {BOX}/.BoxActivity")
    box = open_box()
    if box:
        shell(f"input tap {box[0]} {box[1]}")
        wait_drawn(20)
    time.sleep(max(0.0, 10 - (time.time() - opened)))
    stopped()


def forced_starts(label, record):
    for number in range(1, 21):
        counted_start(record, label, number, "settings-first-new-data", number == 1, 1.0)
    for number in range(1, 11):
        counted_start(record, label, number, "settings-first-after-force-stop", number == 1, 1.0, used_data)
    for number in range(1, 6):
        counted_start(record, label, number, "keyboard-alone-new-data", number == 1)


def overlap_starts(label, record):
    """Twenty starts per shard; over three shards, ten for each delay."""
    for n in range(20):
        delay = DELAYS[(n + (SHARD - 1) * 2) % len(DELAYS)]
        counted_start(record, label, n * 3 + SHARD, "settings-first-new-data", n == 0, delay)


def control_starts(label, record):
    """The app without the fix, slowed, settings first: the same starts must freeze."""
    for number in range(1, 6):
        counted_start(record, label, number, "settings-first-new-data", False, 1.0)


def canary_starts(label, record):
    if label == "canary-mute":
        # Straight after a start that typed "h", a key that types nothing must be reported.
        for number in range(1, 3):
            counted_start(record, label, number, "types-h", False)
            counted_start(record, label, number, "taps-shift", False, prepare=stopped, key=KEY_SHIFT)
        return
    counted_start(record, label, 1, "new-data", False)
    counted_start(record, label, 1, "after-force-stop", False, prepare=stopped)


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    emulator = boot()
    rows = []
    columns = ["apk", "shard", "number", "kind", "delay_s", "status", "taps", "drawn_ms", "edges",
               "settings_created", "recovery", "note"]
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
            {"forced": forced_starts, "overlap": overlap_starts, "canary": canary_starts, "control": control_starts}[MODE](label, record)
    finally:
        (OUT / "logcat-end.txt").write_text(adb("logcat", "-d", "-v", "threadtime"))
        adb("emu", "kill")
        emulator.wait(timeout=60)
        summary = [f"## Keyboard starts, {MODE}, shard {SHARD}, expecting {EXPECT}"]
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
                for r in mine:
                    if r["status"] not in ("ok", "not-asked", "harness"):
                        summary.append(f"  - #{r['number']} delay {r['delay_s']}: {r['status']}; recovery {r['recovery']}; {r['note']}")
        text = "\n".join(summary) + "\n"
        (OUT / "summary.md").write_text(text)
        print(text, flush=True)
        if os.environ.get("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
                f.write(text)

    counted = [r for r in rows if r["status"] not in ("not-asked", "harness")]
    if EXPECT == "ok":
        sys.exit(0 if all(r["status"] == "ok" for r in counted) else "a start failed")
    if EXPECT == "freeze" and not all(r["status"] in ("blank", "not-shown") for r in counted):
        sys.exit("the control did not freeze every time")
    if EXPECT == "stuck":
        wanted = {"types-h": ("ok",), "taps-shift": ("no-type",)}
        wrong = [r for r in counted if r["status"] not in wanted.get(r["kind"], ("blank", "not-shown"))]
        if wrong:
            sys.exit(f"the test missed a broken keyboard: {wrong}")
        if not any(r["status"] == "blank" for r in counted if r["apk"] == "canary-blank"):
            sys.exit("the shown-but-blank case was not seen")
        if not all("runBlocking" in r["note"] for r in counted if r["apk"] == "canary-hang"):
            sys.exit("a frozen keyboard was reported without its stack")


main()
