"""Dictates generated speech into text boxes on a virtual phone and checks what arrives in them."""
import base64
import json
import os
import re
import subprocess
import sys
import threading
import time

ADB = os.environ["ANDROID_HOME"] + "/platform-tools/adb"
APP = "io.github.benstream.benboard"
OUT = "voice-test/results"
SPOKEN = ("I will meet you at the station tomorrow morning. Please bring the blue folder with you. "
          "We can have lunch together after the meeting.")
SECOND = "My sister bought two loaves of bread and a small cake."

# Keys on a 1440x3120 screen
COMMA, EMOJI, ENTER, KEY_X = (360, 3028), (215, 3028), (1331, 3028), (432, 2886)

FFMPEG = ["ffmpeg", "-loglevel", "error", "-y"]
PCM = ["-ar", "44100", "-ac", "1", "-f", "s16le"]
# A real room is never completely silent.
ROOM = ["-f", "lavfi", "-i", "anoisesrc=a=0.0008:r=44100:d=60"]

events = []  # (seconds, kind, text)
results = []


def adb(*args, check=False):
    return subprocess.run([ADB, *args], capture_output=True, text=True, errors="replace", check=check).stdout


def shell(command):
    return adb("shell", command)


def tap(point):
    shell(f"input tap {point[0]} {point[1]}")


def hold(point, ms=700):
    shell(f"input swipe {point[0]} {point[1]} {point[0]} {point[1]} {ms}")


