"""Checks forced external structures' observed writes against their recorded envelopes (REQ-065).

Usage (from the repository root):
  python verification/worldcheck/check_forced_writes.py <server log> <client log>

The pilot's test-only command "/pilotrexs" builds one Rex's structure while a world listener
notes every block the world reports as changed, and replies "pilot rexs <name> at <x> <y> <z>:
generate returned <true|false>; writes <n> within [box]; chunks populated around <p>/25". The
world reports a change only with flag 2 and only in a populated chunk (World.markAndNotifyBlock),
so a structure counts as observed only when all 25 chunks of the 5 by 5 square around its
position were populated and its recorded envelope lies inside that square; Rex's writes with
flag 2 or 3 (template placement, data blocks, foundation).
The library's "/structureabstractions externals" reply lists each recorded envelope. Every
structure that generated must have a recorded envelope under the key <name>@<x>,<y>,<z>, and the
box of its writes must lie inside that envelope. A structure without full observation, or
with no writes reported, does not count. Exit code 1 on any miss, or when fewer than 10 structures were observed.
"""
import re
import sys

PILOT = re.compile(r"pilot rexs (\S+) at (-?\d+) (-?\d+) (-?\d+): generate returned (true|false); writes (\d+)(?: within \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\])?; chunks populated around (\d+)/25")
ENVELOPE = re.compile(r"external rexs (\S+) recorded envelope \[(-?\d+),(-?\d+),(-?\d+) -> (-?\d+),(-?\d+),(-?\d+)\]")


def main():
    envelopes = {}
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        for line in f:
            m = ENVELOPE.search(line)
            if m:
                envelopes[m.group(1)] = [int(v) for v in m.groups()[1:]]
    generated = 0
    problems = []
    with open(sys.argv[2], encoding="utf-8", errors="replace") as f:
        for line in f:
            m = PILOT.search(line)
            if not m:
                continue
            name, x, y, z, ok, n = m.group(1), m.group(2), m.group(3), m.group(4), m.group(5), int(m.group(6))
            key = "%s@%s,%s,%s" % (name, x, y, z)
            if ok != "true":
                print("NOT GENERATED %s (writes %d)" % (key, n))
                if n:
                    problems.append("%s wrote %d blocks but did not generate" % (key, n))
                continue
            env = envelopes.get(key)
            if env is None:
                problems.append("%s generated but has no recorded envelope" % key)
                continue
            populated = int(m.group(13))
            cx, cz = int(x) >> 4, int(z) >> 4
            square = [(cx - 2) * 16, (cz - 2) * 16, (cx + 3) * 16 - 1, (cz + 3) * 16 - 1]
            in_square = square[0] <= env[0] and env[3] <= square[2] and square[1] <= env[2] and env[5] <= square[3]
            if n == 0 or populated != 25 or not in_square:
                print("NOT FULLY OBSERVED %s: %d writes, %d/25 chunks populated, envelope %s inside the square: %s" % (key, n, populated, env, in_square))
                continue
            generated += 1
            writes = [int(v) for v in m.groups()[6:12]]
            inside = (env[0] <= writes[0] and env[1] <= writes[1] and env[2] <= writes[2]
                      and writes[3] <= env[3] and writes[4] <= env[4] and writes[5] <= env[5])
            print("%s %s: %d writes within %s, envelope %s" % ("INSIDE" if inside else "OUTSIDE", key, n, writes, env))
            if not inside:
                problems.append("%s wrote outside its envelope" % key)
    if generated < 10:
        problems.append("only %d structures observed" % generated)
    for p in problems:
        print("PROBLEM " + p)
    print("SUMMARY observed=%d problems=%d" % (generated, len(problems)))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
