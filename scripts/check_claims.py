#!/usr/bin/env python3
"""Verify the machine-checkable claims in docs/claims.md against the repo.

Reads the ```yaml block under "## Machine-checked values" and checks each declared value against
reality:
  operators  — operator rows in docs/operators.md
  families   — distinct family values in docs/operators.md
  tests      — @Test methods in src/test/java
  packages   — immediate subpackages of src/main/java/bradley/pit

It also checks the invariant claims with no declared value:
  spdx       — every src/**/*.java carries an SPDX-License-Identifier header

Drift between the register and reality fails the gate, forcing a deliberate (reviewed) update of
docs/claims.md and the doc that cites the number, rather than a silent divergence.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent


def declared():
    text = (ROOT / "docs/claims.md").read_text()
    block = re.search(r"```yaml\n(.*?)\n```", text, re.DOTALL)
    if not block:
        print("check_claims: no ```yaml block in docs/claims.md", file=sys.stderr)
        sys.exit(2)
    out = {}
    for line in block.group(1).splitlines():
        if ":" in line:
            key, val = line.split(":", 1)
            out[key.strip()] = int(val.strip())
    return out


def reality():
    op_lines = [l for l in (ROOT / "docs/operators.md").read_text().splitlines()
                if l.startswith("| `bradley.")]
    operators = len(op_lines)
    families = len({l.split("|")[2].strip() for l in op_lines})

    tests = 0
    for p in (ROOT / "src/test/java").rglob("*.java"):
        tests += sum(1 for l in p.read_text().splitlines() if re.search(r"@Test\b", l))

    packages = len([p for p in (ROOT / "src/main/java/bradley/pit").iterdir() if p.is_dir()])

    missing_spdx = [str(p) for p in (ROOT / "src").rglob("*.java")
                    if "SPDX-License-Identifier" not in p.read_text()]

    return {"operators": operators, "families": families, "tests": tests,
            "packages": packages, "spdx_missing": missing_spdx}


def main():
    want = declared()
    got = reality()
    missing_spdx = got.pop("spdx_missing")
    bad = {k: (want.get(k), got.get(k)) for k in set(want) | set(got) if want.get(k) != got.get(k)}
    failed = False
    for key in sorted(bad):
        w, g = bad[key]
        print(f"check_claims: {key} drifted — declared {w}, actual {g}", file=sys.stderr)
        failed = True
    if missing_spdx:
        print(f"check_claims: {len(missing_spdx)} source files missing an SPDX header "
              f"(first: {missing_spdx[0]})", file=sys.stderr)
        failed = True
    if failed:
        print("check_claims: update docs/claims.md (and the docs that cite it) and re-run",
              file=sys.stderr)
        return 1
    print("check_claims: ok —", ", ".join(f"{k}={got[k]}" for k in sorted(got)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
