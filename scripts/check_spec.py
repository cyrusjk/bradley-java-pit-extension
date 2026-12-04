#!/usr/bin/env python3
"""Two checks on test specs, plus a traceability matrix:

1. Every @Test carries a `spec:` line (PLAN.md §2.2) — a test whose expected value came from
   watching the code is a transcript.
2. Every `NS#ID` reference in a spec line resolves to a real obligation (`O<n>`) or invariant
   (`I<n>`) in `docs/contracts/NS.md`. Forward-only: a pointer that names nothing must fail rather
   than silently point at air.

`--matrix` inverts the links into a requirements traceability matrix — contract row → the test(s)
that cite it — and flags rows no test cites. It is a report, not a gate: an uncovered row is
surfaced for the human (S3/S4), not a build failure. A dangling reference is the forward check's
job and is assumed to have already failed the build.

The `NS#ID` form is the machine-checkable half of a spec line. Prose after it — a human summary,
`PLAN.md §2.2`, section names — is the pointer's reader, not its payload, and is not checked.

Usage:
  check_spec.py [PATH ...]           forward check (gate); default src/test/java
  check_spec.py --matrix [PATH ...]  emit the traceability matrix as markdown to stdout
  check_spec.py --matrix --output F  emit the traceability matrix to the file F
Exit: 0 clean, 1 violations, 2 the paths matched nothing (a check that inspected nothing is a bug).
"""
import re
import sys
from pathlib import Path

ANN = re.compile(r"@(Test|ParameterizedTest|RepeatedTest)\b")
SPEC = re.compile(r"\bspec:", re.IGNORECASE)
COMMENTISH = re.compile(r"^\s*(//|/\*|\*|@)")
# A machine-checkable reference: contract-id '#' O/I + ordinal, e.g. P1.5#O3, P1.5#I4.
REF = re.compile(r"\b([A-Za-z0-9][A-Za-z0-9.]*)#([OI])(\d+)\b")
CONTRACTS_DIR = Path("docs/contracts")


def spec_window(lines, ann_idx):
    """Return (first, last) index range that may carry the spec declaration."""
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


def contract_rows(md_path):
    """Ordered {id: summary} for a contract's obligations (`O<n>`) and invariants (`I<n>`).

    Obligations live in any table whose header's first cell is `id` (the main §Obligations table
    and each amendment's "Obligations gained" table); their summary is the `given` cell. Invariants
    are the ordered list under §Invariants; their summary is the bolded title.
    """
    text = Path(md_path).read_text(encoding="utf-8")
    rows = {}
    in_table = False
    for line in text.splitlines():
        s = line.strip()
        if not s.startswith("|"):
            in_table = False
            continue
        cells = [c.strip().strip("`").strip() for c in s.strip("|").split("|")]
        if cells and cells[0] == "id":
            in_table = True
            continue
        if in_table and cells and re.match(r"^O\d+$", cells[0]):
            rows[cells[0]] = cells[1] if len(cells) > 1 else ""
    inv = text.split("## Invariants", 1)
    if len(inv) > 1:
        section = inv[1].split("\n## ", 1)[0]
        n = 0
        for l in section.splitlines():
            if re.match(r"^\s*\d+\.\s", l):
                n += 1
                title = re.search(r"\*\*(.+?)\*\*", l)
                rows["I%d" % n] = title.group(1).strip().rstrip(".") if title else l.strip()[:60]
    return rows


def contract_ids(md_path):
    return set(contract_rows(md_path))


def check(path):
    lines = Path(path).read_text(encoding="utf-8").splitlines()
    missing = []
    unresolved = []
    for i, line in enumerate(lines):
        if not ANN.search(line) or line.strip().startswith("//"):
            continue
        first = spec_window(lines, i)
        last = method_end(lines, i)
        window = lines[first:last + 1]
        if not any(SPEC.search(l) for l in window):
            missing.append(i + 1)
            continue
        for l in window:
            for m in REF.finditer(l):
                ns, kind, num = m.group(1), m.group(2), m.group(3)
                fid = kind + num
                cpath = CONTRACTS_DIR / (ns + ".md")
                if not cpath.exists():
                    unresolved.append((i + 1, f"{ns}#{fid}: names no contract at {cpath}"))
                elif fid not in contract_ids(cpath):
                    unresolved.append((i + 1, f"{ns}#{fid}: not found in {ns}.md"))
    return missing, unresolved


def references(files):
    """{(namespace, id): {(file, line)}} from every spec: reference in the test sources."""
    refs = {}
    for path in files:
        lines = Path(path).read_text(encoding="utf-8").splitlines()
        for i, line in enumerate(lines):
            if not ANN.search(line) or line.strip().startswith("//"):
                continue
            first = spec_window(lines, i)
            last = method_end(lines, i)
            for l in lines[first:last + 1]:
                for m in REF.finditer(l):
                    key = (m.group(1), m.group(2) + m.group(3))
                    refs.setdefault(key, set()).add((str(path), i + 1))
    return refs


def matrix(files):
    refs = references(files)
    contracts = sorted(p for p in CONTRACTS_DIR.glob("*.md") if p.name != "TEMPLATE.md")
    out = ["# Traceability matrix", ""]
    for cpath in contracts:
        rows = contract_rows(cpath)
        if not rows:
            continue
        ns = cpath.stem
        out.append(f"## {ns}")
        out.append("")
        out.append("| id | given | covered by |")
        out.append("|---|---|---|")
        uncovered = []
        for fid, summary in rows.items():
            locs = sorted(refs.get((ns, fid), set()))
            if locs:
                covered = ", ".join(f"{Path(f).name}:{ln}" for f, ln in locs)
            else:
                covered = "**uncovered**"
                uncovered.append(fid)
            out.append(f"| {fid} | {summary} | {covered} |")
        out.append("")
        out.append(f"Coverage: {len(rows) - len(uncovered)}/{len(rows)} rows."
                   + (f" Uncovered: {', '.join(uncovered)}" if uncovered else ""))
        out.append("")
    return "\n".join(out)


def java_files(paths):
    for path in paths:
        if path.is_file() and path.suffix == ".java":
            yield path
        elif path.is_dir():
            yield from sorted(path.rglob("*.java"))


def main(argv):
    argv = argv[1:]
    matrix_mode = "--matrix" in argv
    out_path = None
    if "--output" in argv:
        idx = argv.index("--output")
        out_path = argv[idx + 1]
        del argv[idx:idx + 2]
    args = [Path(a) for a in argv if not a.startswith("--")]
    targets = args or [d for d in [Path("src/test/java")] if d.is_dir()]
    files = list(java_files(targets))
    if not files:
        print(f"check_spec: no test sources under {[str(t) for t in targets]}", file=sys.stderr)
        return 2
    if matrix_mode:
        text = matrix(files)
        if out_path:
            Path(out_path).parent.mkdir(parents=True, exist_ok=True)
            Path(out_path).write_text(text + "\n", encoding="utf-8")
        else:
            print(text)
        return 0
    violations = 0
    for path in files:
        missing, unresolved = check(path)
        for line in missing:
            violations += 1
            print(f"{path}:{line}: @Test has no `spec:` line")
        for line, msg in unresolved:
            violations += 1
            print(f"{path}:{line}: spec reference {msg}")
    print(f"check_spec: {len(files)} files, {violations} violation(s)")
    return 1 if violations else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
