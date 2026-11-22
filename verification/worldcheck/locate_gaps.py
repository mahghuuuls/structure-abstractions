"""Smallest horizontal gap between the structure spaces that /structureabstractions locate printed.

Usage (from the repository root):
  python verification/worldcheck/locate_gaps.py <server log> <structure type>

Reads the "spans x1 y1 z1 to x2 y2 z2" of every locate line for the type and prints the number of
lines read and the smallest gap (empty columns, the larger of the X and Z gaps) with the pair.
"""
import re
import sys


def gap(a, b):
    gx = max(0, b[1] - a[3] - 1, a[1] - b[3] - 1)
    gz = max(0, b[2] - a[4] - 1, a[2] - b[4] - 1)
    return max(gx, gz)


def main():
    log, type_id = sys.argv[1], sys.argv[2]
    pattern = re.compile(r"locate " + re.escape(type_id) + r"\] #(\d+) anchor .* spans (-?\d+) (-?\d+) (-?\d+) to (-?\d+) (-?\d+) (-?\d+)")
    spans = []
    with open(log, encoding="utf-8", errors="replace") as f:
        for line in f:
            m = pattern.search(line)
            if m:
                v = [int(x) for x in m.groups()]
                spans.append((v[0], v[1], v[3], v[4], v[6]))
    pairs = sorted((gap(a, b), a[0], b[0]) for i, a in enumerate(spans) for b in spans[i + 1:])
    print("locate lines read: %d" % len(spans))
    if pairs:
        print("smallest gap %d, between #%d and #%d" % pairs[0])


if __name__ == "__main__":
    main()
