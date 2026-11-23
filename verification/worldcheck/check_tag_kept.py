"""Checks that chunks tagged as new terrain keep the tag after a restart and a later save.

Usage (from the repository root):
  python verification/worldcheck/check_tag_kept.py <world after session 1> <world after a later session>

Reads the files directly, independent of the library. The game writes a whole new chunk record
each time it saves a chunk, and the library writes the new-terrain tag into that record only
from what it holds in memory for the chunk (NewTerrainTracker). A chunk that session 1 saved
with the tag, and that a later session loaded from disk and saved again (its saved world time,
Level.LastUpdate, is newer), keeps the tag only when the library read the tag back on load.
Counts those re-saved chunks and lists any that lost the tag. Exit code 1 when one lost it, or
when no tagged chunk was re-saved (the run then shows nothing).
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_old_terrain", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_old_terrain.py"))
ot = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ot)


def main():
    first = ot.chunk_roots(sys.argv[1])
    later = ot.chunk_roots(sys.argv[2])
    tagged = [k for k, root in first.items() if root.get(ot.TAG)]
    resaved = []
    lost = []
    for k in tagged:
        if k not in later:
            continue
        if later[k]["Level"]["LastUpdate"] > first[k]["Level"]["LastUpdate"]:
            resaved.append(k)
            if not later[k].get(ot.TAG):
                lost.append(k)
    for k in lost:
        print("LOST chunk %d,%d was saved again without the new-terrain tag" % k)
    print("SUMMARY tagged_in_session1=%d resaved_later=%d lost_tag=%d" % (len(tagged), len(resaved), len(lost)))
    sys.exit(1 if lost or not resaved else 0)


if __name__ == "__main__":
    main()
