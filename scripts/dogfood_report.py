#!/usr/bin/env python3
"""Report a dogfood baseline, and (with a committed baseline) gate on regressions.

The baseline is the P5.3 JSONL (one object per mutant: h/op/d/s/t). A survivor is a Bradley
operator whose own tests did not kill the mutation — the very gap mutation testing exists to
surface.

With a committed baseline as a second argument, the gate also fails on any *untriaged* problem:
a mutant that is non-KILLED now but was KILLED before (a regression), or a mutant that is
non-KILLED now and absent before (a new survivor nobody has recorded in the backlog). A survivor
that was already non-KILLED in the committed baseline is known and does not fail the gate.
"""
import json
import sys
from collections import Counter


def key_of(row):
    return (row.get("h"), row.get("op"), row.get("d"))


def load(path):
    try:
        with open(path, encoding="utf-8") as f:
            return [json.loads(line) for line in f if line.strip()]
    except OSError as e:
        print(f"dogfood_report: {e}", file=sys.stderr)
        return None


def main(argv):
    if len(argv) not in (2, 3):
        print(__doc__)
        return 2
    rows = load(argv[1])
    if rows is None:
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

    if len(argv) != 3:
        return 0

    committed = load(argv[2])
    if committed is None:
        return 2
    prior = {key_of(r): r.get("s") for r in committed}

    problems = []
    for r in rows:
        if r.get("s") == "KILLED":
            continue
        k = key_of(r)
        p = prior.get(k)
        if p is None:
            problems.append((k, "new survivor", r.get("s")))
        elif p == "KILLED":
            problems.append((k, "regression (was KILLED)", r.get("s")))
        # else: already non-KILLED before — known, triaged in the backlog.
    if problems:
        for (h, op, d), kind, status in problems:
            print(f"dogfood: {kind}: {op} d={d} now {status}",
                  file=sys.stderr)
        print(f"dogfood: {len(problems)} untriaged problem(s) — the gate fails",
              file=sys.stderr)
        return 1
    print("dogfood: no untriaged survivors — the gate passes")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
