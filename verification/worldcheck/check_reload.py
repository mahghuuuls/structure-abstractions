"""Checks that land the library made in an earlier session still counts as new after a restart.

Usage (from the repository root):
  python verification/worldcheck/check_reload.py <world after session 1> <world after session 2>

Reads the files directly, independent of the library:
- earlier chunks are the chunks saved in the session-1 world;
- tagged earlier chunks carry the library's new-terrain tag there;
- a later placement is one whose id is not in the session-1 records;
- counts later placements whose structure, terrain-change or entrance space reaches a tagged
  earlier chunk. Such a placement passed the new-terrain rule on a chunk read back from disk.
- a later placement that reaches an untagged earlier chunk is a problem.
Prints a summary; exit code 1 when a later placement reaches an untagged earlier chunk, or when
no later placement reaches a tagged earlier chunk (the run then shows nothing).
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_here = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("check_old_terrain", os.path.join(_here, "check_old_terrain.py"))
ot = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(ot)
cp = ot.cp


def chunks_of(placement):
    out = set()
    for b in placement["structure"] + placement["terrain"] + placement["routes"] + placement["support"]:
        for cx in range(b[0] >> 4, (b[3] >> 4) + 1):
            for cz in range(b[2] >> 4, (b[5] >> 4) + 1):
                out.add((cx, cz))
    return out


def main():
    first_folder, second_folder = sys.argv[1], sys.argv[2]
    first = ot.chunk_roots(first_folder)
    tagged = {k for k, root in first.items() if root.get(ot.TAG)}
    untagged = set(first) - tagged
    first_ids = {p["id"] for p in cp.read_gzip_nbt(os.path.join(first_folder, "data", "structureabstractions_ledger.dat"))["data"]["placements"]}
    later = [p for p in cp.read_gzip_nbt(os.path.join(second_folder, "data", "structureabstractions_ledger.dat"))["data"]["placements"]
             if p["id"] not in first_ids]
    reaching = 0
    problems = []
    for p in later:
        touched = chunks_of(p)
        if touched & tagged:
            reaching += 1
            if reaching <= 5:
                print("placement #%d reaches earlier tagged chunks %s" % (p["id"], sorted(touched & tagged)))
        for k in sorted(touched & untagged):
            problems.append("placement #%d reaches untagged earlier chunk %d,%d" % (p["id"], k[0], k[1]))
    for line in problems[:20]:
        print("PROBLEM " + line)
    print("SUMMARY earlier_chunks=%d earlier_tagged=%d later_placements=%d later_reaching_tagged_earlier=%d problems=%d" % (
        len(first), len(tagged), len(later), reaching, len(problems)))
    sys.exit(1 if problems or reaching == 0 else 0)


if __name__ == "__main__":
    main()
