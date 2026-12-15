"""Writes the pilot mod's test templates (vanilla 1.12.2 structure NBT plus sidecars).

Run from the repository root:  python verification/templates/make_pilot_templates.py
Output: src/pilot/resources/assets/structureabstractionspilot/structures/
The pilot ruin is a 9 by 9 surface ruin with an entrance on the north side, a stone-brick
staircase down to a small room, and one chest marked "loot". The fixture templates are broken on
purpose, apart from the largest allowed size; the pilot registers them only when asked to, to show
how the library reports them.
"""
import gzip
import json
import os
import struct

OUT = os.path.join("src", "pilot", "resources", "assets", "structureabstractionspilot", "structures")
DATA_VERSION = 1343  # Minecraft 1.12.2


def _s(text):
    raw = text.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def _payload(tag, value):
    if tag == 3:
        return struct.pack(">i", value)
    if tag == 8:
        return _s(value)
    if tag == 9:
        elem_tag, items = value
        return struct.pack(">bi", elem_tag if items else 0, len(items)) + b"".join(_payload(elem_tag, i) for i in items)
    if tag == 10:
        out = b""
        for name, (t, v) in value.items():
            out += struct.pack(">b", t) + _s(name) + _payload(t, v)
        return out + b"\x00"
    raise ValueError(tag)


def compound(**entries):
    return (10, dict(entries))


def write_structure(name, size, palette, blocks):
    """palette: list of (block name, {property: value}); blocks: list of ((x, y, z), palette index)."""
    pal = [compound(Name=(8, n), Properties=(10, {k: (8, v) for k, v in p.items()})) if p else compound(Name=(8, n))
           for n, p in palette]
    blk = [compound(pos=(9, (3, list(pos))), state=(3, idx)) for pos, idx in blocks]
    root = {
        "DataVersion": (3, DATA_VERSION),
        "author": (8, "mahghuuuls"),
        "size": (9, (3, list(size))),
        "palette": (9, (10, [p[1] for p in pal])),
        "blocks": (9, (10, [b[1] for b in blk])),
        "entities": (9, (10, [])),
    }
    data = struct.pack(">b", 10) + _s("") + _payload(10, root)
    path = os.path.join(OUT, name + ".nbt")
    with open(path, "wb") as f:
        # Fixed timestamp so the file is the same on every run.
        with gzip.GzipFile(fileobj=f, mode="wb", mtime=0) as gz:
            gz.write(data)


def write_sidecar(name, sidecar):
    with open(os.path.join(OUT, name + ".sa.json"), "w", newline="\n") as f:
        json.dump(sidecar, f, indent=2)
        f.write("\n")


def ruin():
    palette = [
        ("minecraft:stonebrick", {"variant": "stonebrick"}),         # 0
        ("minecraft:stonebrick", {"variant": "mossy_stonebrick"}),   # 1
        ("minecraft:stonebrick", {"variant": "cracked_stonebrick"}), # 2
        ("minecraft:mossy_cobblestone", {}),                         # 3
        ("minecraft:stone_brick_stairs", {"facing": "north", "half": "bottom", "shape": "straight"}),  # 4
        ("minecraft:chest", {"facing": "east"}),                     # 5
    ]
    blocks = {}

    def put(x, y, z, i):
        blocks[(x, y, z)] = i

    def brick(x, y, z):
        return (x * 7 + y * 3 + z * 5) % 4 % 3  # 0, 1 or 2, fixed pattern

    # Room: floor y0, walls y1..3 around x1..7, z1..7; interior x2..6, z2..6 stays empty.
    for x in range(1, 8):
        for z in range(1, 8):
            put(x, 0, z, brick(x, 0, z))
            if x in (1, 7) or z in (1, 7):
                for y in range(1, 4):
                    put(x, y, z, brick(x, y, z))
    # Ground floor y4 over the whole footprint, with the opening above the stairs.
    openings = {(4, 3), (4, 4), (4, 5)}
    for x in range(0, 9):
        for z in range(0, 9):
            if (x, z) not in openings:
                put(x, 4, z, brick(x, 4, z))
    # Stairs going down toward the south.
    put(4, 3, 3, 4)
    put(4, 2, 4, 4)
    put(4, 1, 5, 4)
    # Chest in the room, marked "loot".
    put(2, 1, 6, 5)
    # Broken walls above ground: y5 most of the edge, y6 only some; entrance gap x3..5 on the north edge.
    for x in range(0, 9):
        for z in range(0, 9):
            edge = x in (0, 8) or z in (0, 8)
            if not edge or (z == 0 and 3 <= x <= 5):
                continue
            if (x + z) % 5 != 2:
                put(x, 5, z, 3 if (x + z) % 2 else 2)
            if (x + 2 * z) % 3 == 0:
                put(x, 6, z, 3)
    write_structure("ruin", (9, 8, 9), palette, sorted(blocks.items()))
    write_sidecar("ruin", {
        "format": 1,
        "ground_level": 4,
        "markers": [{"name": "loot", "pos": [2, 1, 6], "facing": "east"}],
        "access": [
            {"route": [[4, 5, 0], [4, 6, 2]], "support": [[[4, 4, 0], [4, 4, 2]]]},
            # A player stepping down into the next column is still at the higher level there,
            # so each stair column needs three free blocks, not two.
            {"route": [[4, 4, 3], [4, 6, 3]], "support": [[[4, 3, 3], [4, 3, 3]]]},
            {"route": [[4, 3, 4], [4, 5, 4]], "support": [[[4, 2, 4], [4, 2, 4]]]},
            {"route": [[4, 2, 5], [4, 4, 5]], "support": [[[4, 1, 5], [4, 1, 5]]]},
            {"route": [[4, 1, 6], [4, 3, 6]], "support": [[[4, 0, 6], [4, 0, 6]]]},
        ],
        "clear": [[[0, 5, 0], [8, 7, 8]], [[2, 1, 2], [6, 3, 6]], [[4, 4, 3], [4, 4, 5]]],
    })


