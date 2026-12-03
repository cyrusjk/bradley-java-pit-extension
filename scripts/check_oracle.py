#!/usr/bin/env python3
"""Fail if a test method states no oracle.

A test whose expected value came from watching the code is a transcript. The rule (PLAN.md §2.2)
is that every test carries one line saying where its expectation came from — in the comment block
above the annotation, or inside the method.

Usage: check_oracle.py [PATH ...]      (default: */src/test/java)
Exit: 0 clean, 1 violations, 2 the paths matched nothing (a check that inspected nothing is a bug).
"""
import re
import sys
from pathlib import Path

ANN = re.compile(r"@(Test|ParameterizedTest|RepeatedTest)\b")
ORACLE = re.compile(r"\boracle:", re.IGNORECASE)
COMMENTISH = re.compile(r"^\s*(//|/\*|\*|@)")


def oracle_window(lines, ann_idx):
    """Return (first, last) index range that may carry the oracle declaration."""
    first = ann_idx
    k = ann_idx - 1
    while k >= 0 and lines[k].strip() and COMMENTISH.match(lines[k]):
        first = k
        k -= 1
    return first


def method_end(lines, start_idx):
    j = start_idx
    while j < len(lines) and "{" not in lines[j]:
        j += 1
    depth, started = 0, False
    for k in range(j, len(lines)):
        depth += lines[k].count("{") - lines[k].count("}")
        started = started or "{" in lines[k]
        if started and depth == 0:
            return k
    return len(lines) - 1


def check(path):
    lines = path.read_text(encoding="utf-8").splitlines()
    missing = []
    for i, line in enumerate(lines):
        if not ANN.search(line) or line.strip().startswith("//"):
            continue
        first = oracle_window(lines, i)
        last = method_end(lines, i)
        if not any(ORACLE.search(lines[k]) for k in range(first, last + 1)):
            missing.append(i + 1)
    return missing


def java_files(paths):
    for path in paths:
        if path.is_file() and path.suffix == ".java":
            yield path
        elif path.is_dir():
            yield from sorted(path.rglob("*.java"))


def main(argv):
    args = [Path(a) for a in argv[1:] if not a.startswith("--")]
    targets = args or [d for d in sorted(Path(".").glob("*/src/test/java")) if d.is_dir()]
    files = list(java_files(targets))
    if not files:
        print(f"check_oracle: no test sources under {[str(t) for t in targets]}", file=sys.stderr)
        return 2
    violations = 0
    for path in files:
        for line in check(path):
            violations += 1
            print(f"{path}:{line}: @Test has no `oracle:` line")
    print(f"check_oracle: {len(files)} files, {violations} violation(s)")
    return 1 if violations else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
