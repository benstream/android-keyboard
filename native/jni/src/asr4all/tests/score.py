"""Counts wrong words. Usage: score.py <words.txt> <recognised.txt>. The recording may stop early."""
import re
import sys


def words(path):
    text = open(path, encoding="utf-8").read().lower().replace("o'clock", "oclock")
    return re.sub(r"[^a-z0-9 ]", " ", text).split()


def distances(expected, heard):
    """Word edit distances from every start of `expected` to all of `heard`."""
    column = list(range(len(expected) + 1))
    for word in heard:
        previous, column[0] = column[0], column[0] + 1
        for i, other in enumerate(expected, 1):
            previous, column[i] = column[i], min(column[i] + 1, column[i - 1] + 1, previous + (word != other))
    return column


expected, heard = words(sys.argv[1]), words(sys.argv[2])
wrong, count = min((d, n) for n, d in enumerate(distances(expected, heard)))
print(f"{wrong} wrong of {count} words")
