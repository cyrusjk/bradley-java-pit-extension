#!/usr/bin/env python3
"""End-to-end proof for P8.4 (canned mutation sets): a fixture runs through PIT with
-Dbradley.mutatorSets pointing at a sets file, and the set names are selected through PIT's own
--mutators flag.

A selected set records exactly the mutants of enumerating its members (O1). An unknown set fails
with PIT's own unknown-mutator error (O2). Overlapping sets compose to the deduplicated union in
either order (O3), and a set member that is a family alias resolves through (O4). A cycle (O5),
an unknown member (O6), a missing or malformed file (O8) each fail loudly before mutation work,
naming the cycle, the set and member, the path or the line. A property that names no selected set
leaves the run untouched (O7).

  check_sets.py <fixture>
"""
import os
import pathlib
import subprocess
import sys
import tempfile

os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus

ENUMERATED = "bradley.SCREENING_ZERO,INCREMENTS"
SCREENING_FAMILY = ("bradley.SCREENING_VOID,bradley.SCREENING_BOOLEAN,"
                    "bradley.SCREENING_ZERO,bradley.SCREENING_EMPTY,"
                    "bradley.SCREENING_NULL")


def fail(msg):
    print(f"check_sets: {msg}")
    return 1


def run_pit(fixture, classes, tests, cp, jars, report, mutators, sets_property=None):
    cmd = [str(corpus.JAVA)]
    if sets_property is not None:
        cmd += [f"-Dbradley.mutatorSets={sets_property}"]
    cmd += ["-cp", os.pathsep.join(jars),
            "org.pitest.mutationtest.commandline.MutationCoverageReport",
            "--reportDir", str(report),
            "--targetClasses", f"{corpus.package_of(fixture)}.*",
            "--targetTests", f"{corpus.package_of(fixture)}.*Test",
            "--sourceDirs", str(fixture / "src/main/java"),
            "--outputFormats", "bradley", "--timestampedReports", "false",
            "--mutators", mutators]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def findings_of(report):
    """The run's recorded findings, order-independent: one sorted line per recorded mutant."""
    path = pathlib.Path(report) / "findings.jsonl"
    if not path.exists():
        return None
    return sorted(l for l in path.read_text().splitlines() if l.strip())


