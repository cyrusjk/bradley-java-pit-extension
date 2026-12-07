#!/usr/bin/env python3
"""Report a dogfood baseline: counts per status, and the survivors' location for the human.

The baseline is the P5.3 JSONL (one object per mutant: h/op/d/s/t). A survivor is a Bradley
operator whose own tests did not kill the mutation — the very gap mutation testing exists to
surface.
"""
import json
import sys
from collections import Counter


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    path = argv[1]
    try:
        with open(path, encoding="utf-8") as f:
            rows = [json.loads(line) for line in f if line.strip()]
    except OSError as e:
        print(f"dogfood_report: {e}", file=sys.stderr)
        return 2
    if not rows:
        print("dogfood_report: no mutants recorded — the run produced nothing", file=sys.stderr)
        return 1
    statuses = Counter(r["s"] for r in rows)
    total = len(rows)
    killed = statuses.get("KILLED", 0)
    survived = statuses.get("SURVIVED", 0)
    print(f"dogfood: {total} mutants, {killed} killed "
          f"({100.0 * killed / total:.1f}%), {survived} survived")
    for status, count in sorted(statuses.items()):
        print(f"  {status}={count}")
    # Report only: the ratchet gate (P5.3) gates on regressions against a committed baseline, not on
    # the absolute survivor count. This script surfaces the gaps; it does not block on them.
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
