"""Checks that starting again after a key press loses no words.

Usage: score_splits.py <recording> <output of asr4all_host --splits> [the same without a dictionary]

The first line of the output is the text without a split. Each other line has the split position and
the text before and after it. A split in a pause should change nothing. One inside a word breaks it.
"""
import array
import collections
import re
import sys


def words(text):
    return re.sub(r"[^a-z0-9 ]", " ", text.lower()).split()


def distance(a, b):
    row = list(range(len(b) + 1))
    for i, x in enumerate(a, 1):
        previous, row[0] = row[0], i
        for j, y in enumerate(b, 1):
            previous, row[j] = row[j], min(row[j] + 1, row[j - 1] + 1, previous + (x != y))
    return row[-1]


def read(path):
    whole, *splits = open(path, encoding="utf-8").read().splitlines()
    return words(whole), [(int(p), b, a) for p, b, a in (line.split("\t") for line in splits)]


audio = array.array("f", open(sys.argv[1], "rb").read())
whole, splits = read(sys.argv[2])


def is_pause(position):
    around = audio[max(0, position - 100) * 16:(position + 100) * 16]
    return sum(s * s for s in around) / max(1, len(around)) < 0.005 ** 2


for name, group in (("in a pause", [s for s in splits if is_pause(s[0])]), ("in speech", [s for s in splits if not is_pause(s[0])])):
    results = sorted(((distance(whole, words(b) + words(a)), len(whole) - len(words(b)) - len(words(a)), p, b[-50:], a[:50]) for p, b, a in group), reverse=True)
    print(f"{name}: {len(group)} splits, different words {dict(sorted(collections.Counter(r[0] for r in results).items()))}, "
          f"fewer words {dict(sorted(collections.Counter(r[1] for r in results).items()))}")
    for different, fewer, position, before, after in results[:4]:
        print(f"  {different} different, {fewer} fewer at {position} ms: ...{before} | {after}...")

if len(sys.argv) > 3:
    # Words held back for the dictionary must still be in the text that is shown
    plain = read(sys.argv[3])[1]
    missing = collections.Counter(len(words(p[1])) - len(words(d[1])) for p, d in zip(plain, splits))
    print("words missing from the shown text because of the dictionary:", dict(sorted(missing.items())))
