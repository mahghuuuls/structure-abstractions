"""Checks placed structures in a saved 1.12.2 world against their templates, reading the files directly.

Independent of the library's own code: it reads the library's saved placement records, the
template files and the world's region files with its own NBT and region reader, then checks that
every non-air template block is in the world at its rotated position with the right block id,
that stairs and chests face the rotated direction (metadata from vanilla's own rules), and that
no stair block of the template's kind lies outside a recorded placement above y 48 (strongholds
use the same stairs deeper down).

Usage (from the repository root):
  python verification/worldcheck/check_placements.py <world folder> <template .nbt> [<template id>]

Prints one line per placement and a summary. Exit code 1 when any block differs.
"""
import gzip
import io
import os
import struct
import sys
import zlib

# --- NBT -----------------------------------------------------------------------------------------


def _read(buf, tag):
    if tag == 1:
        return struct.unpack(">b", buf.read(1))[0]
    if tag == 2:
        return struct.unpack(">h", buf.read(2))[0]
    if tag == 3:
        return struct.unpack(">i", buf.read(4))[0]
    if tag == 4:
        return struct.unpack(">q", buf.read(8))[0]
    if tag == 5:
        return struct.unpack(">f", buf.read(4))[0]
    if tag == 6:
        return struct.unpack(">d", buf.read(8))[0]
    if tag == 7:
        n = struct.unpack(">i", buf.read(4))[0]
        return buf.read(n)
    if tag == 8:
        n = struct.unpack(">H", buf.read(2))[0]
        return buf.read(n).decode("utf-8")
    if tag == 9:
        et, n = struct.unpack(">bi", buf.read(5))
        return [_read(buf, et) for _ in range(n)]
    if tag == 10:
        out = {}
        while True:
            t = struct.unpack(">b", buf.read(1))[0]
            if t == 0:
                return out
            name = _read(buf, 8)
            out[name] = _read(buf, t)
    if tag == 11:
        n = struct.unpack(">i", buf.read(4))[0]
        return list(struct.unpack(">%di" % n, buf.read(4 * n)))
    raise ValueError("tag %d" % tag)


def read_nbt(data):
    buf = io.BytesIO(data)
    t = struct.unpack(">b", buf.read(1))[0]
    _read(buf, 8)
    return _read(buf, t)


def read_gzip_nbt(path):
    with gzip.open(path, "rb") as f:
        return read_nbt(f.read())

# --- Region files --------------------------------------------------------------------------------


class World:
    def __init__(self, folder):
        self.folder = folder
        self.chunks = {}

    def chunk(self, cx, cz):
        key = (cx, cz)
        if key not in self.chunks:
            self.chunks[key] = self._load(cx, cz)
        return self.chunks[key]

    def root(self, cx, cz):
        """The whole saved data of a chunk, or None when it is not saved."""
        path = os.path.join(self.folder, "region", "r.%d.%d.mca" % (cx >> 5, cz >> 5))
        if not os.path.exists(path):
            return None
        with open(path, "rb") as f:
            data = f.read()
        i = 4 * ((cx & 31) + (cz & 31) * 32)
        loc = struct.unpack(">I", data[i:i + 4])[0]
        offset, count = (loc >> 8) * 4096, loc & 0xFF
        if offset == 0:
            return None
        length, kind = struct.unpack(">ib", data[offset:offset + 5])
        raw = data[offset + 5:offset + 4 + length]
        return read_nbt(zlib.decompress(raw) if kind == 2 else gzip.decompress(raw))

    def _load(self, cx, cz):
        nbt = self.root(cx, cz)
        if nbt is None:
            return None
        sections = {}
        for s in nbt["Level"].get("Sections", []):
            sections[s["Y"]] = s
        return sections

    def block(self, x, y, z):
        """(id, metadata) at a position, or None when its chunk is not saved."""
        sections = self.chunk(x >> 4, z >> 4)
        if sections is None:
            return None
        s = sections.get(y >> 4)
        if s is None:
            return (0, 0)
        idx = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
        nib = s["Data"][idx >> 1]
        meta = (nib >> 4) & 15 if idx & 1 else nib & 15
        return (self.block_id(x, y, z), meta)

    def block_id(self, x, y, z):
        sections = self.chunk(x >> 4, z >> 4)
        if sections is None:
            return None
        s = sections.get(y >> 4)
        if s is None:
            return 0
        idx = ((y & 15) << 8) | ((z & 15) << 4) | (x & 15)
        bid = s["Blocks"][idx] & 0xFF
        add = s.get("Add")
        if add is not None:
            nib = add[idx >> 1]
            bid |= ((nib >> 4) if idx & 1 else (nib & 15)) << 8
        return bid

# --- Template and rotation (written from the rotation rule, not the library's code) --------------


