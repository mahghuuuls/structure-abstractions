"""Checks /structureabstractions inspect replies against the template, the sidecar and the world.

Usage (from the repository root):
  python verification/worldcheck/check_inspect.py <server log> <world folder> <template .nbt> <sidecar .sa.json>

For every placement the log shows an inspect reply for, it works out on its own (rotation rule
in check_placements.py, not the library's code) where the template's entrance routes, their
supports and its markers must be for the recorded anchor and rotation, and compares that with
what inspect printed, and the same for the structure space and the terrain-change space (clear
spaces plus declared terrain change). It also checks the rotation's compass name and, in the
saved world: a chest facing the printed way at each "loot" marker; air in every entrance route
cell; and in every clear-space cell that the template does not fill with a block, air, or else a
plant, leaf, log or snow block, which later decoration puts there and which is listed, not
counted. Prints one line per placement, the rotations seen, and a summary; exit code 1 on any
difference.
"""
import importlib.util
import json
import os
import re
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

COMPASS = {0: "north", 90: "east", 180: "south", 270: "west"}
# Block ids later decoration places: leaves, logs, grass and flowers, mushrooms, snow layer,
# vines, double plants, reeds, cactus, pumpkin, melon, cobweb, dead bush.
DECORATION = {18, 161, 17, 162, 31, 37, 38, 39, 40, 78, 106, 175, 83, 81, 86, 103, 30, 32}
BOX = re.compile(r"(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)")
LINE = re.compile(r"\[/structureabstractions inspect (\d+)\] (.*)$")


def turn_box(b, sx, sz, turns, anchor):
    (x1, y1, z1), (x2, y2, z2) = b
    ax, ay, az = anchor
    p1 = cp.rotated(x1, z1, sx, sz, turns)
    p2 = cp.rotated(x2, z2, sx, sz, turns)
    return (ax + min(p1[0], p2[0]), ay + min(y1, y2), az + min(p1[1], p2[1]),
            ax + max(p1[0], p2[0]), ay + max(y1, y2), az + max(p1[1], p2[1]))


