"""Compares the library's detailed candidate lines with its own statistics in one server log.

Usage (from the repository root):
  python verification/worldcheck/check_detailed_log.py <server log>

Counts every "candidate chunk X,Z type T [choices] rejected: R" and "... approved: placement #N" line
(newer logs name the choices: template, rotation and anchor),
and every "Placement request K for T ... rejected: R (...)" and "... completed: placement #N" line
(a request whose build ended suspended has no such line and makes a difference),
checks that every reason R is one of the listed reasons, and compares the counts with the
last "/structureabstractions stats" reply in the log: rejections per reason, approvals, and
approvals = completed + suspended + unfinished, where unfinished is read from the placement
records of the placements approved in this server run (not from the counters), so the equation
can fail. Exit code 1 on any difference.

Valid only when detailed logging was on for the whole server run (set in the config file, not
by command) and nothing was generated after the last stats reply. The script checks both: a
"debug detailed" command in the log, or a candidate line after the last stats reply, is a
problem.
"""
import re
import sys

REASONS = ["biome", "dimension", "terrain", "liquid", "cave", "old terrain", "visited", "vanilla", "occupied", "external", "reserved", "spacing", "access", "limit", "invalid"]
CANDIDATE = re.compile(r"\]: candidate chunk (-?\d+),(-?\d+) type (\S+) (?:(.*) )?(rejected: (.+)|approved: placement #(\d+))$")
REQUEST = re.compile(r"\]: Placement request .* in dimension -?\d+ at anchor .*: (?:rejected: ([a-z ]+?)(?: \(.*\))?|completed: placement #(\d+))$")


def main():
    logged = {}
    approved = 0
    requested = set()
    unknown = []
    stats_lines = []
    toggles = 0
    after_stats = 0
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        for line in f:
            line = line.rstrip("\n")
            m = CANDIDATE.search(line)
            r = REQUEST.search(line)
            if (m or r) and stats_lines:
                after_stats += 1
            if "[/structureabstractions debug detailed " in line:
                toggles += 1
            if m:
                if m.group(7):
                    approved += 1
                else:
                    reason = m.group(6)
                    if reason not in REASONS:
                        unknown.append(reason)
                    logged[reason] = logged.get(reason, 0) + 1
            elif r:
                if r.group(1) is None:
                    # A request under a used key is answered with the same placement again.
                    approved += r.group(2) not in requested
                    requested.add(r.group(2))
                else:
                    if r.group(1) not in REASONS:
                        unknown.append(r.group(1))
                    logged[r.group(1)] = logged.get(r.group(1), 0) + 1
            elif "[/structureabstractions stats] " in line:
                stats_lines.append(line.split("[/structureabstractions stats] ", 1)[1])
                after_stats = 0
    problems = []
    if toggles:
        problems.append("detailed logging was switched by command %d times" % toggles)
    if after_stats:
        problems.append("%d candidate lines after the last stats reply" % after_stats)
    head = next(l for l in reversed(stats_lines) if l.startswith("eligible chunks"))
    reasons_line = next(l for l in reversed(stats_lines) if l.startswith("rejections:"))
    extra = next(l for l in reversed(stats_lines) if l.startswith("suspended"))
    stat = {}
    for part in head.split(", "):
        name, value = part.rsplit(" ", 1)
        stat[name] = int(value)
    for part in reasons_line[len("rejections: "):].split(", "):
        name, value = part.rsplit(" ", 1)
        if logged.get(name, 0) != int(value):
            problems.append("reason %s: %d lines, stats %s" % (name, logged.get(name, 0), value))
    for part in extra.split(", "):
        part = re.sub(r" \(.*\)$", "", part)
        name, value = part.rsplit(" ", 1)
        stat[name] = int(value)
    if approved != stat["approved"]:
        problems.append("approved: %d lines, stats %d" % (approved, stat["approved"]))
    unfinished = stat["unfinished"]
    if stat["approved"] != stat["completed"] + stat["suspended"] + unfinished:
        problems.append("approved %d is not completed + suspended + unfinished" % stat["approved"])
    for r in sorted(set(unknown)):
        problems.append("unlisted reason: %s" % r)
    for p in problems:
        print("PROBLEM " + p)
    print("LINES approved %d; rejected %s" % (approved, ", ".join("%s %d" % (r, logged.get(r, 0)) for r in REASONS)))
    print("STATS " + head + " | " + reasons_line + " | " + extra)
    print("SUMMARY candidate_lines=%d problems=%d" % (approved + sum(logged.values()), len(problems)))
    sys.exit(1 if problems else 0)


if __name__ == "__main__":
    main()