def hall():
    """A 48 by 48 open hall for large placements: a stone-brick floor at ground level, walls 4 high
    with an entrance gap on the north side, pillars every 8 blocks, and chests marked "loot" and
    "loot_far" in the two western corners. A clear space over the whole hall removes trees and plants before it is built."""
    palette = [
        ("minecraft:stonebrick", {"variant": "stonebrick"}),         # 0
        ("minecraft:stonebrick", {"variant": "mossy_stonebrick"}),   # 1
        ("minecraft:stonebrick", {"variant": "cracked_stonebrick"}), # 2
        ("minecraft:chest", {"facing": "south"}),                    # 3
    ]
    size = 48
    blocks = {}
    for x in range(size):
        for z in range(size):
            blocks[(x, 0, z)] = (x * 7 + z * 5) % 4 % 3
            edge = x in (0, size - 1) or z in (0, size - 1)
            gap = z == 0 and 22 <= x <= 25
            pillar = x % 8 == 4 and z % 8 == 4
            if (edge and not gap) or pillar:
                for y in range(1, 5):
                    blocks[(x, y, z)] = (x * 7 + y * 3 + z * 5) % 4 % 3
    blocks[(2, 1, 2)] = 3
    # A second chest in the far corner of the same side, so a test can complete the hall while one
    # of the two chests lies in a chunk that is not loaded.
    blocks[(2, 1, 45)] = 3
    write_structure("hall", (size, 6, size), palette, sorted(blocks.items()))
    write_sidecar("hall", {
        "format": 1,
        "ground_level": 0,
        "markers": [{"name": "loot", "pos": [2, 1, 2], "facing": "south"}, {"name": "loot_far", "pos": [2, 1, 45], "facing": "south"}],
        "access": [{"route": [[22, 1, 0], [25, 2, 0]], "support": [[[22, 0, 0], [25, 0, 0]]]}],
        "clear": [[[0, 1, 0], [size - 1, 5, size - 1]]],
    })


