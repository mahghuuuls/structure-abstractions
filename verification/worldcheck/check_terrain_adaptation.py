"""Checks the terrain adaptation of placed structures against the same world generated without them.

Usage (from the repository root):
  python verification/worldcheck/check_terrain_adaptation.py <world with placements> <world without> <template .nbt> <sidecar .sa.json> [<template id>] [--include-test]

Both worlds need the same seed and settings; the second one is generated without the
placements (for the pilot: ruin chance 0, so the library writes nothing). Independent of the
library's code: it uses its own region and NBT reader (check_placements.py), its own rotation
rule and the template and sidecar files. For every completed placement of the template (test
placements only with --include-test), over the placement's columns from 8 blocks below the
template to its top:
- no gap: under every floor column (a template column whose lowest non-air block lies at or
  below the sidecar's ground_level) the block right under the lowest template block is ground:
  not air, a liquid, a plant, leaves, a log, a snow layer, a web, a cactus or a gourd (the
  library's ground rule), whether the column stands above the surface or is sunk into it;
- foundation: every changed position under a floor column's lowest block is counted as
  foundation and must lie in the placement's recorded terrain-change space;
- every changed position is a template block position or lies in the recorded terrain-change
  space;
- removal: every position that holds a block in the world without and air in the world with
  lies in one of the template's clear spaces (sidecar, turned);
- around: in a band 8 columns wide around the placement's columns, at the same heights, no
  changed position holds, in either world, a block of the template's palette or cobblestone
  (the foundation's fallback block). Other changes there are counted by block.
"Changed" ignores two changes the game makes by itself: a leaf block whose only change is its
check-decay bit, and grass turning into dirt or back. Those are counted on their own line, as
are changes above the template in its columns (trees of neighbouring chunks may grow
differently once structures exist).
Prints one line per placement and a summary; exit code 1 on any problem or when no placement
was checked.
"""
import importlib.util
import json
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

# Blocks the library's ground rule passes over, by name, plus liquids. Air is id 0.
NOT_GROUND = {
    "minecraft:leaves", "minecraft:leaves2", "minecraft:log", "minecraft:log2",
    "minecraft:tallgrass", "minecraft:deadbush", "minecraft:yellow_flower", "minecraft:red_flower", "minecraft:sapling",
    "minecraft:brown_mushroom", "minecraft:red_mushroom", "minecraft:reeds", "minecraft:double_plant", "minecraft:waterlily",
    "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots", "minecraft:pumpkin_stem", "minecraft:melon_stem",
    "minecraft:vine", "minecraft:snow_layer", "minecraft:web", "minecraft:cactus", "minecraft:pumpkin", "minecraft:melon_block",
    "minecraft:water", "minecraft:flowing_water", "minecraft:lava", "minecraft:flowing_lava",
}
GRASS_DIRT = {"minecraft:grass", "minecraft:dirt"}
LEAVES = {"minecraft:leaves", "minecraft:leaves2"}


def turn_box(box, sx, sz, turns):
    (x1, y1, z1), (x2, y2, z2) = box
    ax, az = cp.rotated(x1, z1, sx, sz, turns)
    bx, bz = cp.rotated(x2, z2, sx, sz, turns)
    return (min(ax, bx), min(y1, y2), min(az, bz), max(ax, bx), max(y1, y2), max(az, bz))


