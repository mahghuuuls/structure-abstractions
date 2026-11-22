"""Checks that a world explored with the library left land made without it alone.

Usage (from the repository root):
  python verification/worldcheck/check_old_terrain.py <world before, made without the library> <world after>

Reads the files directly with the reader in check_placements.py, independent of the library:
- old chunks are the chunks saved in the "before" world;
- no recorded placement's structure, terrain-change or entrance space may lie in an old chunk;
- no old chunk may gain blocks the pilot ruin is built from (stone bricks, mossy cobblestone,
  stone brick stairs);
- new chunks carry the library's new-terrain tag and old chunks do not.
Prints a summary; exit code 1 when any rule is broken.
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

TAG = "StructureAbstractionsNewTerrain"
PILOT_BLOCKS = {"minecraft:stonebrick", "minecraft:mossy_cobblestone", "minecraft:stone_brick_stairs"}


def chunk_roots(world_folder):
    """{(cx, cz): root compound} for every saved chunk of the overworld."""
    import struct
    import zlib
    import gzip
    out = {}
    region_dir = os.path.join(world_folder, "region")
    for fname in os.listdir(region_dir):
        parts = fname.split(".")
        if len(parts) != 4 or parts[3] != "mca":
            continue
        rx, rz = int(parts[1]), int(parts[2])
        with open(os.path.join(region_dir, fname), "rb") as f:
            data = f.read()
        for i in range(1024):
            loc = struct.unpack(">I", data[4 * i:4 * i + 4])[0]
            offset = (loc >> 8) * 4096
            if offset == 0:
                continue
            length, kind = struct.unpack(">ib", data[offset:offset + 5])
            raw = data[offset + 5:offset + 4 + length]
            root = cp.read_nbt(zlib.decompress(raw) if kind == 2 else gzip.decompress(raw))
            out[(rx * 32 + (i & 31), rz * 32 + (i >> 5))] = root
    return out


def pilot_count(root, wanted):
    n = 0
    for s in root["Level"].get("Sections", []):
        for b in s["Blocks"]:
            if (b & 0xFF) in wanted:
                n += 1
    return n


def main():
    before_folder, after_folder = sys.argv[1], sys.argv[2]
    ids = cp.block_ids(after_folder)
    wanted = {ids[n] for n in PILOT_BLOCKS}
    before = chunk_roots(before_folder)
    after = chunk_roots(after_folder)
    old = set(before)
    problems = []

    ledger = cp.read_gzip_nbt(os.path.join(after_folder, "data", "structureabstractions_ledger.dat"))["data"]
    for p in ledger["placements"]:
        boxes = p["structure"] + p["terrain"] + p["routes"] + p["support"]
        for b in boxes:
            for cx in range(b[0] >> 4, (b[3] >> 4) + 1):
                for cz in range(b[2] >> 4, (b[5] >> 4) + 1):
                    if (cx, cz) in old:
                        problems.append("placement #%d reaches old chunk %d,%d" % (p["id"], cx, cz))

    gained = 0
    for key in old:
        if key not in after:
            continue
        delta = pilot_count(after[key], wanted) - pilot_count(before[key], wanted)
        if delta > 0:
            gained += 1
            problems.append("old chunk %d,%d gained %d pilot blocks" % (key[0], key[1], delta))

    old_tagged = [k for k in old if k in after and after[k].get(TAG)]
    new_chunks = [k for k in after if k not in old]
    new_untagged = [k for k in new_chunks if not after[k].get(TAG)]
    for k in old_tagged[:5]:
        problems.append("old chunk %d,%d carries the new-terrain tag" % k)
    for k in new_untagged[:5]:
        problems.append("new chunk %d,%d has no new-terrain tag" % k)

    for line in problems[:20]:
        print("PROBLEM " + line)
    print("SUMMARY old_chunks=%d new_chunks=%d placements=%d old_chunks_gaining_pilot_blocks=%d old_tagged=%d new_untagged=%d problems=%d" % (
        len(old), len(new_chunks), len(ledger["placements"]), gained, len(old_tagged), len(new_untagged), len(problems)))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
