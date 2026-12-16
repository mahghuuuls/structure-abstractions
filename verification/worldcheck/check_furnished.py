"""Checks how furnished houses stand in a saved 1.12.2 world: every block, its direction, and what is in it.

Usage (from the repository root):
  python verification/worldcheck/check_furnished.py <world folder> <templates folder>

The templates folder holds <path>.nbt for the template <namespace>:<path>. Reads the request file,
the region files and the template files with its own reader. The expected block metadata comes from
the tables below, written from vanilla's own values, not from the library or the game's code. For
each completed placement of a template in the folder it compares, for every template block that is
not air: the block id; the metadata, where a table knows the block; and the saved data (items,
texts, colours, patterns), in which only x, y, z and a skull's turn may differ.
Prints one line per placement and the kinds of block no table knows. Exit code 1 when something differs.
"""
import os
import sys

sys.dont_write_bytecode = True
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import check_placements as cp

SIDES = {"north": 2, "south": 3, "west": 4, "east": 5}
ALL_SIDES = dict(SIDES, down=0, up=1)
FROM_SOUTH = {"south": 0, "west": 1, "north": 2, "east": 3}
WALL = {"east": 1, "west": 2, "south": 3, "north": 4, "up": 5}
# Values the game changes by itself while a block stands loaded.
TICKING = {"TransferCooldown"}


def meta(name, p, turns):
    """The metadata of the block turned clockwise so many times, or None when no table knows it."""
    n = name.split(":")[1]
    on = lambda key, value: value if p.get(key) == "true" else 0
    f = p.get("facing")
    f = cp.turned(f, turns) if f in cp.CLOCKWISE else f
    if n.endswith("_door"):
        if p["half"] == "upper":
            return 8 + (p["hinge"] == "right") + on("powered", 2)
        return {"east": 0, "south": 1, "west": 2, "north": 3}[f] + on("open", 4)
    if n == "bed":
        return FROM_SOUTH[f] + (p["part"] == "head") * 8
    if n in ("chest", "trapped_chest", "furnace", "ladder", "wall_sign", "wall_banner"):
        return SIDES[f]
    if n in ("dispenser", "hopper", "piston", "skull"):
        return ALL_SIDES[f] + (on("extended", 8) if n == "piston" else 0 if n == "skull" else 8 if p.get("enabled") == "false" else on("triggered", 8))
    if n == "torch" or n == "lever" or n == "stone_button":
        return WALL[f] + on("powered", 8)
    if n.endswith("_stairs"):
        return cp.STAIR_META[f] + (p["half"] == "top") * 4
    if n in ("standing_sign", "standing_banner"):
        return (int(p["rotation"]) + 4 * turns) % 16
    if n == "trapdoor":
        return {"north": 0, "south": 1, "west": 2, "east": 3}[f] + on("open", 4) + (p["half"] == "top") * 8
    if n == "unpowered_repeater":
        return FROM_SOUTH[f] + (int(p["delay"]) - 1) * 4
    if n == "anvil":
        return FROM_SOUTH[f] + int(p["damage"]) * 4
    if n == "pumpkin":
        return FROM_SOUTH[f]
    if n == "log":
        axis = {"x": "z", "z": "x"}.get(p["axis"], p["axis"]) if turns % 2 else p["axis"]
        return {"oak": 0, "spruce": 1, "birch": 2, "jungle": 3}[p["variant"]] + {"y": 0, "x": 4, "z": 8, "none": 12}[axis]
    if n == "quartz_block" and p["variant"].startswith("lines"):
        line = {"lines_x": "lines_z", "lines_z": "lines_x"}.get(p["variant"], p["variant"]) if turns % 2 else p["variant"]
        return {"lines_y": 2, "lines_x": 3, "lines_z": 4}[line]
    if n == "rail" and p["shape"] in ("north_south", "east_west"):
        shape = {"north_south": "east_west", "east_west": "north_south"}[p["shape"]] if turns % 2 else p["shape"]
        return {"north_south": 0, "east_west": 1}[shape]
    return None


def data(t, facing, turns):
    out = {k: v for k, v in t.items() if k not in ("x", "y", "z") and k not in TICKING}
    if "SkullType" in out and facing == "up":
        out["Rot"] = (out.get("Rot", 0) + 4 * turns) % 16
    return out


def main():
    folder, templates = sys.argv[1], sys.argv[2]
    ids = cp.block_ids(folder)
    world = cp.World(folder)
    wrong = houses = 0
    unknown = set()
    for p in cp.read_gzip_nbt(os.path.join(folder, "data", "structureabstractions_requests.dat"))["placements"]:
        path = os.path.join(templates, p["template"].split(":")[1] + ".nbt")
        if p["dim"] != 0 or p["state"] != "COMPLETED" or not os.path.exists(path):
            continue
        houses += 1
        t = cp.read_gzip_nbt(path)
        (sx, _, sz), (ax, ay, az), turns = t["size"], p["anchor"], p["rotation"]
        count = {"blocks": 0, "directions": 0, "with data": 0, "stacks": 0}
        bad = []
        for b in t["blocks"]:
            state = t["palette"][b["state"]]
            name, props = state["Name"], state.get("Properties", {})
            if name == "minecraft:air":
                continue
            x, z = cp.rotated(b["pos"][0], b["pos"][2], sx, sz, turns)
            x, y, z = ax + x, ay + b["pos"][1], az + z
            found = world.block(x, y, z)
            count["blocks"] += 1
            if found is None or found[0] != ids[name]:
                bad.append("%d %d %d: %s for %s" % (x, y, z, found, name))
                continue
            want = meta(name, props, turns)
            if want is not None:
                count["directions"] += 1
                if found[1] != want:
                    bad.append("%d %d %d: %s %s has metadata %d for %d" % (x, y, z, name, props, found[1], want))
            elif any(k in props for k in ("facing", "rotation", "axis", "shape")):
                unknown.add(name)
            if "nbt" in b:
                count["with data"] += 1
                tiles = [e for e in world.root(x >> 4, z >> 4)["Level"]["TileEntities"] if (e["x"], e["y"], e["z"]) == (x, y, z)]
                expected = data(b["nbt"], props.get("facing"), turns)
                count["stacks"] += len(expected.get("Items", []))
                expected.setdefault("id", tiles[0]["id"] if tiles else None)
                if len(tiles) != 1 or data(tiles[0], None, 0) != expected:
                    bad.append("%d %d %d: %s holds %s for %s" % (x, y, z, name, tiles, expected))
        wrong += len(bad)
        print("#%d %s turned %d times: %s; %d different%s" % (p["id"], p["template"], turns, ", ".join("%d %s" % (v, k) for k, v in count.items()),
                                                           len(bad), "".join("\n  " + x for x in bad[:5])))
    print("%d houses, %d differences; direction not checked for %s" % (houses, wrong, sorted(unknown) or "no kind"))
    return 1 if wrong or not houses else 0


if __name__ == "__main__":
    sys.exit(main())