def inside(boxes, x, y, z):
    return any(b[0] <= x <= b[3] and b[1] <= y <= b[4] and b[2] <= z <= b[5] for b in boxes)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    include_test = "--include-test" in sys.argv
    with_folder, without_folder, template_path, sidecar_path = args[:4]
    template_id = args[4] if len(args) > 4 else None
    ids = cp.block_ids(with_folder)
    names = {v: k for k, v in ids.items()}
    tpl = cp.read_gzip_nbt(template_path)
    sx, sy, sz = tpl["size"]
    palette = [p["Name"] for p in tpl["palette"]]
    solid = [(tuple(b["pos"]), palette[b["state"]]) for b in tpl["blocks"] if palette[b["state"]] != "minecraft:air"]
    with open(sidecar_path, encoding="utf-8") as f:
        sidecar = json.load(f)
    ground_level = sidecar.get("ground_level", 0)
    clear = sidecar.get("clear", [])
    lowest = {}
    for (x, y, z), _ in solid:
        if (x, z) not in lowest or y < lowest[(x, z)]:
            lowest[(x, z)] = y
    floor = {xz: y for xz, y in lowest.items() if y <= ground_level}

    ledger = cp.read_gzip_nbt(os.path.join(with_folder, "data", "structureabstractions_ledger.dat"))["data"]
    world = cp.World(with_folder)
    base = cp.World(without_folder)

    def name(b):
        return "minecraft:air" if b[0] == 0 else names.get(b[0], str(b[0]))

    def same(a, b):
        if a == b:
            return True
        na, nb = name(a), name(b)
        return na == nb and na in LEAVES and (a[1] ^ b[1]) == 8

    library_blocks = set(palette) - {"minecraft:air"} | {"minecraft:cobblestone"}
    around_kinds = {}
    totals = dict(placements=0, positions=0, changed=0, foundation=0, removed=0, gaps=0, problems=0, by_itself=0, above=0,
                  around_positions=0, around_changed=0)
    for p in ledger["placements"]:
        if template_id and p["template"] != template_id:
            continue
        if p["state"] != "COMPLETED" or (p.get("test") and not include_test):
            continue
        totals["placements"] += 1
        ax, ay, az = p["anchor"]
        turns = p["rotation"]
        terrain = [tuple(b) for b in p["terrain"]]
        written = set()
        for (x, y, z), _ in solid:
            rx, rz = cp.rotated(x, z, sx, sz, turns)
            written.add((ax + rx, ay + y, az + rz))
        clears = [tuple(v + o for v, o in zip(turn_box(b, sx, sz, turns), (ax, ay, az, ax, ay, az))) for b in clear]
        bottoms = {}
        for (x, z), y in floor.items():
            rx, rz = cp.rotated(x, z, sx, sz, turns)
            bottoms[(ax + rx, az + rz)] = ay + y
        rsx, rsz = (sz, sx) if turns % 2 else (sx, sz)
        problems = []
        changed = foundation = removed = by_itself = above = 0
        foundation_blocks = {}
        for x in range(ax, ax + rsx):
            for z in range(az, az + rsz):
                for y in range(ay - 8, ay + sy + 8):
                    a = world.block(x, y, z)
                    b = base.block(x, y, z)
                    if a is None or b is None:
                        problems.append("%d %d %d not saved in %s" % (x, y, z, "the world with" if a is None else "the world without"))
                        continue
                    if y < ay + sy:
                        totals["positions"] += 1
                    if same(a, b):
                        continue
                    if {name(a), name(b)} <= GRASS_DIRT:
                        by_itself += 1
                        continue
                    if y >= ay + sy:
                        above += 1
                        continue
                    changed += 1
                    pos = (x, y, z)
                    in_terrain = inside(terrain, x, y, z)
                    bottom = bottoms.get((x, z))
                    if bottom is not None and y < bottom:
                        foundation += 1
                        foundation_blocks[name(a)] = foundation_blocks.get(name(a), 0) + 1
                        if not in_terrain:
                            problems.append("foundation %d %d %d (%s, was %s) outside the terrain-change space" % (x, y, z, name(a), name(b)))
                    elif pos not in written and not in_terrain:
                        problems.append("%d %d %d changed from %s to %s outside the template blocks and the terrain-change space"
                                        % (x, y, z, name(b), name(a)))
                    if a[0] == 0 and b[0] != 0:
                        removed += 1
                        if not inside(clears, x, y, z):
                            problems.append("%d %d %d: %s removed outside the clear spaces" % (x, y, z, name(b)))
        gaps = 0
        for (x, z), bottom in bottoms.items():
            under = world.block(x, bottom - 1, z)
            if under is not None and under[0] != 0 and name(under) not in NOT_GROUND:
                continue
            gaps += 1
            problems.append("gap under %d %d %d: %s" % (x, bottom, z, "not saved" if under is None else name(under)))
        around = 0
        for x in range(ax - 8, ax + rsx + 8):
            for z in range(az - 8, az + rsz + 8):
                if ax <= x < ax + rsx and az <= z < az + rsz:
                    continue
                for y in range(ay - 8, ay + sy + 8):
                    a = world.block(x, y, z)
                    b = base.block(x, y, z)
                    if a is None or b is None:
                        continue
                    totals["around_positions"] += 1
                    if same(a, b) or {name(a), name(b)} <= GRASS_DIRT:
                        continue
                    around += 1
                    kind = "%s -> %s" % (name(b), name(a))
                    around_kinds[kind] = around_kinds.get(kind, 0) + 1
                    if name(a) in library_blocks or name(b) in library_blocks:
                        problems.append("%d %d %d next to the placement changed from %s to %s" % (x, y, z, name(b), name(a)))
        totals["around_changed"] += around
        totals["changed"] += changed
        totals["foundation"] += foundation
        totals["removed"] += removed
        totals["gaps"] += gaps
        totals["by_itself"] += by_itself
        totals["above"] += above
        totals["problems"] += len(problems)
        print("#%d anchor %d %d %d turns %d: %d floor columns, %d gaps; %d changed, %d foundation %s, %d removed; "
              "%d grass/dirt flips; %d changes above the template; %d changes around it; %d problems%s" % (
                  p["id"], ax, ay, az, turns, len(bottoms), gaps, changed, foundation,
                  json.dumps(foundation_blocks, sort_keys=True), removed, by_itself, above, around, len(problems),
                  ("; " + "; ".join(problems[:4])) if problems else ""))
    for kind, n in sorted(around_kinds.items(), key=lambda kv: -kv[1]):
        print("AROUND %d x %s" % (n, kind))
    print("SUMMARY " + " ".join("%s=%d" % kv for kv in totals.items()))
    sys.exit(1 if totals["problems"] or totals["placements"] == 0 else 0)


if __name__ == "__main__":
    main()