def house():
    """A house 32 wide, 24 long and 12 high, in one room with an upper floor along the walls. Its logs, stairs and
    chests have a direction, so a wrong turn shows. The entrance is on the north side."""
    palette = [
        ("minecraft:planks", {"variant": "oak"}),                                                        # 0
        ("minecraft:stonebrick", {"variant": "stonebrick"}),                                             # 1
        ("minecraft:log", {"variant": "spruce", "axis": "y"}),                                           # 2
        ("minecraft:log", {"variant": "spruce", "axis": "x"}),                                           # 3
        ("minecraft:log", {"variant": "spruce", "axis": "z"}),                                           # 4
        ("minecraft:oak_stairs", {"facing": "south", "half": "bottom", "shape": "straight"}),            # 5
        ("minecraft:oak_stairs", {"facing": "north", "half": "bottom", "shape": "straight"}),            # 6
        ("minecraft:chest", {"facing": "south"}),                                                        # 7
        ("minecraft:furnace", {"facing": "west"}),                                                       # 8
        ("minecraft:bookshelf", {}),                                                                     # 9
    ]
    wide, high, long = 32, 12, 24
    blocks = {}
    for x in range(wide):
        for z in range(long):
            blocks[(x, 0, z)] = 1 if (x + z) % 5 == 0 else 0
            corner = x in (0, 10, 21, wide - 1) and z in (0, long - 1)
            edge = x in (0, wide - 1) or z in (0, long - 1)
            gap = z == 0 and 14 <= x <= 17
            for y in range(1, 8):
                if corner:
                    blocks[(x, y, z)] = 2
                elif edge and not (gap and y <= 3):
                    blocks[(x, y, z)] = 0
            # The upper floor, 5 deep along the walls, and a ring of beams above the walls.
            if not edge and (x <= 5 or x >= wide - 6 or z <= 5 or z >= long - 6):
                blocks[(x, 4, z)] = 0
            if edge:
                blocks[(x, 8, z)] = 3 if z in (0, long - 1) else 4
            # The roof: a row of stairs on the north and south side at each height, planks above.
            for step in range(3):
                if z == step:
                    blocks[(x, 9 + step, z)] = 5
                elif z == long - 1 - step:
                    blocks[(x, 9 + step, z)] = 6
            if 3 <= z <= long - 4:
                blocks[(x, 11, z)] = 0
    blocks[(2, 1, 2)] = 7
    blocks[(29, 1, 12)] = 8
    for x in range(3, 8):
        blocks[(x, 1, 22)] = 9
    write_structure("house", (wide, high, long), palette, sorted(blocks.items()))
    write_sidecar("house", {
        "format": 1,
        "ground_level": 0,
        "markers": [{"name": "spawn", "pos": [12, 1, 10], "facing": "east"}, {"name": "loot", "pos": [2, 1, 2], "facing": "south"}],
        "access": [{"route": [[14, 1, 0], [17, 3, 0]], "support": [[[14, 0, 0], [17, 0, 0]]]}],
        "clear": [[[0, 1, 0], [wide - 1, high - 1, long - 1]]],
    })


