"""Checks forced external structures' observed writes against their recorded envelopes (REQ-065).

Usage (from the repository root):
  python verification/worldcheck/check_forced_writes.py <server log> <client log>

The pilot's test-only commands build one external structure while a world listener notes every
block the world reports as changed. The world reports a change only with flag 2 and only in a
populated chunk (World.markAndNotifyBlock), so a structure counts as observed only when the chunks
around it were all populated and its recorded envelope lies well inside them.

- "/pilotrexs" replies "pilot rexs <name> at <x> <y> <z>: generate returned <true|false>; writes
  <n> within [box]; chunks populated around <p>/25". It is observed when all 25 chunks of the 5 by
  5 square around its position were populated and its envelope lies inside that square; Rex's
  writes with flag 2 or 3 (template placement, data blocks, foundation). Key <name>@<x>,<y>,<z>.
- "/pilotdungeons2" replies "pilot dungeons2 at <x> <z>: planned <true|false>; writes <n> within
  [box]; chunks populated <p>/<t> in [x1,z1 -> x2,z2]". It is observed when all <t> chunks of
  that square were populated and its envelope lies inside the square with 2 chunks (32 blocks)
  to spare on every side; Dungeons2 writes with flag 2 or 3. Key site@<x>,64,<z>;entrance@<x>,<y>,<z>
  (the entrance part comes from the plan, so the check takes the one record whose key starts with
  the site part).
- "/pilotaw2" replies "pilot aw2 <template> at <x> <y> <z>: generated <true|false>; writes <n> within
  [box]; chunks populated <p>/<t> in [x1,z1 -> x2,z2]", with the position Ancient Warfare 2 placed it
  at. Observed as for Dungeons2 (all chunks populated, 2 chunks to spare); Ancient Warfare 2 writes
  with flag 2 or 3. Key <template>@<x>,<y>,<z>. A placed structure counts as observed only when the
  reply also says "queues emptied true" (the pilot built everything Ancient Warfare 2 queued).
- "/pilotaw2town" replies "pilot aw2town at <x> <z>: writes <n> within [box]; chunks populated <p>/<t> in
  [x1,z1 -> x2,z2]"; Ancient Warfare 2 chose the town's place itself, so the check takes the one
  town record (key town@...) in the log; it counts as generated when it wrote blocks.
- "/pilotcastle" replies "pilot castle at chunk <cx> <cz>: seed value <s>; writes <n> within [box];
  chunks populated <p>/<t> in [x1,z1 -> x2,z2]". Observed as for Dungeons2 (all chunks populated,
  2 chunks to spare); Castle Dungeons writes with flag 3. Key castle@<cx>,<cz>; it counts as
  generated when it wrote blocks.
- "/pilotcqr" replies "pilot cqr <dungeon> at <x> <z>: writes <n> within [box]; chunks populated <p>/<t>
  in [x1,z1 -> x2,z2]". The writes come from comparing every block of that square before and after
  the build (Chocolate Quest Repoured writes most blocks straight into chunk storage), so they cover
  all of the square. Observed as for Dungeons2 (all chunks populated, 2 chunks to spare). Key
  <dungeon>@<x>,<y>,<z> at Chocolate Quest Repoured's own position for it, so the check takes the one
  record of that dungeon within 32 blocks of the spot; it counts as generated when it wrote blocks.
- "/pilotdld" replies "pilot dld at chunk <cx> <cz>: writes <n> within [box]; chunks populated <p>/<t> in
  [x1,z1 -> x2,z2]". Observed as for Dungeons2 (all chunks populated, 2 chunks to spare); Doomlike
  Dungeons writes with flag 3. Key dungeon@<cx>,<cz>;size@<n>;theme@<name> (the plan comes from Doomlike
  Dungeons, so the check takes the one record whose key starts with dungeon@<cx>,<cz>; or, from logs made
  before the key named the plan, is exactly dungeon@<cx>,<cz>); it counts as
  generated when it wrote blocks.

The library's "/structureabstractions externals" reply lists each recorded envelope. Every
structure that generated must have a recorded envelope under its key, and the box of its writes
must lie inside that envelope. A structure without full observation, or with no writes
reported, does not count. Exit code 1 on any miss, or when fewer than 10 structures were observed.
"""
import re
import sys

