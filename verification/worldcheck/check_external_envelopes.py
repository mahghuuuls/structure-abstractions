"""Checks that an external mod's block writes stay inside the envelopes its adapter recorded (REQ-065).

Usage (from the repository root):
  python verification/worldcheck/check_external_envelopes.py <world with the mod> <world without it> [--adapter rexs]

Both worlds must come from the same seed and the same route, with no library placements (pilot
chance 0). Every chunk saved in both worlds is compared block by block (leaf blocks whose only
change is the "check decay" bit do not count, as in compare_chunks.py). Every changed block
must lie inside the envelope of an external structure that the world with the mod recorded as
allowed to generate. Prints the envelopes with at least one changed block inside, every changed
block outside all envelopes (up to 50), and a summary. Exit code 1 when any changed block lies
outside, or when no envelope holds a change.
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
HERE = os.path.dirname(os.path.abspath(__file__))


def load(name):
    spec = importlib.util.spec_from_file_location(name, os.path.join(HERE, name + ".py"))
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


cp = load("check_placements")
ot = load("check_old_terrain")
cc = load("compare_chunks")


def envelopes(world, adapter):
    ledger = cp.read_gzip_nbt(os.path.join(world, "data", "structureabstractions_ledger.dat"))["data"]
    out = []
    for e in ledger.get("externals", []):
        if e["adapter"] == adapter and e["decision"] == "PROCEED":
            v = list(e["envelope"][0])
            out.append((e["key"], v))
    return out


def inside(v, x, y, z):
    return v[0] <= x <= v[3] and v[1] <= y <= v[4] and v[2] <= z <= v[5]


def main():
    args = sys.argv[1:]
    adapter = "rexs"
    if "--adapter" in args:
        i = args.index("--adapter")
        adapter = args[i + 1]
        del args[i:i + 2]
    with_mod, without = args[0], args[1]
    envs = envelopes(with_mod, adapter)
    a_chunks = ot.chunk_roots(without)
    b_chunks = ot.chunk_roots(with_mod)
    common = sorted(set(a_chunks) & set(b_chunks))
    outside = []
    hits = {}
    changed_total = 0
    decay_total = 0
    for c in common:
        a, b = cc.blocks(a_chunks[c]), cc.blocks(b_chunks[c])
        for k in set(a) | set(b):
            if a.get(k) == b.get(k):
                continue
            if cc.leaf_decay_only(a.get(k), b.get(k)):
                decay_total += 1
                continue
            changed_total += 1
            x, y, z = c[0] * 16 + k[0], k[1], c[1] * 16 + k[2]
            owners = [key for key, v in envs if inside(v, x, y, z)]
            if owners:
                for key in owners:
                    hits[key] = hits.get(key, 0) + 1
            else:
                outside.append((x, y, z, a.get(k, (0, 0)), b.get(k, (0, 0))))
    for key, v in envs:
        if key in hits:
            print("ENVELOPE %s %s: %d changed blocks inside" % (key, v, hits[key]))
    for o in outside[:50]:
        print("OUTSIDE block %d %d %d: %s without the mod -> %s with it" % o)
    print("SUMMARY chunks_compared=%d envelopes=%d envelopes_with_changes=%d changed_blocks=%d outside=%d leaf_decay_ignored=%d"
          % (len(common), len(envs), len(hits), changed_total, len(outside), decay_total))
    sys.exit(1 if outside or not hits else 0)


if __name__ == "__main__":
    main()
