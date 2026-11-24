"""Compares the blocks of chosen chunks in two saved copies of a world, reading the files directly.

Usage (from the repository root):
  python verification/worldcheck/compare_chunks.py <world before> <world after> [--ignore-leaf-decay] [--box x1,y1,z1,x2,y2,z2] [--all] <cx,cz> [<cx,cz> ...]

For each chunk, compares block ids, block metadata and tile entities section by section and
prints every changed position (up to 20 per chunk, or all of them with --all). Tile entities are compared with all their
saved data. With --box it also counts the changes inside that inclusive box, for information.
With --ignore-leaf-decay a leaf block (ids 18 and 161) whose only change is its "check decay"
bit (metadata 8) does not count: the game sets and clears that bit by itself as leaves tick, so
it says nothing about a structure. Such blocks are counted and reported on one line.
Exit code 1 when any chunk differs or is missing from either copy.
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_old_terrain", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_old_terrain.py"))
ot = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ot)


def blocks(root):
    """{(x, y, z) local: (id, meta)} for every non-air block of the chunk."""
    out = {}
    for s in root["Level"].get("Sections", []):
        base = s["Y"] * 16
        ids, data = s["Blocks"], s["Data"]
        add = s.get("Add")
        for i in range(4096):
            b = ids[i] & 0xFF
            if add is not None:
                b |= ((add[i >> 1] >> (4 * (i & 1))) & 0xF) << 8
            meta = (data[i >> 1] >> (4 * (i & 1))) & 0xF
            if b or meta:
                out[(i & 15, base + (i >> 8), (i >> 4) & 15)] = (b, meta)
    return out


def leaf_decay_only(before, after):
    """True when both are the same leaf block and only metadata bit 8 differs."""
    if before is None or after is None or before[0] != after[0] or before[0] not in (18, 161):
        return False
    return (before[1] ^ after[1]) == 8


def tiles(root):
    return sorted(repr(sorted(t.items())) for t in root["Level"].get("TileEntities", []))


def main():
    before = ot.chunk_roots(sys.argv[1])
    after = ot.chunk_roots(sys.argv[2])
    args = sys.argv[3:]
    ignore_leaf_decay = False
    if args and args[0] == "--ignore-leaf-decay":
        ignore_leaf_decay = True
        args = args[1:]
    box = None
    if args and args[0] == "--box":
        box = [int(v) for v in args[1].split(",")]
        args = args[2:]
    limit = 20
    if args and args[0] == "--all":
        limit = None
        args = args[1:]
    failed = False
    in_box_total = 0
    for arg in args:
        cx, cz = (int(v) for v in arg.split(","))
        if (cx, cz) not in before or (cx, cz) not in after:
            print("chunk %d,%d missing (before %s, after %s)" % (cx, cz, (cx, cz) in before, (cx, cz) in after))
            failed = True
            continue
        a, b = blocks(before[(cx, cz)]), blocks(after[(cx, cz)])
        changed = sorted(k for k in set(a) | set(b) if a.get(k) != b.get(k))
        if ignore_leaf_decay:
            decay = [k for k in changed if leaf_decay_only(a.get(k), b.get(k))]
            changed = [k for k in changed if k not in set(decay)]
            if decay:
                print("chunk %d,%d: %d leaf blocks changed only their check-decay bit (not counted)" % (cx, cz, len(decay)))
        tile_changed = tiles(before[(cx, cz)]) != tiles(after[(cx, cz)])
        for k in changed[:limit]:
            print("chunk %d,%d block %d %d %d: %s -> %s" % (cx, cz, cx * 16 + k[0], k[1], cz * 16 + k[2], a.get(k, (0, 0)), b.get(k, (0, 0))))
        print("chunk %d,%d: %d blocks compared, %d changed, tile entities %s" % (
            cx, cz, len(set(a) | set(b)), len(changed), "changed" if tile_changed else "unchanged"))
        if box is not None:
            inside = [k for k in changed if box[0] <= cx * 16 + k[0] <= box[3] and box[1] <= k[1] <= box[4] and box[2] <= cz * 16 + k[2] <= box[5]]
            in_box_total += len(inside)
        failed = failed or bool(changed) or tile_changed
    if box is not None:
        print("changes inside box %s: %d" % (",".join(str(v) for v in box), in_box_total))
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
