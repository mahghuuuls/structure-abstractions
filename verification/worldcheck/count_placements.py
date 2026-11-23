"""Counts the placement records in a saved world, reading the file directly.

Usage (from the repository root):
  python verification/worldcheck/count_placements.py <world folder>
"""
import importlib.util
import os
import sys

sys.dont_write_bytecode = True
_spec = importlib.util.spec_from_file_location("check_placements", os.path.join(os.path.dirname(os.path.abspath(__file__)), "check_placements.py"))
cp = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(cp)

ledger = cp.read_gzip_nbt(os.path.join(sys.argv[1], "data", "structureabstractions_ledger.dat"))["data"]
states = {}
for p in ledger["placements"]:
    states[p["state"]] = states.get(p["state"], 0) + 1
print("SUMMARY placements=%d states=%s" % (len(ledger["placements"]), dict(sorted(states.items()))))