def fixtures():
    stone = [("minecraft:stonebrick", {"variant": "stonebrick"})]
    write_structure("fixture_missing_block", (3, 1, 3), [("missingmod:block", {})], [((1, 0, 1), 0)])
    open(os.path.join(OUT, "fixture_empty.nbt"), "wb").close()
    # 64 columns of blocks; its entrance route in column 65 makes it 65 wide, one over the limit.
    write_structure("fixture_oversized", (65, 2, 9), stone, [((0, 0, 0), 0), ((63, 0, 8), 0)])
    write_sidecar("fixture_oversized", {"format": 1, "ground_level": 0, "access": [{"route": [[64, 1, 4], [64, 1, 4]]}]})
    write_structure("fixture_outside", (3, 1, 3), stone, [((1, 0, 1), 0)])
    write_sidecar("fixture_outside", {"markers": [{"name": "loot", "pos": [5, 0, 0], "facing": "north"}]})
    # Saved the way a structure block saves: air listed too. Stone spans 64 columns and the 65th
    # column is captured air, so this template must be accepted.
    write_structure("fixture_captured_margin", (65, 1, 9), stone + [("minecraft:air", {})],
                    [((x, 0, z), 1 if x == 64 else 0) for x in range(65) for z in range(9)])
    # Not broken: 64 by 64, the largest size allowed.
    write_structure("fixture_large", (64, 1, 64), stone, [((0, 0, 0), 0), ((63, 0, 63), 0)])
    # Test-placement fixture: a 5 by 3 platform at x 4..8 whose entrance route and its support
    # reach 4 columns past the platform to the west (x 0..3), where the template has no blocks.
    write_structure("fixture_outer_route", (9, 3, 3), stone, [((x, 0, z), 0) for x in range(4, 9) for z in range(3)])
    write_sidecar("fixture_outer_route", {
        "format": 1,
        "ground_level": 0,
        "access": [{"route": [[0, 1, 1], [3, 2, 1]], "support": [[[0, 0, 1], [3, 0, 1]]]}],
        "clear": [[[0, 1, 1], [3, 2, 1]]],
    })
    # A flat 3 by 3 slab at ground level, for overlap and entrance fixtures.
    write_structure("fixture_slab", (3, 1, 3), stone, [((x, 0, z), 0) for x in range(3) for z in range(3)])
    # The slab for foundation fixtures: stone brick, with its south row (z 2) of stairs, so a
    # foundation under the stairs shows the fallback block and one under stone brick repeats it.
    stair = ("minecraft:stone_brick_stairs", {"facing": "north", "half": "bottom", "shape": "straight"})
    write_structure("fixture_foundation", (3, 1, 3), stone + [stair],
                    [((x, 0, z), 1 if z == 2 else 0) for x in range(3) for z in range(3)])
    # The outer-route platform with its entrance route not cleared, so the route cells lie in no
    # space of its own and another placement meeting them is refused for access, not overlap.
    write_structure("fixture_open_route", (9, 3, 3), stone, [((x, 0, z), 0) for x in range(4, 9) for z in range(3)])
    write_sidecar("fixture_open_route", {
        "format": 1,
        "ground_level": 0,
        "access": [{"route": [[0, 1, 1], [3, 2, 1]], "support": [[[0, 0, 1], [3, 0, 1]]]}],
    })
    # A low surface shrine, 5 by 5: floor at ground level, a one-block wall with a door gap on the
    # north side; its entrance is the door and the floor cell inside it.
    shrine = {}
    for x in range(5):
        for z in range(5):
            shrine[(x, 0, z)] = 0
            if (x in (0, 4) or z in (0, 4)) and (x, z) != (2, 0):
                shrine[(x, 1, z)] = 0
    write_structure("fixture_shrine", (5, 3, 5), stone, sorted(shrine.items()))
    write_sidecar("fixture_shrine", {
        "format": 1,
        "ground_level": 0,
        "access": [{"route": [[2, 1, 0], [2, 2, 1]], "support": [[[2, 0, 0], [2, 0, 1]]]}],
        "clear": [[[1, 1, 1], [3, 2, 3]], [[2, 1, 0], [2, 2, 0]]],
    })
    # A deep mock dungeon, 9 by 9 and 15 high: a room at template y 0..5 and a ladder shaft at
    # x 7, z 7 up to the ground layer (template y 12, which sits on the ground block). Its entrance
    # is the shaft, outside the shrine's 5 by 5 columns, so both keep their own entrance when they
    # share columns.
    ladder = ("minecraft:ladder", {"facing": "north"})
    dungeon = {}
    for x in range(9):
        for z in range(9):
            dungeon[(x, 0, z)] = 0
            if (x, z) != (7, 7):
                dungeon[(x, 5, z)] = 0
            if x in (0, 8) or z in (0, 8):
                for y in range(1, 5):
                    dungeon[(x, y, z)] = 0
    for y in range(6, 13):
        for x in range(6, 9):
            for z in range(6, 9):
                if (x, z) != (7, 7):
                    dungeon[(x, y, z)] = 0
    for y in range(1, 13):
        dungeon[(7, y, 7)] = 1
    write_structure("fixture_deep_dungeon", (9, 14, 9), stone + [ladder], sorted(dungeon.items()))
    write_sidecar("fixture_deep_dungeon", {
        "format": 1,
        "ground_level": 12,
        "structure_space": [[[0, 0, 0], [8, 5, 8]], [[6, 6, 6], [8, 12, 8]]],
        "access": [{"route": [[7, 1, 7], [7, 13, 7]], "support": []}],
        "clear": [[[1, 1, 1], [7, 4, 7]], [[7, 5, 7], [7, 13, 7]]],
    })
    # A stone slab with one sand block above an empty cell: the sand falls as soon as it is placed,
    # a natural change the clash check must not report.
    write_structure("fixture_sand", (3, 3, 3), stone + [("minecraft:sand", {})],
                    [((x, 0, z), 0) for x in range(3) for z in range(3)] + [((1, 2, 1), 1)])
    # One block that fails when it is placed, in the middle of the others.
    write_structure("fixture_throwing", (3, 1, 3), stone + [("structureabstractionspilot:throwing", {})],
                    [((x, 0, z), 1 if x == 1 and z == 1 else 0) for x in range(3) for z in range(3)])
    write_structure("fixture_no_blocks", (3, 1, 3), stone, [])
    write_structure("fixture_bad_property", (3, 1, 3), [("minecraft:stonebrick", {"variant": "not_a_variant"}),
                                                       ("minecraft:stonebrick", {"colour": "red"})],
                    [((0, 0, 0), 0), ((1, 0, 0), 1)])


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    ruin()
    hall()
    house()
    fixtures()
    print("templates written to " + OUT)
