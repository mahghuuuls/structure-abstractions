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
- "/pilotrc" replies "pilot rc <structure> at <x> <z>: generated; structure box [box]; writes <n> within
  [box]; chunks populated <p>/<t> in [x1,z1 -> x2,z2]" (or "failed <reason>"), then a second line
  "pilot rc columns <structure> at <x> <z>: <x>:<z1>-<z2>,...;..." with every written column. Observed as
  for Dungeons2 (all chunks populated, 2 chunks to spare). Key <structure>@<x>,<y>,<z> at the structure
  box's lower corner. Recurrent Complex records its child structures under keys of their own, so the
  check takes the columns: every written column must lie inside the structure's own envelope or inside
  another Recurrent Complex envelope recorded within the populated square (its children); all
  Recurrent Complex envelopes cover the full height. Forced runtimes turn Recurrent Complex's own
  generation off, so the only records in that square are the forced structure's. The line also
  says whether the structure's own envelope alone covers every written column.
- "/pilotiaf" replies "pilot iaf <family> at <x> <z>: started at <x> <y> <z>; generate returned <true|false>;
  writes <n> within [box]; chunks populated <p>/<t> in [x1,z1 -> x2,z2]". Observed as for Dungeons2 (all
  chunks populated, 2 chunks to spare). Ice and Fire chooses the final site of a roost or a mausoleum
  itself, so the check takes the one record of that family whose key position is the spot (dens, hydra
  caves and hives start there), or else the one whose key lies in the spot's chunk (a graveyard's
  corner does), or else the one within 96 blocks of it (a jungle or desert hive is recorded as
  myrmex_hive); it counts as generated when it wrote blocks.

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
RC = re.compile(r"pilot rc (\S+) at (-?\d+) (-?\d+): (generated|failed [^;]*)(?:; structure box \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
RC_COLUMNS = re.compile(r"pilot rc columns (\S+) at (-?\d+) (-?\d+): (\S*)")
RUN = re.compile(r"^(-?\d+)(?:-(-?\d+))?$")
IAF = re.compile(r"pilot iaf (\S+) at (-?\d+) (-?\d+): started at -?\d+ -?\d+ -?\d+; generate returned (?:true|false); writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated (\d+)/(\d+) in \[(-?\d+),(-?\d+) -> (-?\d+),(-?\d+)\]")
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
    m = RC.search(line)
    if m:
        name, x, z = m.group(1), m.group(2), m.group(3)
        key = "%s@%s,%s,%s" % (name.replace(" ", "_").replace(";", "_"), m.group(5), m.group(6), m.group(7)) if m.group(5) else name + "@?"
        box = [int(v) for v in m.groups()[11:17]] if m.group(12) else None
        square = [int(v) for v in m.groups()[19:23]]
        return ("recurrentcomplex", key, m.group(4) == "generated", int(m.group(11)), box, m.group(18) == m.group(19), square, SPARE,
                (name, x, z))
    m = IAF.search(line)
    if m:
        box = [int(v) for v in m.groups()[4:10]] if m.group(5) else None
        square = [int(v) for v in m.groups()[12:16]]
        return ("iceandfire", "iaf:%s:%s:%s" % (m.group(1), m.group(2), m.group(3)), int(m.group(4)) > 0, int(m.group(4)), box, m.group(11) == m.group(12), square, SPARE)
    m = CQR.search(line)
    if m:
        box = [int(v) for v in m.groups()[4:10]] if m.group(5) else None
        square = [int(v) for v in m.groups()[12:16]]
        return ("chocolatequest", "cqr:%s:%s:%s" % (m.group(1), m.group(2), m.group(3)), int(m.group(4)) > 0, int(m.group(4)), box, m.group(11) == m.group(12), square, SPARE)
    return None


def columns_of(text):
    """The (x, z) columns of a "pilot rc columns" line."""
    result = []
    for part in text.split(";"):
        if not part:
            continue
        x, runs = part.split(":")
        for run in runs.split(","):
            m = RUN.match(run)
            lo = int(m.group(1))
            hi = int(m.group(2)) if m.group(2) else lo
            for z in range(lo, hi + 1):
                result.append((int(x), z))
    return result


def main():
    envelopes = {}
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        for line in f:
            m = ENVELOPE.search(line)
            if m:
                envelopes[(m.group(1), m.group(2))] = [int(v) for v in m.groups()[2:]]
    rc_columns = {}
    with open(sys.argv[2], encoding="utf-8", errors="replace") as f:
        for line in f:
            m = RC_COLUMNS.search(line)
            if m:
                rc_columns[(m.group(1), m.group(2), m.group(3))] = m.group(4)
    generated = 0
    problems = []
    with open(sys.argv[2], encoding="utf-8", errors="replace") as f:
        for line in f:
            r = forced(line)
            if not r:
                continue
            adapter, key, ok, n, writes, full, square, spare = r[:8]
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
            if env is None and key.startswith("iaf:"):
                _, family, sx, sz = key.split(":")
                if family.endswith("_myrmex_hive"):
                    family = "myrmex_hive"
                found, exact, chunk = [], [], []
                for (a, k), v in envelopes.items():
                    km = re.match(r"(.+)@(-?\d+),(-?\d+),(-?\d+)$", k)
                    if a == adapter and km and km.group(1) == family and abs(int(km.group(2)) - int(sx)) <= 96 and abs(int(km.group(4)) - int(sz)) <= 96:
                        found.append(v)
                        if km.group(2) == sx and km.group(4) == sz:
                            exact.append(v)
                        if int(km.group(2)) >> 4 == int(sx) >> 4 and int(km.group(4)) >> 4 == int(sz) >> 4:
                            chunk.append(v)
                tiers = [t for t in (exact, chunk, found) if t]
                env = tiers[0][0] if tiers and len(tiers[0]) == 1 else None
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
            if adapter == "recurrentcomplex":
                cols = columns_of(rc_columns.get(r[8], ""))
                others = [v for (a, k), v in envelopes.items() if a == adapter and k != key
                          and v[0] <= square[2] and square[0] <= v[3] and v[2] <= square[3] and square[1] <= v[5]]
                own = [c for c in cols if env[0] <= c[0] <= env[3] and env[2] <= c[1] <= env[5]]
                rest = [c for c in cols if not (env[0] <= c[0] <= env[3] and env[2] <= c[1] <= env[5])]
                outside = [c for c in rest if not any(v[0] <= c[0] <= v[3] and v[2] <= c[1] <= v[5] for v in others)]
                heights = env[1] <= writes[1] and writes[4] <= env[4]
                ok_cols = len(cols) > 0 and not outside and heights
                print("%s %s %s: %d writes within %s, envelope %s; columns %d, inside its own envelope %d, inside %d other recorded envelopes %d, outside %d; own envelope alone covers all: %s%s"
                      % ("INSIDE" if ok_cols else "OUTSIDE", adapter, key, n, writes, env, len(cols), len(own), len(others),
                         len(rest) - len(outside), len(outside), len(own) == len(cols), (" e.g. %s" % outside[:5]) if outside else ""))
                if not ok_cols:
                    problems.append("%s %s wrote outside its envelopes%s" % (adapter, key, "" if cols else " (no columns line)"))
                continue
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
