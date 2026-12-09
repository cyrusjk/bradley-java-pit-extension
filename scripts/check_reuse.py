#!/usr/bin/env python3
"""Prove the reuse engine skips re-running unchanged mutants (P6.1) *and* re-runs on a test edit
(P6.3), end to end.

Three passes over the same fixture:
  run 1 (no history input) runs every test and writes the history file;
  run 2 (that file as input, feature +bradley-reuse) must reuse every mutant, so
  PIT reports "Ran 0 tests" — no test is re-run (P6.1 unchanged → reuse).
  run 3 (same history file, but a method appended to a test class) must NOT reuse:
  the test's closure hash changed, so the class's coverage fingerprint changed, so
  PIT re-runs — "Ran 0 tests" must NOT appear (P6.3 test edit → re-run).

The fixture must kill every mutant (all-KILLED), otherwise a SURVIVED mutant is
re-run and "Ran 0 tests" no longer holds. fixture-field-writes kills 2/2.

  check_reuse.py <fixture>
"""
import os
import pathlib
import subprocess
import sys
import tempfile

ROOT = pathlib.Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "scripts"))
import corpus


def run_pit(fixture, classes, tests, cp, work, history_in, history_out, verify_rate=None):
    jars = corpus.runtime_jars()
    report = work / "report"
    feature = "+bradley-reuse" if verify_rate is None else f"+bradley-reuse(verifyRate[{verify_rate}])"
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "XML", "--timestampedReports", "false",
           "--features", feature]
    if history_in is not None:
        cmd += ["--historyInputLocation", str(history_in)]
    if history_out is not None:
        cmd += ["--historyOutputLocation", str(history_out)]
    chosen = corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return corpus.run(cmd)


def edit_test(source_text):
    """Append a bytecode-changing method to a test class, just before its closing brace.

    The method's own bytes are irrelevant — adding it changes the test class's method set, so its
    closure hash (P6.2) changes without touching any existing test's behaviour."""
    stripped = source_text.rstrip()
    idx = stripped.rfind("}")
    assert idx != -1, "test source has no closing brace"
    return stripped[:idx] + "\n    void sentinel() { System.out.println(\"edited\"); }\n" + stripped[idx:]


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = ROOT / "corpus" / argv[1]
    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        history1 = work / "history1.jsonl"
        history2 = work / "history2.jsonl"

        run1 = run_pit(fixture, classes, tests, cp, work, None, history1)
        run2 = run_pit(fixture, classes, tests, cp, work, history1, history2)

        # run 1 must actually run tests, or there is nothing for run 2 to reuse
        if "Ran 0 tests" in run1.stdout:
            print(f"check_reuse: FAILED — {argv[1]} run 1 ran no tests; nothing to reuse", file=sys.stderr)
            return 1
        # run 2 must reuse every mutant — the definitive signal is zero re-run tests
        if "Ran 0 tests" not in run2.stdout:
            print(f"check_reuse: FAILED — {argv[1]} run 2 re-ran tests; reuse did not happen", file=sys.stderr)
            return 1
        if not history2.exists() or not history2.read_text().strip():
            print(f"check_reuse: FAILED — {argv[1]} wrote no history on run 2", file=sys.stderr)
            return 1

        # run 3: a test class changed (a method appended), so the fingerprint changed and PIT must re-run.
        edit_dir = work / "edited-src"
        edit_dir.mkdir()
        test_sources = sorted((fixture / "src/test/java").rglob("*.java"))
        for src in test_sources:
            (edit_dir / src.name).write_text(edit_test(src.read_text()))
        edited_tests = work / "edited-test-classes"
        edited_tests.mkdir()
        corpus.run([str(corpus.JAVAC), "--release", "17", "-d", str(edited_tests),
                    "-cp", os.pathsep.join([str(classes)] + cp)]
                   + [str(p) for p in sorted(edit_dir.rglob("*.java"))])
        run3 = run_pit(fixture, classes, edited_tests, cp, work, history1, None)
        if "Ran 0 tests" in run3.stdout:
            print(f"check_reuse: FAILED — {argv[1]} run 3 reused after a test edit; the fingerprint did not change",
                  file=sys.stderr)
            return 1

        # run 4 (P6.5): verifyRate=1 samples every would-be-reused mutant, so it must re-run, not reuse.
        run4 = run_pit(fixture, classes, tests, cp, work, history1, None, verify_rate=1.0)
        if "Ran 0 tests" in run4.stdout:
            print(f"check_reuse: FAILED — {argv[1]} run 4 reused at verifyRate=1; self-verification did not re-run",
                  file=sys.stderr)
            return 1

    print(f"check_reuse: ok — {argv[1]} reused unchanged mutants (P6.1), re-ran on a test edit (P6.3), "
          "and re-ran under verifyRate=1 (P6.5)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