def picture(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(subprocess.run([ADB, "exec-out", "screencap", "-p"], capture_output=True).stdout)


def follow_boxes():
    process = subprocess.Popen([ADB, "logcat", "-v", "raw", "-s", "VOICEBOX:I"], stdout=subprocess.PIPE, text=True, errors="replace")
    for line in process.stdout:
        kind, _, rest = line.strip().partition(" ")
        if rest.startswith('"'):
            events.append((time.time(), kind, json.loads(rest)))


def text():
    return next((t for _, kind, t in reversed(events) if kind == "text"), "")


def do(command, value=None, position=None):
    extra = f" --es text {base64.b64encode(value.encode()).decode()}" if value is not None else ""
    extra += f" --ei position {position}" if position is not None else ""
    shell(f"am broadcast -a benboard.voicebox.DO --es do {command}{extra}")


def words(value):
    return re.sub(r"[^a-z0-9 ]", " ", value.lower()).split()


def heard(value, spoken=SPOKEN):
    """Share of the spoken words that are in the text, in order."""
    a, b = words(spoken), words(value)
    if not a:
        return 0
    # The longest common subsequence. difflib can match the wrong copy of a sentence that is said more than once.
    best = [0] * (len(b) + 1)
    for x in a:
        row = [0]
        for i, y in enumerate(b):
            row.append(best[i] + 1 if x == y else max(best[i + 1], row[i]))
        best = row
    return best[-1] / len(a)


def nodes():
    dump = ""
    for _ in range(2):
        shell("rm -f /sdcard/ui.xml")
        shell("uiautomator dump --windows /sdcard/ui.xml")
        dump = shell("cat /sdcard/ui.xml 2>/dev/null")
        if "<node" in dump:
            break
        time.sleep(1)
    found = {}
    for node in re.findall(r"<node [^>]*>", dump):
        bounds = re.search(r'bounds="\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]"', node)
        if not bounds:
            continue
        left, top, right, bottom = map(int, bounds.groups())
        for name in re.findall(r'(?:text|content-desc)="([^"]+)"', node):
            found.setdefault(name, ((left + right) // 2, (top + bottom) // 2))
    return found


def setting(name):
    """The row of a setting. Android can give its title and its description as one text."""
    found = nodes()
    point = next((point for text, point in found.items() if name in text), None)
    if point is None:
        with open(f"{OUT}/not-found.txt", "a") as f:
            f.write(f"{name}: {list(found)}\n")
    return point


def microphone_on():
    """What Android says, not what the keyboard says."""
    return "running" in shell(f"cmd appops get {APP} RECORD_AUDIO").lower()


def wait(condition, seconds=10.0, step=0.1):
    end = time.time() + seconds
    while time.time() < end:
        if condition():
            return True
        time.sleep(step)
    return bool(condition())


def check(name, ok, detail=""):
    results.append((name, bool(ok), detail))
    print(("PASS " if ok else "FAIL ") + name + (f"  [{detail}]" if detail else ""), flush=True)


class Microphone:
    """Sends sound to the phone's microphone in real time. Room noise when nobody speaks."""
    RATE, PART = 44100, 0.02

    def __init__(self):
        self.size = int(self.RATE * self.PART) * 2
        self.sounds = {name: open(f"/tmp/{name}.pcm", "rb").read() for name in ("room", "speech", "second")}
        self.room_at = 0
        self.playing = None
        self.active = False
        self.errors = []
        threading.Thread(target=self.run, daemon=True).start()

    def part(self):
        speech = self.playing
        if speech:
            data = speech.sound[speech.at:speech.at + self.size]
            speech.at += self.size
            if len(data) == self.size:
                return data
            self.playing = None
            speech.done.set()
        self.room_at = (self.room_at + self.size) % (len(self.sounds["room"]) - self.size)
        return self.sounds["room"][self.room_at:self.room_at + self.size]

    def run(self):
        path = shell("pm path benboard.voicebox").strip().partition(":")[2]
        while True:
            process = subprocess.Popen([ADB, "shell", "-T", f"CLASSPATH={path} app_process / benboard.voicebox.PhoneMicrophone"],
                                       stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            threading.Thread(target=self.read, args=(process,), daemon=True).start()
            following = time.time()
            try:
                while process.poll() is None:
                    # Sound written while nobody records piles up in the phone and arrives late.
                    if not self.active:
                        following = time.time()
                        time.sleep(self.PART)
                        continue
                    process.stdin.write(self.part())
                    process.stdin.flush()
                    following = max(following + self.PART, time.time() - 0.2)
                    time.sleep(max(0, following - time.time()))
            except OSError as e:
                self.errors.append(str(e))
            time.sleep(1)

    def read(self, process):
        for line in process.stdout:
            line = line.decode(errors="replace").rstrip()
            print("microphone: " + line, flush=True)
            self.errors.append(line)


microphone = None


class Speech:
    def __init__(self, name="speech"):
        self.sound = microphone.sounds[name]
        self.at = 0
        self.done = threading.Event()
        self.start = time.time()
        microphone.playing = self

    def wait(self):
        self.done.wait(120)
        # The sound reaches the recorder about two seconds later.
        time.sleep(2.5)
        self.end = time.time()

    def stop(self):
        microphone.playing = None


def make_sounds():
    for name, spoken in (("speech", SPOKEN), ("second", SECOND)):
        subprocess.run(["espeak-ng", "-v", "en-us", "-s", "145", "-w", "/tmp/raw.wav", spoken], check=True)
        subprocess.run([*FFMPEG, "-i", "/tmp/raw.wav", *ROOM, "-filter_complex", "amix=inputs=2:duration=first:normalize=0", *PCM, f"/tmp/{name}.pcm"], check=True)
    subprocess.run([*FFMPEG, *ROOM, *PCM, "/tmp/room.pcm"], check=True)


def open_boxes(web, field="box"):
    microphone.active = False
    shell("am force-stop benboard.voicebox")
    shell(f"am start -W -n benboard.voicebox/.VoiceBoxActivity --ez web {str(web).lower()}")
    time.sleep(2)
    events.append((time.time(), "text", ""))
    do("focus", field)
    wait(lambda: "mInputShown=true" in shell("dumpsys input_method"), 15)
    time.sleep(2)


def listen():
    hold(COMMA)
    ok = wait(microphone_on, 5)
    microphone.active = ok
    return ok


def wait_for_words(count, seconds=15):
    return wait(lambda: len(words(text())) >= count, seconds)


def settle(seconds=12):
    """Waits until the microphone is off and the text stays the same."""
    wait(lambda: not microphone_on(), seconds)
    microphone.active = False
    last, since = text(), time.time()
    while time.time() - since < 8:
        time.sleep(0.2)
        if text() != last:
            last, since = text(), time.time()
    return last


def stop_listening():
    if microphone_on():
        hold(COMMA)
    microphone.active = False
    return settle()


stop_button = None


def sound_arrives():
    for attempt in (1, 2):
        open_boxes(False)
        on = listen()
        if on:
            Speech().wait()
        picture(f"first-words-{attempt}")
        final = stop_listening()
        ok = on and heard(final) >= 0.7
        # Right after the start the keyboard can be too busy to notice that a key is held.
        if ok:
            break
    check("The phone hears the generated voice", ok,
          f"try {attempt}, microphone {'on' if on else 'never on, so no sound was sent'}: {final} | sound stream: {microphone.errors}")
    return ok


def words_and_stop(kind, web):
    global stop_button
    open_boxes(web)
    check(f"{kind}: the microphone turns on", listen())
    speech = Speech()
    time.sleep(1)
    found = nodes()
    picture(f"{kind}-listening")
    check(f"{kind}: the Listening sign and Stop button are shown", "Listening" in found and "Stop" in found)
    stop_button = found.get("Stop", stop_button)
    speech.wait()
    early = [(round(t - speech.start, 1), value) for t, k, value in events if k == "text" and value and speech.start < t < speech.end]
    check(f"{kind}: words arrive before the speech ends", early, f"first after {early[0][0]} s" if early else "none")
    picture(f"{kind}-words")
    if stop_button:
        tap(stop_button)
    check(f"{kind}: Stop turns the microphone off", wait(lambda: not microphone_on(), 3))
    final = settle()
    share = heard(final)
    check(f"{kind}: the words are right", share >= 0.7 and len(words(final)) <= 1.2 * len(words(SPOKEN)), f"{share:.0%}: {final}")
    check(f"{kind}: the sign is gone", "Listening" not in nodes())


def typing(kind, web):
    open_boxes(web)
    listen()
    speech = Speech()
    wait_for_words(4)
    tap(KEY_X)
    after_key = time.time()
    time.sleep(0.5)
    typed = text()
    check(f"{kind}: a typed letter lands after the words", typed.lower().rstrip().endswith("x"), typed)
    quiet = [value for t, k, value in events if k == "text" and after_key + 0.3 < t < after_key + 0.8]
    check(f"{kind}: no new words while typing", not quiet, str(quiet))
    speech.wait()
    time.sleep(1)
    final = stop_listening()
    share = heard(final)
    check(f"{kind}: typing loses and repeats nothing", share >= 0.6 and len(words(final)) <= 1.25 * len(words(SPOKEN)), f"{share:.0%}: {final}")


def cursor_moved(kind, web):
    open_boxes(web)
    do("set", "END")
    time.sleep(1)
    listen()
    speech = Speech()
    wait_for_words(5)
    before = text()
    do("cursor", position=0)
    speech.wait()
    time.sleep(1)
    final = stop_listening()
    front, _, back = final.partition("END")
    check(f"{kind}: words shown before a tap stay", heard(back, before[3:]) >= 0.8, final)
    check(f"{kind}: words after a tap go to the new place", len(words(front)) >= 5, final)
    check(f"{kind}: a tap repeats nothing", len(words(final)) <= 1.25 * len(words(SPOKEN)) + 1, final)


def send_while_listening(kind, web):
    open_boxes(web)
    listen()
    speech = Speech()
    wait_for_words(5)
    before = len(events)
    do("send")
    wait(lambda: any(k == "sent" for _, k, _ in events[before:]), 5)
    sent_events = [(i, e) for i, e in enumerate(events) if e[1] == "sent" and i >= before]
    speech.wait()
    time.sleep(1)
    stop_listening()
    if not sent_events:
        check(f"{kind}: a sent message never comes back", False, "nothing was sent")
        check(f"{kind}: listening goes on after Send", False, "nothing was sent")
        return
    index, sent_event = sent_events[-1]
    sent = sent_event[2]
    later = [value for _, k, value in events[index + 1:] if k == "text" and value]
    opening = " ".join(words(sent)[:4])
    back = [value for value in later if " ".join(words(value)).startswith(opening)]
    check(f"{kind}: a sent message never comes back", not back, f"sent: {sent} | then: {later[-1] if later else ''}")
    check(f"{kind}: listening goes on after Send", later, later[-1] if later else "")


def enter(kind, web):
    open_boxes(web, "box" if web else "line")
    listen()
    speech = Speech()
    speech.wait()
    tap(ENTER)
    ok = wait(lambda: any(k == "sent" and t > speech.end for t, k, _ in events), 6)
    sent = [(t, value) for t, k, value in events if k == "sent" and t > speech.end]
    check(f"{kind}: Enter sends the finished text", ok and heard(sent[0][1]) >= 0.7,
          f"{sent[0][0] - speech.end:.1f} s: {sent[0][1]}" if sent else "nothing sent")
    settle()
    check(f"{kind}: nothing comes after Enter", text().strip() == "" and not microphone_on(), text())


def restart_while_finishing(kind, web):
    open_boxes(web)
    listen()
    speech = Speech()
    speech.wait()
    shown = text()
    tap(stop_button)
    do("restart")
    final = settle()
    check(f"{kind}: a restarted box keeps the last words", heard(final) >= max(0.65, heard(shown)), f"shown {heard(shown):.0%}, then {heard(final):.0%}: {final}")


def other_field_while_finishing(kind, web):
    open_boxes(web)
    listen()
    speech = Speech()
    speech.wait()
    shell(f"input tap {stop_button[0]} {stop_button[1]} & sleep 0.2; am broadcast -a benboard.voicebox.DO --es do other")
    settle()
    time.sleep(3)
    do("read")
    wait(lambda: any(k == "field" and t > speech.end for t, k, _ in events), 5)
    at_end = next((value for t, k, value in reversed(events) if k == "field" and t > speech.end), None)
    moved = next((t for t, k, value in reversed(events) if k == "command" and value == "other"), 0)
    field = [value for t, k, value in events if k == "other" and t > speech.start]
    late = [value for t, k, value in events if k == "text" and t > moved]
    check(f"{kind}: the last words never go into another field", moved and at_end == "Other " and all(value == "Other " for value in field),
          f"other field at the end: {at_end!r}, on the way: {field} | first field after the move: {late or 'unchanged'}")


def pauses():
    open_boxes(False)
    ok = listen()
    Speech().wait()
    check("A pause of 10 seconds: the sign stays", "Listening" in nodes())
    on = True
    for _ in range(10):
        on = on and microphone_on()
        time.sleep(1)
    check("A pause of 10 seconds: the microphone stays on", ok and on)
    picture("after-a-pause")
    Speech("second").wait()
    time.sleep(1)
    final = stop_listening()
    both = f"{SPOKEN} {SECOND}"
    check("Words from before and after a pause are there once", heard(final, both) >= 0.7 and len(words(final)) <= 1.2 * len(words(both)), final)

    open_boxes(False)
    ok = listen()
    speech = Speech()
    speech.wait()
    time.sleep(20)
    on = microphone_on()
    off = wait(lambda: not microphone_on(), 25, 0.5)
    seconds = time.time() - speech.end
    final = settle()
    check("Quiet after speech: stops by itself after about 30 seconds", ok and on and off and 25 < seconds < 40, f"{seconds:.0f} s")
    check("Quiet after speech: the words are kept", heard(final) >= 0.7 and len(words(final)) <= 1.2 * len(words(SPOKEN)), final)

    open_boxes(False)
    ok = listen()
    start = time.time()
    time.sleep(20)
    on = microphone_on()
    off = wait(lambda: not microphone_on(), 25, 0.5)
    seconds = time.time() - start
    check("No speech at all: stops by itself after about 30 seconds", ok and on and off and 25 < seconds < 40, f"{seconds:.0f} s")
    check("No speech at all: nothing is written", settle() == "", text())


def long_talk():
    open_voice_settings()
    toggle("Long-form voice input", "Auto-stop on silence")
    open_boxes(False)
    ok = listen()
    start = time.time()
    said = []
    while time.time() - start < 45:
        Speech().wait()
        said.append(SPOKEN)
    on = microphone_on()
    check("Talking for 45 seconds with long-form off: still listening", ok and on, f"{time.time() - start:.0f} s")
    time.sleep(1)
    final = stop_listening()
    spoken = " ".join(said)
    check("Talking for 45 seconds: the words are there once", heard(final, spoken) >= 0.6 and len(words(final)) <= 1.2 * len(words(spoken)), final)
    open_voice_settings()
    toggle("Long-form voice input", "Auto-stop on silence")


def open_voice_settings():
    microphone.active = False
    shell("am force-stop benboard.voicebox")
    shell(f"am start -W -n {APP}/org.futo.inputmethod.latin.uix.settings.SettingsActivity --es navDest voiceInput")
    wait(lambda: setting("Show words while you speak"), 15)


def toggle(*names):
    for name in names:
        point = setting(name)
        if point is None:
            shell("input swipe 700 2400 700 1000 600")
            time.sleep(1)
            point = setting(name)
        check(f"Setting found: {name}", point)
        if point:
            tap(point)
        time.sleep(1)


def ways_to_stop():
    def start():
        open_boxes(False)
        ok = listen()
        speech = Speech()
        wait_for_words(3)
        return ok, speech

    def expect_off(name, ok, speech):
        off = wait(lambda: not microphone_on(), 2)
        microphone.active = False
        time.sleep(0.5)
        shown = text()
        time.sleep(3)
        check(f"{name} turns the microphone off", ok and off)
        check(f"{name} keeps the words and adds none later", shown and text() == shown, text())
        speech.stop()

    ok, speech = start()
    shell("input keyevent KEYCODE_BACK")
    expect_off("Hiding the keyboard", ok, speech)

    ok, speech = start()
    shell("input keyevent KEYCODE_SLEEP")
    expect_off("Locking the screen", ok, speech)
    shell("input keyevent KEYCODE_WAKEUP")
    shell("wm dismiss-keyguard")
    time.sleep(2)

    ok, speech = start()
    tap(EMOJI)
    expect_off("Opening the emoji panel", ok, speech)
    picture("emoji-panel")

    ok, speech = start()
    shell("input keyevent KEYCODE_HOME")
    expect_off("Leaving the app", ok, speech)


def voice_window():
    open_boxes(False, "password")
    listen()
    time.sleep(1)
    found = nodes()
    picture("password-voice-window")
    check("Password box: no live dictation", "Listening" not in found and "Stop" not in found)
    shell("input keyevent KEYCODE_BACK")
    time.sleep(1)

    open_voice_settings()
    picture("switch")
    toggle("Show words while you speak")
    picture("switch-off")

    open_boxes(False)
    on = listen()
    speech = Speech()
    time.sleep(2)
    found = nodes()
    picture("switch-off-voice-window")
    check("Switch off: the voice window opens", on and "Stop" not in found)
    check("Switch off: no words before the end", text() == "", text())
    speech.wait()
    final = settle(30)
    check("Switch off: the words come at the end", heard(final) >= 0.7, final)


def private_log():
    log = adb("logcat", "-d", "-v", "threadtime")
    lines = [line for line in log.splitlines() if " VOICEBOX" not in line]
    with open(f"{OUT}/logcat.txt", "w") as f:
        f.write("\n".join(lines))
    leaks = [line for line in lines if re.search(r"station tomorrow|blue folder|lunch together|loaves of bread|small cake|meet you at the station", line, re.I)]
    tags = sorted({re.split(r"\s+", line, maxsplit=6)[5] for line in leaks if len(re.split(r"\s+", line, maxsplit=6)) > 5})
    check("No dictated words in the phone's log", not leaks, f"{len(leaks)} lines from {tags}")
    crashes = []
    for i, line in enumerate(lines):
        if "FATAL EXCEPTION" in line or "Fatal signal" in line:
            if "benboard" in "\n".join(lines[i:i + 4]):
                crashes.append(line)
    check("No crashes in benboard", not crashes, str(crashes[:3]))


def main():
    global microphone
    make_sounds()
    microphone = Microphone()
    threading.Thread(target=follow_boxes, daemon=True).start()
    steps = []
    for kind, web in (("Android box", False), ("Browser box", True)):
        for step in (words_and_stop, typing, cursor_moved, send_while_listening, enter, restart_while_finishing,
                     other_field_while_finishing):
            steps.append(lambda step=step, kind=kind, web=web: step(kind, web))
    steps += [pauses, long_talk, ways_to_stop, voice_window, private_log]
    if not sound_arrives() or "SOUND_ONLY" in os.environ:
        steps = [private_log]
    for step in steps:
        try:
            step()
        except Exception as e:
            check(f"step failed: {type(e).__name__}", False, str(e))
            picture(f"failed-{len(results)}")
        if step is not private_log:
            stop_listening()

    with open(f"{OUT}/dumps.txt", "w") as f:
        f.write(shell("dumpsys audio") + shell("dumpsys input_method"))
    with open(f"{OUT}/events.json", "w") as f:
        json.dump(events, f, indent=1)
    failed = [name for name, ok, _ in results if not ok]
    summary = "\n".join(f"- {'✅' if ok else '❌'} {name}{': ' + detail if detail else ''}" for name, ok, detail in results)
    with open(f"{OUT}/results.md", "w") as f:
        f.write(summary + "\n")
    if "GITHUB_STEP_SUMMARY" in os.environ:
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as f:
            f.write("### Live dictation on a virtual phone\n" + summary + "\n")
    print(f"{len(results) - len(failed)} of {len(results)} passed")
    subprocess.run([ADB, "emu", "kill"])
    sys.exit(1 if failed else 0)


main()
