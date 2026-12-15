"""Checks the record of requested placements of a saved world, reading the files directly.

Usage (from the repository root):
  python verification/worldcheck/check_requests.py <world folder> [--before <older copy of the world folder>]

Reads the files with its own reader, independent of the library's code:
- no placement id appears twice in the request file and the ledgers of all dimensions together;
- no key appears twice in one dimension;
- no ledger file holds a requested placement, and every ledger file has format 6;
- with --before, every placement of the older copy's ledgers is still there with the same values,
  apart from the clash watch, which ends by itself in a later run.
Prints one line per requested placement and a summary; exit code 1 when a rule is broken.
"""
import argparse
import glob
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)


def ledgers(world):
    """Each dimension folder's ledger: the saved data inside its "data" tag, by the folder's name."""
    out = {}
    for folder in [world] + sorted(glob.glob(os.path.join(world, "DIM*"))):
        path = os.path.join(folder, "data", "structureabstractions_ledger.dat")
        if os.path.exists(path):
            root = cp.read_gzip_nbt(path)
            out["overworld" if folder == world else os.path.basename(folder)] = root.get("data", root)
    return out


def without_watch(p):
    return {k: v for k, v in p.items() if k != "clash"} if p else None


def main():
    args = argparse.ArgumentParser()
    args.add_argument("world")
    args.add_argument("--before")
    args = args.parse_args()
    wrong = []
    ids = set()
    natural = 0
    now = ledgers(args.world)
    for name, ledger in now.items():
        if ledger["format"] != 6:
            wrong.append("the ledger of %s has format %s" % (name, ledger["format"]))
        for p in ledger["placements"]:
            natural += 1
            if "request" in p:
                wrong.append("the ledger of %s holds requested placement %s" % (name, p["id"]))
            if p["id"] in ids:
                wrong.append("placement id %s is used twice" % p["id"])
            ids.add(p["id"])
    requested = []
    path = os.path.join(args.world, "data", "structureabstractions_requests.dat")
    if os.path.exists(path):
        requested = cp.read_gzip_nbt(path)["placements"]
    keys = set()
    for p in requested:
        key = (p["dim"], p["request"]["key"])
        print("#%s dimension %s key %r type %s state %s %s" % (p["id"], key[0], key[1], p["type"], p["state"], p.get("reason", "")))
        if p["id"] in ids:
            wrong.append("placement id %s is used twice" % p["id"])
        ids.add(p["id"])
        if key in keys:
            wrong.append("key %r is used twice in dimension %s" % (key[1], key[0]))
        keys.add(key)
    kept = 0
    if args.before:
        for name, ledger in ledgers(args.before).items():
            present = {p["id"]: p for p in now.get(name, {"placements": []})["placements"]}
            for p in ledger["placements"]:
                if without_watch(present.get(p["id"])) != without_watch(p):
                    wrong.append("placement %s of %s is gone or has other values" % (p["id"], name))
                else:
                    kept += 1
    for w in wrong:
        print("WRONG: " + w)
    print("%d requested, %d other placements in %d ledger files%s, %d broken rules" % (len(requested), natural, len(now),
          "; %d of the older copy unchanged" % kept if args.before else "", len(wrong)))
    return 1 if wrong else 0


if __name__ == "__main__":
    sys.exit(main())
