"""Checks the recorded placements of a saved world against the reservation rules, reading the files directly.

Usage (from the repository root):
  python verification/worldcheck/check_ledger_spaces.py <world folder> [--gaps] [--include-test]

Reads the library's placement records with its own reader, independent of the library's code:
- no two placements' occupied spaces (structure plus terrain-change space) meet;
- no placement's occupied space meets another's entrance routes or their supports;
- every entrance route cell in the world is air or a ladder, and every supporting cell is a
  solid block (not air, not a liquid); one ENTRANCE line per placement gives the counts; for a
  placement built in parts, a cell in the population area of a part not built yet is counted apart,
  since that part is not written yet;
- with --gaps, the horizontal gap (empty columns, the larger of the X and Z gaps) between the
  structure spaces of every two placements against the larger of their two recorded clearances
  (32 when a record has none), and the smallest gap seen. Pairs that stand over common columns
  and whose records both name a spacing group that each lets the other share columns are the
  one exception; they are listed apart.
Test placements are left out of the gap check unless --include-test is given.
Prints a summary; exit code 1 when a rule is broken or a pair is closer than its clearance.
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

PASSABLE = {0, 65}  # air, ladder


def boxes(p, *keys):
    return [tuple(b) for k in keys for b in p[k]]


def meet(a, b):
    return a[0] <= b[3] and b[0] <= a[3] and a[1] <= b[4] and b[1] <= a[4] and a[2] <= b[5] and b[2] <= a[5]


def any_meet(xs, ys):
    return any(meet(a, b) for a in xs for b in ys)


def gap(a, b):
    gx = max(0, b[0] - a[3] - 1, a[0] - b[3] - 1)
    gz = max(0, b[2] - a[5] - 1, a[2] - b[5] - 1)
    return max(gx, gz)


def columns_meet(a, b):
    return a[0] <= b[3] and b[0] <= a[3] and a[2] <= b[5] and b[2] <= a[5]


def shares(p, q):
    gp, gq = p.get("group"), q.get("group")
    allowed = bool(gp) and bool(gq) and gq in p.get("shares", []) and gp in q.get("shares", [])
    return allowed and any(columns_meet(a, b) for a in boxes(p, "structure") for b in boxes(q, "structure"))


def unbuilt(p):
    """For a placement built in parts, the population areas (x1, z1, x2, z2) of its parts not built yet."""
    return [(q["chunk"][0] * 16 + 8, q["chunk"][1] * 16 + 8, q["chunk"][0] * 16 + 23, q["chunk"][1] * 16 + 23)
            for q in p.get("parts", []) if p.get("inParts") and isinstance(q, dict) and q["state"] != "BUILT"]


def waiting(areas, x, z):
    return any(a[0] <= x <= a[2] and a[1] <= z <= a[3] for a in areas)


def main():
    world_folder = sys.argv[1]
    gaps = "--gaps" in sys.argv
    include_test = "--include-test" in sys.argv
    ledger = cp.read_gzip_nbt(os.path.join(world_folder, "data", "structureabstractions_ledger.dat"))["data"]
    placements = [p for p in ledger["placements"] if p["state"] != "RELEASED"]
    world = cp.World(world_folder)
    problems = []
    route_cells = 0
    for i, p in enumerate(placements):
        occ = boxes(p, "structure", "terrain")
        for q in placements[i + 1:]:
            occ_q = boxes(q, "structure", "terrain")
            if any_meet(occ, occ_q):
                problems.append("#%d and #%d occupied spaces meet" % (p["id"], q["id"]))
            if any_meet(occ, boxes(q, "routes", "support")) or any_meet(occ_q, boxes(p, "routes", "support")):
                problems.append("#%d and #%d: one occupies the other's entrance" % (p["id"], q["id"]))
        air = ladders = solid = later = 0
        areas = unbuilt(p)
        for r in boxes(p, "routes"):
            for x in range(r[0], r[3] + 1):
                for y in range(r[1], r[4] + 1):
                    for z in range(r[2], r[5] + 1):
                        route_cells += 1
                        if waiting(areas, x, z):
                            later += 1
                            continue
                        got = world.block(x, y, z)
                        if got is None or got[0] not in PASSABLE:
                            problems.append("#%d route cell %d %d %d is %s" % (p["id"], x, y, z, got))
                        elif got[0] == 0:
                            air += 1
                        else:
                            ladders += 1
        for r in boxes(p, "support"):
            for x in range(r[0], r[3] + 1):
                for y in range(r[1], r[4] + 1):
                    for z in range(r[2], r[5] + 1):
                        if waiting(areas, x, z):
                            later += 1
                            continue
                        got = world.block(x, y, z)
                        if got is None or got[0] == 0 or got[0] in (8, 9, 10, 11):
                            problems.append("#%d support cell %d %d %d is %s" % (p["id"], x, y, z, got))
                        else:
                            solid += 1
        print("ENTRANCE #%d %s: route cells air %d, ladder %d; support cells solid %d%s" % (
            p["id"], p["type"], air, ladders, solid, "; cells in parts not built yet %d" % later if later else ""))
    smallest = None
    close = []
    shared = []
    if gaps:
        gapped = [p for p in placements if include_test or not p["test"]]
        for i, p in enumerate(gapped):
            for q in gapped[i + 1:]:
                g = min(gap(a, b) for a in boxes(p, "structure") for b in boxes(q, "structure"))
                if shares(p, q):
                    shared.append("#%d and #%d share columns by exception, gap %d" % (p["id"], q["id"], g))
                    continue
                need = max(p.get("clearance", 32), q.get("clearance", 32))
                smallest = g if smallest is None else min(smallest, g)
                if g < need:
                    close.append("#%d and #%d gap %d, clearance %d" % (p["id"], q["id"], g, need))
        for line in shared:
            print("SHARED " + line)
        for line in close[:20]:
            print("CLOSE " + line)
    for line in problems[:20]:
        print("PROBLEM " + line)
    print("SUMMARY placements=%d route_cells=%d problems=%d%s" % (
        len(placements), route_cells, len(problems),
        "" if not gaps else " gap_checked=%s smallest_gap=%s pairs_below_clearance=%d shared_by_exception=%d" % (
            "all" if include_test else "non-test", smallest, len(close), len(shared))))
    sys.exit(1 if problems or close else 0)


if __name__ == "__main__":
    main()
