"""Says for each requested placement what the saved world itself shows of its build.

Usage (from the repository root):
  python verification/worldcheck/check_request_builds.py <world folder> [--structures <folder of the templates>]

Reads the request file, the region files and the template files with its own reader, independent of
the library's code, and turns the templates by its own rule. For each placement it counts its
chunks (those its structure or terrain space touches), how many of them are saved, how many hold
the stamp with the token of the record, and how many template blocks are in the world. Rules:
- all chunks stamped: every template block is there (give a world nobody changed since);
- the record says that the build was found saved: all chunks are stamped.
Also counts the items, or the loot table, of the chest at the marker "loot".
Prints one line per placement; "shows" is FINISHED when all its chunks are stamped, NOTHING when
none of its template blocks is saved, and PART otherwise. Exit code 1 when a rule is broken.
"""
import argparse
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_placements as cp

PILOT = "src/pilot/resources/assets/structureabstractionspilot/structures"
STAMPS = "StructureAbstractionsBuilds"


def chunks_of(p):
    out = set()
    for x1, _, z1, x2, _, z2 in p["structure"] + p["terrain"]:
        out.update((cx, cz) for cx in range(x1 >> 4, (x2 >> 4) + 1) for cz in range(z1 >> 4, (z2 >> 4) + 1))
    return sorted(out)


def template_blocks(p, structures):
    """World position and block name of every block of the template that is not air."""
    t = cp.read_gzip_nbt(os.path.join(structures, p["template"].split(":")[1] + ".nbt"))
    sx, _, sz = t["size"]
    ax, ay, az = p["anchor"]
    for b in t["blocks"]:
        name = t["palette"][b["state"]]["Name"]
        if name != "minecraft:air":
            x, y, z = b["pos"]
            rx, rz = cp.rotated(x, z, sx, sz, p["rotation"])
            yield (ax + rx, ay + y, az + rz), name


def loot(world, p):
    for m in p["request"]["markers"]:
        if m["name"] == "loot":
            x, y, z = m["at"]
            root = world.root(x >> 4, z >> 4)
            for t in root["Level"].get("TileEntities", []) if root else []:
                if (t["x"], t["y"], t["z"]) == (x, y, z):
                    return "loot table" if "LootTable" in t else "%d stacks" % len(t.get("Items", []))
            return "no chest"
    return "no marker"


def main():
    args = argparse.ArgumentParser()
    args.add_argument("world")
    args.add_argument("--structures", default=PILOT)
    args = args.parse_args()
    ids = cp.block_ids(args.world)
    path = os.path.join(args.world, "data", "structureabstractions_requests.dat")
    wrong = 0
    for p in cp.read_gzip_nbt(path)["placements"] if os.path.exists(path) else []:
        folder = args.world if p["dim"] == 0 else os.path.join(args.world, "DIM%d" % p["dim"])
        world = cp.World(folder)
        chunks = chunks_of(p)
        roots = [world.root(cx, cz) for cx, cz in chunks]
        saved = sum(r is not None for r in roots)
        stamped = sum(r is not None and r.get(STAMPS, {}).get(str(p["id"])) == p["request"]["token"] for r in roots)
        total = there = 0
        for (x, y, z), name in template_blocks(p, args.structures):
            total += 1
            there += name in ids and world.block_id(x, y, z) == ids[name]
        shows = "FINISHED" if stamped == len(chunks) else "NOTHING" if there == 0 else "PART"
        broken = []
        if stamped == len(chunks) and there != total:
            broken.append("every chunk is stamped, but template blocks are missing")
        if p["request"]["proven"] and stamped != len(chunks):
            broken.append("the record says the build was found saved, but a chunk has no stamp")
        wrong += len(broken)
        print("#%d key %r %s%s proven %d | shows %s: %d chunks, %d saved, %d stamped; %d of %d template blocks; %s%s" % (
            p["id"], p["request"]["key"], p["state"], " (" + p["reason"] + ")" if p.get("reason") else "", p["request"]["proven"], shows,
            len(chunks), saved, stamped, there, total, loot(world, p), "".join(" WRONG: " + b for b in broken)))
    print("%d broken rules" % wrong)
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
