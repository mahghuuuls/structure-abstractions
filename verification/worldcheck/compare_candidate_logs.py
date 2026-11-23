"""Compares the library's terrain-independent candidate decisions between two runs (REQ-032).

Usage (from the repository root):
  python verification/worldcheck/compare_candidate_logs.py <server log A> <world A> <server log B> <world B>

Both runs need detailed logging for the whole run, the same seed, settings and mod set. The
library decides one candidate roll per chunk and structure type when the chunk is populated, so
for every chunk populated in both saved worlds (read from the files, TerrainPopulated) and every
type, the two logs must agree on whether there was a candidate (the chance roll) and, when
there was, on its template, rotation and anchor. Outcomes (approved or a rejection reason) may
differ when they depend on terrain or on other placements; each differing outcome is listed with
both results. A rejection for biome or dimension does not depend on terrain or history, so a
difference where either side is one of those is a disagreement too. Exit code 1 on any
disagreement in the terrain-independent part, or when fewer than 20 chunks were compared.
"""
import importlib.util
import os
import re
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_old_terrain", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_old_terrain.py"))
ot = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ot)

TERRAIN_INDEPENDENT = ("rejected: biome", "rejected: dimension")
LINE = re.compile(r"\]: candidate chunk (-?\d+),(-?\d+) type (\S+) (template .*? anchor -?\d+,-?\d+) (rejected: .+|approved: placement #\d+)$")


def candidates(log):
    out = {}
    with open(log, encoding="utf-8", errors="replace") as f:
        for line in f:
            m = LINE.search(line.rstrip("\n"))
            if m:
                key = (int(m.group(1)), int(m.group(2)), m.group(3))
                verdict = "approved" if m.group(5).startswith("approved") else m.group(5)
                out[key] = (m.group(4), verdict)
    return out


def populated(world):
    return {k for k, root in ot.chunk_roots(world).items() if root["Level"].get("TerrainPopulated")}


def main():
    a, b = candidates(sys.argv[1]), candidates(sys.argv[3])
    both = populated(sys.argv[2]) & populated(sys.argv[4])
    types = sorted({k[2] for k in a} | {k[2] for k in b})
    problems = []
    same_outcome = 0
    differing = []
    rolls = 0
    for (cx, cz) in sorted(both):
        for t in types:
            ka = a.get((cx, cz, t))
            kb = b.get((cx, cz, t))
            if ka is None and kb is None:
                continue
            rolls += 1
            if (ka is None) != (kb is None):
                problems.append("chunk %d,%d type %s: candidate in one run only (%s / %s)" % (cx, cz, t, ka, kb))
                continue
            if ka[0] != kb[0]:
                problems.append("chunk %d,%d type %s: choices differ: %s / %s" % (cx, cz, t, ka[0], kb[0]))
            if ka[1] == kb[1]:
                same_outcome += 1
            elif ka[1] in TERRAIN_INDEPENDENT or kb[1] in TERRAIN_INDEPENDENT:
                problems.append("chunk %d,%d type %s: a terrain-independent rejection differs: %s / %s" % (cx, cz, t, ka[1], kb[1]))
            else:
                differing.append("chunk %d,%d type %s %s: run A %s, run B %s" % (cx, cz, t, ka[0], ka[1], kb[1]))
    for d in differing:
        print("DIFFERENT OUTCOME " + d)
    for p in problems[:50]:
        print("PROBLEM " + p)
    if len(both) < 20:
        problems.append("only %d chunks populated in both runs" % len(both))
    print("SUMMARY chunks_populated_in_both=%d candidates_compared=%d same_outcome=%d different_outcome=%d problems=%d"
          % (len(both), rolls, same_outcome, len(differing), len(problems)))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