def expect_ok(label, run):
    if run.returncode != 0:
        print(f"check_sets: {label} failed unexpectedly (non-zero exit)")
        print(f"stdout: {run.stdout[-2000:]}")
        print(f"stderr: {run.stderr[-2000:]}")
        return False
    return True


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        jars = corpus.runtime_jars()

        # ---- R1: the enumerated reference run, no property (O1/O7 reference). ----
        ref = work / "ref-report"
        run = run_pit(fixture, classes, tests, cp, jars, ref, ENUMERATED)
        if not expect_ok("the enumerated reference run", run):
            return 1
        enumerated = findings_of(ref)
        if not enumerated:
            return fail("the enumerated reference run recorded no findings")

        # ---- O1: a selected set records exactly the enumerated mutants. ----
        selected = work / "selected.toml"
        selected.write_text('[sets]\nSELECTED = "bradley.SCREENING_ZERO,INCREMENTS"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "set-report",
                      "SELECTED", sets_property=selected)
        if not expect_ok("the set-selected run", run):
            return 1
        if findings_of(work / "set-report") != enumerated:
            return fail("O1: the set-selected run does not record the enumerated mutants")

        # ---- O2: an unknown set name fails with PIT's own unknown-mutator error. ----
        run = run_pit(fixture, classes, tests, cp, jars, work / "unknown-report",
                      "NOPE_SET", sets_property=selected)
        if run.returncode == 0:
            return fail("O2: the unknown set name did not fail the run")
        if "NOPE_SET" not in run.stdout + run.stderr or "unknown" not in run.stdout + run.stderr:
            return fail("O2: the failure does not name the unknown set")

        # ---- O3: overlapping sets compose to the deduplicated union, in either order. ----
        overlap = work / "overlap.toml"
        overlap.write_text('[sets]\n'
                           'SETA = "bradley.SCREENING_ZERO"\n'
                           'SETB = "bradley.SCREENING_ZERO,INCREMENTS"\n')
        for order in ("SETA,SETB", "SETB,SETA"):
            run = run_pit(fixture, classes, tests, cp, jars, work / f"overlap-{order}",
                          order, sets_property=overlap)
            if not expect_ok(f"the overlapping selection {order}", run):
                return 1
            if findings_of(work / f"overlap-{order}") != enumerated:
                return fail(f"O3: {order} does not record the deduplicated union")

        # ---- O4: a set member that is a family alias resolves through. ----
        mixed = work / "mixed.toml"
        mixed.write_text('[sets]\nMIXED = "bradley.SCREENING,INCREMENTS"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "group-ref-report",
                      SCREENING_FAMILY + ",INCREMENTS")
        if not expect_ok("the enumerated family-reference run", run):
            return 1
        family_ref = findings_of(work / "group-ref-report")
        if not family_ref:
            return fail("the enumerated family-reference run recorded no findings")
        run = run_pit(fixture, classes, tests, cp, jars, work / "mixed-report",
                      "MIXED", sets_property=mixed)
        if not expect_ok("the group-composed run", run):
            return 1
        if findings_of(work / "mixed-report") != family_ref:
            return fail("O4: the set with a family-alias member does not resolve through")

        # ---- O5: a cycle fails loudly, naming the cycle. ----
        cyclic = work / "cyclic.toml"
        cyclic.write_text('[sets]\nCA = "CB"\nCB = "CA"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "cycle-report",
                      "CA", sets_property=cyclic)
        if run.returncode == 0:
            return fail("O5: the cyclic sets did not fail the run")
        out = run.stdout + run.stderr
        if "cycle" not in out or "CA" not in out or "CB" not in out:
            return fail("O5: the failure does not name the cycle")

        # ---- O6: an unknown member fails loudly, naming set and member. ----
        bad = work / "bad.toml"
        bad.write_text('[sets]\nBAD = "MATH,NOPE_NOT_A_MUTATOR"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "member-report",
                      "BAD", sets_property=bad)
        if run.returncode == 0:
            return fail("O6: the unknown member did not fail the run")
        out = run.stdout + run.stderr
        if "BAD" not in out or "NOPE_NOT_A_MUTATOR" not in out:
            return fail("O6: the failure does not name the set and the member")

        # ---- O8: a missing file fails naming the path; a malformed file names the line. ----
        run = run_pit(fixture, classes, tests, cp, jars, work / "missing-report",
                      "bradley.SCREENING_ZERO", sets_property=work / "absent.toml")
        if run.returncode == 0:
            return fail("O8: a missing sets file did not fail the run")
        if "absent.toml" not in run.stdout + run.stderr:
            return fail("O8: the failure does not name the missing path")
        malformed = work / "malformed.toml"
        malformed.write_text('[other]\nSELECTED = "MATH"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "malformed-report",
                      "bradley.SCREENING_ZERO", sets_property=malformed)
        if run.returncode == 0:
            return fail("O8: a malformed sets file did not fail the run")
        out = run.stdout + run.stderr
        if "line 1" not in out or "other" not in out:
            return fail("O8: the failure does not name the offending line and table")

        # ---- O7: a property naming an unselected set leaves the run untouched. ----
        run = run_pit(fixture, classes, tests, cp, jars, work / "single-ref-report",
                      "bradley.SCREENING_ZERO")
        if not expect_ok("the single-mutator reference run", run):
            return 1
        single_ref = findings_of(work / "single-ref-report")
        run = run_pit(fixture, classes, tests, cp, jars, work / "single-set-report",
                      "bradley.SCREENING_ZERO", sets_property=selected)
        if not expect_ok("the single-mutator run with an unused property", run):
            return 1
        if findings_of(work / "single-set-report") != single_ref:
            return fail("O7: an unused sets property moved the run")

    print("check_sets: a selected set records exactly the enumerated mutants; an unknown set "
          "fails with PIT's unknown-mutator error; overlapping sets compose to the deduplicated "
          "union in either order; a family-alias member resolves through; a cycle, an unknown "
          "member, a missing or malformed file each fail loudly; an unused property leaves the "
          "run untouched")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))