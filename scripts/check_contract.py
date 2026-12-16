#!/usr/bin/env python3
"""Validate contract files structurally: a contract that cannot be read mechanically is not a
contract, it is a memo.

Rules (see docs/history/contracts/TEMPLATE.md):
  * required sections present, in order
  * the Obligations table has exactly the four columns and no row is missing a cell
  * the trap cell begins with one of the four kinds, so it states *what* goes wrong
  * no cell is a paragraph; a paragraph is a design note in the wrong place

Exit: 0 valid, 1 violations, 2 usage.
"""
import pathlib
import re
import sys

SECTIONS = ["## Surface", "## Invariants", "## Obligations",
            "## Failure behaviour", "## Non-goals", "## Acceptance"]
COLUMNS = ["id", "given", "then", "trap", "discriminator"]
KINDS = ("equivalent", "passing-but-wrong", "misreported", "noise")
KIND_RE = re.compile(r"^(%s):\s+\S" % "|".join(re.escape(k) for k in KINDS))
NG_KINDS = ("deferred", "impossible", "rejected")
NG_RE = re.compile(r"^- `?(%s):" % "|".join(NG_KINDS))
NG_HOME = re.compile(r"P\d+\.\d+|Phase\s+\d+")
ID_RE = re.compile(r"^O\d+$")
MAX_CELL = 300


def cells(line):
    # tolerant of the `backtick` emphasis used in traps; the tag is what matters
    return [c.strip().strip("`").strip() for c in line.strip().strip("|").split("|")]


def check(path):
    text = pathlib.Path(path).read_text()
    bad = []
    for s in SECTIONS:
        if s not in text:
            bad.append(f"missing section: {s!r}")
    pos = [text.find(s) for s in SECTIONS if s in text]
    if pos != sorted(pos):
        bad.append("sections out of order")

    block = text.split("## Obligations", 1)
    if len(block) < 2:
        return bad
    # stop at the next top-level section so later tables are not read as obligations
    section = block[1].split("\n## ", 1)[0]
    table = [l for l in section.splitlines() if l.strip().startswith("|")]
    if len(table) < 3:
        bad.append("obligations: no table with a header and at least one row")
        return bad

    header = cells(table[0])
    if header != COLUMNS:
        bad.append(f"obligations: header is {header}, expected {COLUMNS}")
        return bad

    # non-goals: every bullet says which kind of "no" it is, and deferred names a home
    ng = text.split("## Non-goals", 1)
    if len(ng) > 1:
        items = [l for l in ng[1].split("\n## ", 1)[0].splitlines() if l.startswith("- ")]
        if not items:
            bad.append("non-goals: no entries")
        for l in items:
            if not NG_RE.match(l):
                bad.append(f"non-goals: untagged entry: {l[:60]!r}")
            elif l.startswith("- `deferred") or l.startswith("- deferred") or l.startswith("- `deferred:"):
                if not NG_HOME.search(l):
                    bad.append(f"non-goals: deferred entry names no home: {l[:60]!r}")

    seen = set()
    for i, line in enumerate(table[2:], start=1):
        c = cells(line)
        if len(c) != 5:
            bad.append(f"row {i}: {len(c)} cells, expected 5")
            continue
        if not all(c):
            bad.append(f"row {i}: empty cell")
        if not ID_RE.match(c[0]):
            bad.append(f"row {i}: id {c[0]!r} is not O<n>")
        elif c[0] in seen:
            bad.append(f"row {i}: duplicate id {c[0]!r}")
        seen.add(c[0])
        if not KIND_RE.match(c[3]):
            bad.append(f"row {i}: trap does not start with one of {KINDS}: {c[3][:60]!r}")
        if not c[4]:
            bad.append(f"row {i}: no discriminator — the test author cannot know what to vary")
        for j, cell in enumerate(c):
            if len(cell) > MAX_CELL:
                bad.append(f"row {i}, {COLUMNS[j]}: {len(cell)} chars > {MAX_CELL}")
    return bad


def main(argv):
    if len(argv) < 2:
        print("usage: check_contract.py <contract.md>...", file=sys.stderr)
        return 2
    total = 0
    for a in argv[1:]:
        if pathlib.Path(a).name == "TEMPLATE.md":
            continue  # meta-document: it contains illustrative tables, not obligations
        try:
            bad = check(a)
        except OSError as e:
            print(f"{a}: {e}", file=sys.stderr)
            return 2
        for b in bad:
            print(f"{a}: {b}")
        total += len(bad)
    print(f"check_contract: {len(argv) - 1} file(s), {total} violation(s)")
    return 1 if total else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
