"""Counts words lost, doubled or changed by a split. Usage: score_splits.py <output of asr4all_host --splits>

The first line is the text without a split. Each other line has the split position and the text before
and after it. A split inside a word may change that word, so up to 2 different words are normal.
"""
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


whole, *splits = open(sys.argv[1], encoding="utf-8").read().splitlines()
whole = words(whole)
counts, worst = collections.Counter(), []
for line in splits:
    position, before, after = line.split("\t")
    different = distance(whole, words(before) + words(after))
    counts[different] += 1
    worst.append((different, int(position), before[-60:], after[:60]))
print("different words: splits", dict(sorted(counts.items())))
for different, position, before, after in sorted(worst, reverse=True)[:6]:
    print(f"  {different} at {position} ms: ...{before} | {after}...")
