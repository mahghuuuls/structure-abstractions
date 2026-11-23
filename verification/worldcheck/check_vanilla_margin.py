"""Checks that library placements keep the vanilla margin (REQ-018, REQ-026) in a saved world.

Usage (from the repository root):
  python verification/worldcheck/check_vanilla_margin.py <world folder> [<server log>]

Reads the overworld's saved vanilla structure records (data/Village.dat, Temple.dat, Mineshaft.dat,
Stronghold.dat, Monument.dat, Mansion.dat) and the library's ledger (data/
structureabstractions_ledger.dat). Every piece is given the box the library keeps clear of, by the
owner's rules, written here again without the mod's code: villages and temples from the bottom
to the top of the world (an igloo over 7 columns every way from its saved corner), monuments and
mansions from the bottom to their top, mineshafts from one block below their box, others as saved.
Every placement that holds space (not RELEASED) must keep its structure, terrain-change, route and
support boxes out of each counted box grown by 4 columns in X and Z (not in height).

Prints, per structure, the pieces read; per placement, the smallest column gap to a village or
temple piece; the placements standing over mineshaft or stronghold pieces (columns shared, at
other heights); and, with a log, the "vanilla" rejections by structure. Exit code 1 when a
placement breaks the margin, or when the world has no village piece to check against.
"""
import importlib.util
import os
import re
import sys
from collections import Counter

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

TOP = 255
MARGIN = 4
NAMES = ["Village", "Temple", "Mineshaft", "Stronghold", "Monument", "Mansion"]


def counted(name, piece, b):
    x0, y0, z0, x1, y1, z1 = b
    if name == "Temple" and piece == "Iglu":
        return (x0 - 7, 0, z0 - 7, x0 + 7, max(TOP, y1), z0 + 7)
    if name == "Mineshaft":
        return (x0, y0 - 1, z0, x1, y1, z1)
    if name in ("Village", "Temple"):
        return (x0, 0, z0, x1, max(TOP, y1), z1)
    if name in ("Monument", "Fortress", "Mansion"):
        return (x0, 0, z0, x1, y1, z1)
    return tuple(b)


def grown(b):
    return (b[0] - MARGIN, b[1], b[2] - MARGIN, b[3] + MARGIN, b[4], b[5] + MARGIN)


def meet(a, b):
    return a[0] <= b[3] and b[0] <= a[3] and a[1] <= b[4] and b[1] <= a[4] and a[2] <= b[5] and b[2] <= a[5]


def columns_meet(a, b):
    return a[0] <= b[3] and b[0] <= a[3] and a[2] <= b[5] and b[2] <= a[5]


def gap(a, b):
    """Empty columns between two boxes, by the larger of the X and Z gaps (0 when columns meet)."""
    gx = max(0, b[0] - a[3] - 1, a[0] - b[3] - 1)
    gz = max(0, b[2] - a[5] - 1, a[2] - b[5] - 1)
    return max(gx, gz)


def pieces(world):
    out = []
    for name in NAMES:
        path = os.path.join(world, "data", name + ".dat")
        if not os.path.exists(path):
            continue
        features = cp.read_gzip_nbt(path)["data"].get("Features", {})
        for key, start in features.items():
            if start.get("id") == "INVALID":
                continue
            for child in start.get("Children", []):
                bb = tuple(child.get("BB", []))
                if len(bb) == 6:
                    out.append((name, key, child.get("id", "?"), bb, counted(name, child.get("id", "?"), bb)))
    return out


def placements(world):
    ledger = cp.read_gzip_nbt(os.path.join(world, "data", "structureabstractions_ledger.dat"))["data"]
    out = []
    for p in ledger.get("placements", []):
        if p.get("state") == "RELEASED":
            continue
        spaces = [tuple(b) for k in ("structure", "terrain", "routes", "support") for b in p.get(k, [])]
        out.append((p["id"], p["type"], tuple(p["anchor"]), p.get("state"), spaces))
    return out


def main():
    world = sys.argv[1]
    log = sys.argv[2] if len(sys.argv) > 2 else None
    ps = pieces(world)
    pl = placements(world)
    print("pieces read: " + ", ".join("%s %d" % (n, c) for n, c in sorted(Counter(p[0] for p in ps).items())))
    print("placements holding space: %d" % len(pl))
    broken = []
    over_deep = []
    near_rows = []
    for pid, ptype, anchor, state, spaces in pl:
        nearest = None
        for name, key, cid, bb, cb in ps:
            g = grown(cb)
            if any(meet(g, s) for s in spaces):
                broken.append((pid, ptype, anchor, name, key, cid, bb, cb))
            if name in ("Village", "Temple"):
                d = min(gap(cb, s) for s in spaces)
                if nearest is None or d < nearest[0]:
                    nearest = (d, name, key, cid)
            if name in ("Mineshaft", "Stronghold") and any(columns_meet(cb, s) for s in spaces):
                over_deep.append((pid, anchor, name, key, cid, bb))
        if nearest is not None and nearest[0] < 16:
            near_rows.append((pid, anchor, nearest))
    print("placements within 15 columns of a village or temple piece (id, anchor, empty columns, piece):")
    for pid, anchor, (d, name, key, cid) in sorted(near_rows, key=lambda r: r[2][0]):
        print("  #%d at %s: %d columns from %s %s piece %s" % (pid, anchor, d, name, key, cid))
    over = sorted({pid for pid, *_ in over_deep})
    print("placements over mineshaft or stronghold pieces (columns shared, heights apart): %d placements, %d piece pairs" % (len(over), len(over_deep)))
    for pid in over:
        rows = [r for r in over_deep if r[0] == pid]
        gaps = [r[1][1] - r[5][4] - 1 for r in rows]
        print("  #%d at %s over %d %s piece(s); the nearest is %d blocks below the anchor" % (pid, rows[0][1], len(rows), rows[0][2], min(gaps)))
    if log:
        reasons = Counter()
        pat = re.compile(r"rejected: vanilla \((\w+) piece ")
        with open(log, encoding="utf-8", errors="replace") as f:
            for line in f:
                m = pat.search(line)
                if m:
                    reasons[m.group(1)] += 1
        print("vanilla rejections in the log by structure: " + (", ".join("%s %d" % kv for kv in sorted(reasons.items())) or "none"))
    for pid, ptype, anchor, name, key, cid, bb, cb in broken:
        print("BROKEN: placement #%d %s at %s meets %s %s piece %s saved %s counted %s grown by %d" % (pid, ptype, anchor, name, key, cid,
                                                                                                    list(bb), list(cb), MARGIN))
    if not any(p[0] == "Village" for p in ps):
        print("FAIL: no village piece in this world")
        return 1
    bad = sorted({b[0] for b in broken})
    print("FAIL: %d placement(s) break the margin (%s), %d piece(s) met" % (len(bad), ", ".join("#%d" % b for b in bad), len(broken)) if broken
          else "OK: every placement keeps the margin")
    return 1 if broken else 0


if __name__ == "__main__":
    sys.exit(main())