REXS = re.compile(r"pilot rexs (\S+) at (-?\d+) (-?\d+) (-?\d+): generate returned (true|false); writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated around (\d+)/25")
DUNGEONS = re.compile(r"pilot dungeons2 at (-?\d+) (-?\d+): planned (true|false); writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
AW2 = re.compile(r"pilot aw2 (\S+) at (-?\d+) (-?\d+) (-?\d+): generated (true|false); writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
AW2TOWN = re.compile(r"pilot aw2town at (-?\d+) (-?\d+): writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
CASTLE = re.compile(r"pilot castle at chunk (-?\d+) (-?\d+): seed value \d+; writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
CQR = re.compile(r"pilot cqr (\S+) at (-?\d+) (-?\d+): writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
DLD = re.compile(r"pilot dld at chunk (-?\d+) (-?\d+): writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
ENVELOPE = re.compile(r"external (\S+) (\S+) recorded envelope \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\]")
SPARE = 32


def forced(line):
    """(adapter, key, generated, writes, write box or None, fully populated, square [x1, z1, x2, z2], spare) or None."""
    m = REXS.search(line)
    if m:
        name, x, y, z = m.group(1), m.group(2), m.group(3), m.group(4)
        cx, cz = int(x) >> 4, int(z) >> 4
        square = [(cx - 2) * 16, (cz - 2) * 16, (cx + 3) * 16 - 1, (cz + 3) * 16 - 1]
        box = [int(v) for v in m.groups()[6:12]] if m.group(7) else None
        return ("rexs", "%s@%s,%s,%s" % (name, x, y, z), m.group(5) == "true", int(m.group(6)), box, int(m.group(13)) == 25, square, 0)
    m = DUNGEONS.search(line)
    if m:
        x, z = m.group(1), m.group(2)
        box = [int(v) for v in m.groups()[4:10]] if m.group(5) else None
        square = [int(v) for v in m.groups()[12:16]]
        return ("dungeons2", "site@%s,64,%s" % (x, z), m.group(3) == "true", int(m.group(4)), box, m.group(11) == m.group(12), square, SPARE)
    m = AW2.search(line)
    if m:
        name, x, y, z = m.group(1), m.group(2), m.group(3), m.group(4)
        box = [int(v) for v in m.groups()[6:12]] if m.group(7) else None
        square = [int(v) for v in m.groups()[14:18]]
        full = m.group(13) == m.group(14) and "queues emptied true" in line
        return ("ancientwarfare", "%s@%s,%s,%s" % (name, x, y, z), m.group(5) == "true", int(m.group(6)), box, full, square, SPARE)
    m = AW2TOWN.search(line)
    if m:
        box = [int(v) for v in m.groups()[3:9]] if m.group(4) else None
        square = [int(v) for v in m.groups()[11:15]]
        full = m.group(10) == m.group(11) and "queues emptied true" in line
        return ("ancientwarfare", "town@", int(m.group(3)) > 0, int(m.group(3)), box, full, square, SPARE)
    m = CASTLE.search(line)
    if m:
        box = [int(v) for v in m.groups()[3:9]] if m.group(4) else None
        square = [int(v) for v in m.groups()[11:15]]
        return ("castle", "castle@%s,%s" % (m.group(1), m.group(2)), int(m.group(3)) > 0, int(m.group(3)), box, m.group(10) == m.group(11), square, SPARE)
    m = DLD.search(line)
    if m:
        box = [int(v) for v in m.groups()[3:9]] if m.group(4) else None
        square = [int(v) for v in m.groups()[11:15]]
        return ("doomlike", "dungeon@%s,%s;" % (m.group(1), m.group(2)), int(m.group(3)) > 0, int(m.group(3)), box, m.group(10) == m.group(11), square, SPARE)
    m = CQR.search(line)
    if m:
        box = [int(v) for v in m.groups()[4:10]] if m.group(5) else None
        square = [int(v) for v in m.groups()[12:16]]
        return ("chocolatequest", "cqr:%s:%s:%s" % (m.group(1), m.group(2), m.group(3)), int(m.group(4)) > 0, int(m.group(4)), box, m.group(11) == m.group(12), square, SPARE)
    return None


def main():
    envelopes = {}
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        for line in f:
            m = ENVELOPE.search(line)
            if m:
                envelopes[(m.group(1), m.group(2))] = [int(v) for v in m.groups()[2:]]
    generated = 0
    problems = []
    with open(sys.argv[2], encoding="utf-8", errors="replace") as f:
        for line in f:
            r = forced(line)
            if not r:
                continue
            adapter, key, ok, n, writes, full, square, spare = r
            if not ok:
                print("NOT GENERATED %s %s (writes %d)" % (adapter, key, n))
                if n:
                    problems.append("%s %s wrote %d blocks but did not generate" % (adapter, key, n))
                continue
            env = envelopes.get((adapter, key))
            if env is None and key == "town@":
                found = [v for (a, k), v in envelopes.items() if a == adapter and k.startswith("town@")]
                env = found[0] if len(found) == 1 else None
            if env is None and key.startswith("cqr:"):
                _, name, sx, sz = key.split(":")
                found = []
                for (a, k), v in envelopes.items():
                    km = re.match(r"(.+)@(-?\d+),(-?\d+),(-?\d+)$", k)
                    if a == adapter and km and km.group(1) == name.replace(" ", "_") and abs(int(km.group(2)) - int(sx)) <= 32 and abs(int(km.group(4)) - int(sz)) <= 32:
                        found.append(v)
                env = found[0] if len(found) == 1 else None
            if env is None and adapter == "doomlike":
                found = [v for (a, k), v in envelopes.items() if a == adapter and (k.startswith(key) or k == key[:-1])]
                env = found[0] if len(found) == 1 else None
            if env is None and adapter == "dungeons2":
                found = [v for (a, k), v in envelopes.items() if a == adapter and (k == key or k.startswith(key + ";"))]
                env = found[0] if len(found) == 1 else None
            if env is None:
                problems.append("%s %s generated but has no recorded envelope" % (adapter, key))
                continue
            in_square = (square[0] + spare <= env[0] and env[3] <= square[2] - spare
                         and square[1] + spare <= env[2] and env[5] <= square[3] - spare)
            if n == 0 or not full or not in_square:
                print("NOT FULLY OBSERVED %s %s: %d writes, all chunks populated: %s, envelope %s inside the square %s with %d to spare: %s"
                      % (adapter, key, n, full, env, square, spare, in_square))
                continue
            generated += 1
            inside = (env[0] <= writes[0] and env[1] <= writes[1] and env[2] <= writes[2]
                      and writes[3] <= env[3] and writes[4] <= env[4] and writes[5] <= env[5])
            print("%s %s %s: %d writes within %s, envelope %s" % ("INSIDE" if inside else "OUTSIDE", adapter, key, n, writes, env))
            if not inside:
                problems.append("%s %s wrote outside its envelope" % (adapter, key))
    if generated < 10:
        problems.append("only %d structures observed" % generated)
    for p in problems:
        print("PROBLEM " + p)
    print("SUMMARY observed=%d problems=%d" % (generated, len(problems)))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
