#!/usr/bin/env python3
"""Resolve suite names from iosApp/StationlyUITests/suites.conf.

    suites.py list                     # table of suites, for --list
    suites.py resolve smoke stations   # one test class per line
    suites.py destructive account      # prints the destructive ones asked for

Groups (`@name`) expand recursively; a class named twice runs once, in first
order. An unknown suite is an error that names the known ones. Standard
library only.
"""
import sys
from pathlib import Path

CONF = Path(__file__).resolve().parents[2] / "iosApp/StationlyUITests/suites.conf"


def load():
    suites = {}
    for raw in CONF.read_text().splitlines():
        line = raw.split("#", 1)[0].strip()
        if not line:
            continue
        name, *rest = line.split()
        if not rest:
            raise SystemExit(f"suites.conf: suite '{name}' lists nothing")
        if rest[0].startswith("@"):
            suites[name] = {"groups": [r[1:] for r in rest], "classes": [], "flags": []}
        else:
            suites[name] = {"groups": [], "classes": rest[0].split(","), "flags": rest[1:]}
    return suites


def expand(names, suites, seen=None):
    seen = seen or []
    out = []
    for n in names:
        if n not in suites:
            raise SystemExit(f"unknown suite '{n}'. Known: {', '.join(sorted(suites))}")
        if n in seen:
            raise SystemExit(f"suites.conf: group cycle through '{n}'")
        s = suites[n]
        out.append((n, s))
        out.extend(expand(s["groups"], suites, seen + [n]))
    return out


def main(argv):
    if not argv:
        raise SystemExit(__doc__)
    cmd, names = argv[0], argv[1:]
    suites = load()
    if cmd == "list":
        for n, s in suites.items():
            what = " ".join("@" + g for g in s["groups"]) or ", ".join(s["classes"])
            flags = f"  [{' '.join(s['flags'])}]" if s["flags"] else ""
            print(f"  {n:<12} {what}{flags}")
        return 0
    resolved = expand(names, suites)
    if cmd == "resolve":
        classes = []
        for _, s in resolved:
            for c in s["classes"]:
                if c not in classes:
                    classes.append(c)
        print("\n".join(classes))
        return 0
    if cmd == "destructive":
        hits = sorted({n for n, s in resolved if "destructive" in s["flags"]})
        print(" ".join(hits))
        return 0
    raise SystemExit(f"unknown command {cmd}")


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
