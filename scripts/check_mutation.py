#!/usr/bin/env python3
"""Acceptance oracle for a generated test: it is accepted only if it kills a mutant under PIT's own
operators, and the fixture's suite is already known green (the corpus run refuses a red suite before
a baseline exists, so "kills a mutant" implies "passes on unmutated code").

   check_mutation.py <fixture> <test-method> [<test-method> ...]

Every named method must appear as a killingTest in at least one mutation, or the gate fails. The
cross-check runs PIT's built-in operators, never our own: the oracle cannot be the thing under test.

Exit: 0 every method killed >=1 mutant, 1 a method killed none, 2 usage/precondition.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import corpus  # noqa: E402


def killing_tests(xml_path):
    root = ET.parse(xml_path).getroot()
    return [t.text or "" for t in root.iter("killingTest")]


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    fixture_name = argv[1]
    methods = argv[2:]
    fixture = corpus.ROOT / "corpus" / fixture_name
    if not (fixture / "src").exists():
        print(f"check_mutation: no such fixture {fixture_name}", file=sys.stderr)
        return 2

    import tempfile
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        xml = corpus.run_pit(fixture, classes, tests, cp, work)
        killed = killing_tests(xml)

    worst = 0
    for name in methods:
        # The JUnit5 plugin names a killing test
        # "shop.BasketTest.[engine:junit-jupiter]/[class:..]/[method:name()]".
        hits = sum(1 for t in killed if re.search(r"method:" + re.escape(name) + r"\(", t))
        if hits == 0:
            print(f"check_mutation: {name} kills 0 mutants — accepted on coverage alone")
            worst = 1
        else:
            print(f"check_mutation: {name} kills {hits} mutant(s)")
    return worst


if __name__ == "__main__":
    sys.exit(main(sys.argv))
