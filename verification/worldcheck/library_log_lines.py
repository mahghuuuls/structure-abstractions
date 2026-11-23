"""Lists the library's log lines after the server finished starting.

Usage (from the repository root):
  python verification/worldcheck/library_log_lines.py <server log>

Prints every line from the "Structure Abstractions" logger after the server's "Done (" line and
their number. Exit code 1 when there is at least one. On a dedicated server Forge fires the library's server-starting
and server-started steps after that line, so a startup note written there, such as the one about
another mod owning /sa, is counted too; read the listed lines.
"""
import sys


def main():
    started = False
    found = []
    with open(sys.argv[1], encoding="utf-8", errors="replace") as f:
        for line in f:
            if not started:
                started = "DedicatedServer]: Done (" in line
                continue
            if "[Structure Abstractions]" in line:
                found.append(line.rstrip("\n"))
    for line in found[:50]:
        print(line)
    print("SUMMARY server_started=%s library_lines_after_start=%d" % (started, len(found)))
    sys.exit(1 if found or not started else 0)


if __name__ == "__main__":
    main()
