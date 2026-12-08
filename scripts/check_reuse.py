#!/usr/bin/env python3
"""Prove the reuse engine skips re-running unchanged mutants (P6.1), end to end.

Two passes over the same fixture:
  run 1 (no history input) runs every test and writes the history file;
  run 2 (that file as input, feature +bradley-reuse) must reuse every mutant, so
  PIT reports "Ran 0 tests" — no test is re-run.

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


def run_pit(fixture, classes, tests, cp, work, history_in, history_out):
    jars = corpus.runtime_jars()
    report = work / "report"
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "XML", "--timestampedReports", "false",
           "--features", "+bradley-reuse"]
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

    print(f"check_reuse: ok — {argv[1]} reused all mutants on the second pass (Ran 0 tests)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
