"""Counts the chunks a saved 1.12.2 world holds, reading the overworld's region files directly.

Usage (from the repository root):
  python verification/worldcheck/count_chunks.py <world folder> [<second world folder>]

Prints the number of saved chunks, how many of them are populated (TerrainPopulated), and the
chunk range. With a second world, also the chunks saved in only one of the two and whether the
counts are equal. Exit code 1 when two worlds differ in their saved or populated chunks.
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_old_terrain", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_old_terrain.py"))
ot = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ot)


def summary(world):
    roots = ot.chunk_roots(world)
    populated = {k for k, root in roots.items() if root.get("Level", {}).get("TerrainPopulated")}
    return set(roots), populated


def describe(name, saved, populated):
    if not saved:
        return "%s: 0 chunks saved" % name
    xs = [k[0] for k in saved]
    zs = [k[1] for k in saved]
    return "%s: %d chunks saved, %d populated, chunks x %d..%d, z %d..%d" % (name, len(saved), len(populated), min(xs), max(xs), min(zs), max(zs))


def main():
    a_saved, a_pop = summary(sys.argv[1])
    print(describe(sys.argv[1], a_saved, a_pop))
    if len(sys.argv) < 3:
        return 0
    b_saved, b_pop = summary(sys.argv[2])
    print(describe(sys.argv[2], b_saved, b_pop))
    only_a, only_b = sorted(a_saved - b_saved), sorted(b_saved - a_saved)
    pop_a, pop_b = sorted(a_pop - b_pop), sorted(b_pop - a_pop)
    print("saved only in the first: %d %s" % (len(only_a), only_a[:20]))
    print("saved only in the second: %d %s" % (len(only_b), only_b[:20]))
    print("populated only in the first: %d %s" % (len(pop_a), pop_a[:20]))
    print("populated only in the second: %d %s" % (len(pop_b), pop_b[:20]))
    same = not (only_a or only_b or pop_a or pop_b)
    print("EQUAL" if same else "DIFFERENT")
    return 0 if same else 1


sys.exit(main())
