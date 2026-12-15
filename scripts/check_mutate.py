#!/usr/bin/env python3
"""End-to-end proof for P7.4 (experimental @Mutate operator policy): a fixture with narrowed,
widened, unannotated, overlapping-coverage and uncovered methods runs through PIT with the
bradley plugin, and the per-method mutant set in PIT's XML report proves the engine-time policy:

  * narrowed   — only the listed operator's mutant (SCREENING_ZERO dropped)
  * widened    — an operator outside the configured set is generated (CONDITIONALS_BOUNDARY)
  * uncoveredComparison — no widened mutant leaks onto uncovered sibling code
  * unannotated — both configured operators stay
  * overlap    — two covering tests narrowing to disjoint sets keep the union (both operators)
  * uncovered  — configured mutants remain (NO_COVERAGE), never narrowed away
  * -bradley-scope — the feature disables the policy: no widened mutant anywhere

  check_mutate.py <fixture>
"""
import os
import pathlib
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

# corpus.py resolves JAVA/JAVAC at import time; make sure a JDK is reachable first (the Gradle
# Exec environment does not necessarily carry JAVA_HOME, and bare javac is not on PATH there).
os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus

MATH = "MathMutator"
BOUNDARY = "ConditionalsBoundaryMutator"
SCREENING_ZERO = "SCREENING_ZERO"


def short_mutator(name):
    """The operator label the XML carries: bare simple name of the mutator id."""
    return name.rsplit(".", 1)[-1]


def run_pit(fixture, classes, tests, cp, work, disabled=False):
    jars = corpus.runtime_jars()
    report = work / ("report-disabled" if disabled else "report")
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley,XML", "--timestampedReports", "false"]
    if disabled:
        cmd += ["--features", "-bradley-scope"]
    chosen = corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def operators_by_method(report):
    """method -> sorted set of operator labels, from PIT's XML report."""
    xml = report / "mutations.xml"
    if not xml.exists():
        raise SystemExit(f"check_mutate: no XML report at {xml}")
    out = {}
    root = ET.parse(xml).getroot()
    for m in root.findall("mutation"):
        method = m.findtext("mutatedMethod")
        mutator = short_mutator(m.findtext("mutator"))
        out.setdefault(method, set()).add(mutator)
    return {k: sorted(v) for k, v in out.items()}


def fail(msg):
    print(f"check_mutate: {msg}")
    return 1


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)

        run = run_pit(fixture, classes, tests, cp, work)
        if run.returncode != 0:
            print("check_mutate: PIT run failed unexpectedly")
            print(run.stdout[-2000:])
            print(run.stderr[-2000:])
            return 1
        got = operators_by_method(work / "report")

        def expect(method, wanted, why):
            actual = got.get(method)
            if actual != sorted(wanted):
                return fail(f"{method}: expected {sorted(wanted)}, got {actual} ({why})")
            return 0

        checks = [
            ("narrowed", {MATH}, "NARROW keeps only MATH; SCREENING_ZERO dropped (O1)"),
            ("widened", {SCREENING_ZERO, BOUNDARY},
             "WIDEN adds CONDITIONALS_BOUNDARY beyond the configured set (O2)"),
            ("unannotated", {MATH, SCREENING_ZERO},
             "no annotation keeps both configured operators (O4/O7)"),
            ("overlap", {MATH, SCREENING_ZERO},
             "two disjoint NARROW covering tests union to both operators (O5)"),
            ("uncovered", {MATH, SCREENING_ZERO},
             "uncovered method keeps configured mutants, NO_COVERAGE not narrowed away (O11)"),
            ("uncoveredComparison", {SCREENING_ZERO},
             "class-wide widening does not leak onto uncovered sibling code (O3)"),
        ]
        for method, wanted, why in checks:
            rc = expect(method, wanted, why)
            if rc:
                return rc

        # O7: disabling the feature turns the policy off — configured operators only, no widening.
        disabled = run_pit(fixture, classes, tests, cp, work, disabled=True)
        if disabled.returncode != 0:
            print("check_mutate: PIT run with -bradley-scope failed unexpectedly")
            print(disabled.stdout[-2000:])
            print(disabled.stderr[-2000:])
            return 1
        off = operators_by_method(work / "report-disabled")
        configured = {
            "narrowed": {MATH, SCREENING_ZERO},
            "widened": {SCREENING_ZERO},
            "unannotated": {MATH, SCREENING_ZERO},
            "overlap": {MATH, SCREENING_ZERO},
            "uncovered": {MATH, SCREENING_ZERO},
            "uncoveredComparison": {SCREENING_ZERO},
        }
        for method, wanted in configured.items():
            actual = off.get(method)
            if actual != sorted(wanted):
                return fail(f"disabled {method}: expected {sorted(wanted)}, got {actual}")

    print("check_mutate: @Mutate narrow/widen policy reaches the engine-time mutant set end-to-end")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