def rotated(x, z, sx, sz, turns):
    if turns == 1:
        return sz - 1 - z, x
    if turns == 2:
        return sx - 1 - x, sz - 1 - z
    if turns == 3:
        return z, sx - 1 - x
    return x, z


# Vanilla 1.12.2 metadata for the facing of stairs and chests, and the clockwise turn order.
STAIR_META = {"east": 0, "west": 1, "south": 2, "north": 3}
CHEST_META = {"north": 2, "south": 3, "west": 4, "east": 5}
CLOCKWISE = ["north", "east", "south", "west"]


def turned(facing, turns):
    return CLOCKWISE[(CLOCKWISE.index(facing) + turns) % 4]


def expected_meta(name, props, turns):
    if name.endswith("_stairs"):
        return STAIR_META[turned(props["facing"], turns)] + (4 if props.get("half") == "top" else 0)
    if name == "minecraft:chest":
        return CHEST_META[turned(props["facing"], turns)]
    return None


def block_ids(world_folder):
    level = read_gzip_nbt(os.path.join(world_folder, "level.dat"))
    ids = {}
    for entry in level["FML"]["Registries"]["minecraft:blocks"]["ids"]:
        ids[entry["K"]] = entry["V"]
    return ids


def main():
    world_folder, template_path = sys.argv[1], sys.argv[2]
    template_id = sys.argv[3] if len(sys.argv) > 3 else None
    ids = block_ids(world_folder)
    tpl = read_gzip_nbt(template_path)
    sx, sy, sz = tpl["size"]
    palette = [(p["Name"], p.get("Properties", {})) for p in tpl["palette"]]
    blocks = [(b["pos"], palette[b["state"]][0], palette[b["state"]][1]) for b in tpl["blocks"] if palette[b["state"]][0] != "minecraft:air"]
    ledger = read_gzip_nbt(os.path.join(world_folder, "data", "structureabstractions_ledger.dat"))["data"]
    world = World(world_folder)
    checked = bad = placements = metas = 0
    boxes = []
    for p in ledger["placements"]:
        if template_id and p["template"] != template_id:
            continue
        if p["state"] != "COMPLETED":
            continue
        placements += 1
        ax, ay, az = p["anchor"]
        turns = p["rotation"]
        wrong = []
        rsx, rsz = (sz, sx) if turns % 2 else (sx, sz)
        boxes.append((ax, ay, az, ax + rsx - 1, ay + sy - 1, az + rsz - 1))
        for (x, y, z), name, props in blocks:
            rx, rz = rotated(x, z, sx, sz, turns)
            got = world.block(ax + rx, ay + y, az + rz)
            checked += 1
            if got is None or got[0] != ids[name]:
                wrong.append("%s at %d %d %d is %s" % (name, ax + rx, ay + y, az + rz, got))
                continue
            meta = expected_meta(name, props, turns)
            if meta is not None:
                metas += 1
                if got[1] != meta:
                    wrong.append("%s at %d %d %d has metadata %d, expected %d" % (name, ax + rx, ay + y, az + rz, got[1], meta))
        bad += len(wrong)
        print("#%d anchor %d %d %d turns %d: %d of %d blocks match%s" % (
            p["id"], ax, ay, az, turns, len(blocks) - len(wrong), len(blocks), ("; " + "; ".join(wrong[:3])) if wrong else ""))
    stray = strays(world_folder, world, ids, {name for _, name, _ in blocks if name.endswith("_stairs")}, boxes)
    for line in stray[:10]:
        print("STRAY " + line)
    print("SUMMARY placements=%d blocks_checked=%d facings_checked=%d mismatches=%d stray_stairs=%d" % (
        placements, checked, metas, bad, len(stray)))
    sys.exit(1 if bad or stray else 0)


def strays(world_folder, world, ids, stair_names, boxes):
    """Stairs of the template's kind above y 48 that lie in no recorded placement's box."""
    wanted = {ids[n] for n in stair_names}
    found = []
    region_dir = os.path.join(world_folder, "region")
    for fname in os.listdir(region_dir):
        parts = fname.split(".")
        if len(parts) != 4 or parts[3] != "mca":
            continue
        rx, rz = int(parts[1]), int(parts[2])
        for cx in range(rx * 32, rx * 32 + 32):
            for cz in range(rz * 32, rz * 32 + 32):
                sections = world.chunk(cx, cz)
                if not sections:
                    continue
                for sy, s in sections.items():
                    if sy < 3:
                        continue
                    data = s["Blocks"]
                    for idx in range(4096):
                        if (data[idx] & 0xFF) in wanted:
                            x = cx * 16 + (idx & 15)
                            z = cz * 16 + ((idx >> 4) & 15)
                            y = sy * 16 + (idx >> 8)
                            if not any(b[0] <= x <= b[3] and b[1] <= y <= b[4] and b[2] <= z <= b[5] for b in boxes):
                                found.append("%d %d %d" % (x, y, z))
    return found


if __name__ == "__main__":
    main()
