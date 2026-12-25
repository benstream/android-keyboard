import subprocess, sys, os
out = sys.argv[1]
text = """I left the house a little after nine this morning. The bus was late again, so I walked to the station.
On the way I stopped at the bakery and bought two loaves of bread. The woman behind the counter said the ovens had been broken since Tuesday.
Could you please check whether the blue folder is still on my desk? I think I left it next to the printer.
We need to order more paper before Friday. There are only three boxes left in the cupboard.
My sister is coming to visit next weekend with her two dogs. They are very friendly, but they bark whenever somebody rings the doorbell.
If the weather is good, we could take them to the beach. Otherwise we will stay at home and watch a film.
The new kitchen table should arrive on Wednesday afternoon. Someone has to be at home to sign for the delivery.
I tried the soup recipe you sent me yesterday. It was delicious, although I used less salt and a bit more garlic.
Remember to water the plants while we are away. The big one near the window needs more water than the others.
The meeting has been moved to four o'clock because the manager is stuck in traffic. Please tell the others.
I finished reading that book about the history of bridges. The chapter about wooden bridges was my favourite part.
Let me know when you get home, and drive carefully. The roads are still wet from the storm last night.""".split("\n")
words = []
parts = []
for i, line in enumerate(text):
    for j, sentence in enumerate(s for s in line.replace("? ", "?|").replace(". ", ".|").split("|")):
        p = f"{out}/s{i}_{j}.wav"
        subprocess.run(["espeak-ng", "-v", "en-us", "-s", "150", "-w", p, sentence], check=True)
        parts.append(p); words.append(sentence)
raw = b""
import random
random.seed(1)
for p, s in zip(parts, words):
    pcm = subprocess.run(["ffmpeg", "-loglevel", "error", "-i", p, "-af", "silenceremove=stop_periods=-1:stop_duration=0.3:stop_threshold=-50dB", "-ar", "16000", "-ac", "1", "-f", "f32le", "-"], check=True, capture_output=True).stdout
    gap = int(16000 * random.choice([0.35, 0.7, 0.9]))
    import array
    noise = array.array("f", [random.gauss(0, 0.0008) for _ in range(gap)]).tobytes()
    raw += pcm + noise
    print(round(len(raw) / 64000, 1), "s", len(s.split()), "words")
open(f"{out}/speech.raw", "wb").write(raw)
with open(f"{out}/words.txt", "w") as f:
    n = 0
    f.write(" ".join(words))