def main():
    log, world_folder, template_path, sidecar_path = sys.argv[1:5]
    tpl = cp.read_gzip_nbt(template_path)
    sx, sy, sz = tpl["size"]
    palette = [p["Name"] for p in tpl["palette"]]
    filled = [tuple(b["pos"]) for b in tpl["blocks"] if palette[b["state"]] != "minecraft:air"]
    with open(sidecar_path, encoding="utf-8") as f:
        side = json.load(f)
    if side.get("structure_space"):
        structure_decl = [tuple(map(tuple, b)) for b in side["structure_space"]]
    else:
        xs = [p[0] for p in filled]; ys = [p[1] for p in filled]; zs = [p[2] for p in filled]
        structure_decl = [((min(xs), min(ys), min(zs)), (max(xs), max(ys), max(zs)))]
    clear_decl = [tuple(map(tuple, b)) for b in side.get("clear", [])]
    change_decl = clear_decl + [tuple(map(tuple, b)) for b in side.get("terrain_change", [])]
    replies = {}
    with open(log, encoding="utf-8", errors="replace") as f:
        for line in f:
            m = LINE.search(line.rstrip("\n"))
            if m:
                replies.setdefault(int(m.group(1)), []).append(m.group(2))
    ids = cp.block_ids(world_folder)
    world = cp.World(world_folder)
    problems = 0
    seen = {}
    decoration_cells = 0
    excused = []
    clear_cells = route_cells = 0
    for pid in sorted(replies):
        lines = replies[pid]
        head = next(l for l in lines if l.startswith("anchor "))
        m = re.match(r"anchor (-?\d+) (-?\d+) (-?\d+) rotation (\d+) \((\w+)\) dimension", head)
        anchor = tuple(int(v) for v in m.group(1, 2, 3))
        degrees, compass = int(m.group(4)), m.group(5)
        turns = degrees // 90
        seen[compass] = seen.get(compass, 0) + 1
        wrong = []
        if COMPASS[degrees] != compass:
            wrong.append("compass %s for %d" % (compass, degrees))
        routes = [tuple(int(v) for v in BOX.search(l).groups()) for l in lines if l.startswith("access route ")]
        want_routes = [turn_box(a["route"], sx, sz, turns, anchor) for a in side.get("access", [])]
        if routes != want_routes:
            wrong.append("routes %s, expected %s" % (routes, want_routes))
        support_line = next(l for l in lines if l.startswith("access support "))
        support = [tuple(int(v) for v in g) for g in BOX.findall(support_line)]
        want_support = [turn_box(s, sx, sz, turns, anchor) for a in side.get("access", []) for s in a["support"]]
        if support != want_support:
            wrong.append("support %s, expected %s" % (support, want_support))
        for label, decl in (("structure space ", structure_decl), ("terrain-change space ", change_decl)):
            printed_line = next(l for l in lines if l.startswith(label))
            printed = [tuple(int(v) for v in g) for g in BOX.findall(printed_line)]
            want = [turn_box(b, sx, sz, turns, anchor) for b in decl]
            if printed != want:
                wrong.append("%s%s, expected %s" % (label, printed, want))
        for r in want_routes:
            for x in range(r[0], r[3] + 1):
                for y in range(r[1], r[4] + 1):
                    for z in range(r[2], r[5] + 1):
                        route_cells += 1
                        got = world.block(x, y, z)
                        if got is None or got[0] != 0:
                            wrong.append("route cell %d %d %d is %s, not air" % (x, y, z, got))
        filled_world = set()
        for (x, y, z) in filled:
            rx, rz = cp.rotated(x, z, sx, sz, turns)
            filled_world.add((anchor[0] + rx, anchor[1] + y, anchor[2] + rz))
        for c in [turn_box(b, sx, sz, turns, anchor) for b in clear_decl]:
            for x in range(c[0], c[3] + 1):
                for y in range(c[1], c[4] + 1):
                    for z in range(c[2], c[5] + 1):
                        if (x, y, z) in filled_world:
                            continue
                        clear_cells += 1
                        got = world.block(x, y, z)
                        if got is not None and got[0] in DECORATION:
                            decoration_cells += 1
                            excused.append("#%d %d %d %d block %s" % (pid, x, y, z, got))
                        elif got is None or got[0] != 0:
                            wrong.append("clear cell %d %d %d is %s" % (x, y, z, got))
        markers = [l for l in lines if l.startswith("marker ")]
        if len(markers) != len(side.get("markers", [])):
            wrong.append("%d markers printed, %d declared" % (len(markers), len(side.get("markers", []))))
        for decl, printed in zip(side.get("markers", []), markers):
            mm = re.match(r"marker (\S+) at (-?\d+) (-?\d+) (-?\d+) facing (\w+)", printed)
            pos = tuple(int(v) for v in mm.group(2, 3, 4))
            x, y, z = decl["pos"]
            rx, rz = cp.rotated(x, z, sx, sz, turns)
            want_pos = (anchor[0] + rx, anchor[1] + y, anchor[2] + rz)
            want_facing = cp.turned(decl["facing"], turns)
            if pos != want_pos or mm.group(5) != want_facing:
                wrong.append("marker at %s facing %s, expected %s facing %s" % (pos, mm.group(5), want_pos, want_facing))
            got = world.block(*pos)
            if decl["name"] == "loot" and (got is None or got[0] != ids["minecraft:chest"] or got[1] != cp.CHEST_META[want_facing]):
                wrong.append("world block at marker is %s, expected chest facing %s" % (got, want_facing))
        problems += len(wrong)
        print("#%d anchor %d %d %d rotation %d (%s): %s" % ((pid,) + anchor + (degrees, compass, "; ".join(wrong) if wrong else
              "routes, supports, structure and terrain-change spaces, marker, chest, route air and clear-space cells all match")))
    print("ROTATIONS " + ", ".join("%s %d" % (k, seen[k]) for k in ("north", "east", "south", "west") if k in seen))
    for line in excused:
        print("EXCUSED clear cell holding a decoration block: " + line)
    print("WORLD route_cells=%d clear_cells=%d clear_cells_with_later_decoration=%d" % (route_cells, clear_cells, decoration_cells))
    print("SUMMARY inspected=%d problems=%d" % (len(replies), problems))
    sys.exit(1 if problems or not replies else 0)


if __name__ == "__main__":
    main()
