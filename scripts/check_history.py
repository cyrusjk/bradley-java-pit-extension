#!/usr/bin/env python3
"""End-to-end proof for P4.1 O10: the delta log is wired — a real run appends its header and delta
(a re-baseline on the first run), a second identical run appends a header with no transitions (a
delta, not a snapshot), and a third run with a different mutator set re-baselines again (a config
change is never diffed, P4.1 I3).

If the listener never wired the delta log, no file would exist and the first assertion fails. If
the writer emitted a snapshot per run, the second run would append one record per mutant (not one
header), and the "no transitions" assertion fails. If the config hash were not compared, the third
run would report the previous run's mutants as removed instead of re-baselining.

  check_history.py <fixture>
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile

os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus


def run_pit(fixture, classes, tests, cp, work, history, mutators=None):
    jars = corpus.runtime_jars()
    report = work / "report"
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false",
           "--features", f"+bradley(historyPath[{history}])"]
    chosen = mutators if mutators is not None else corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def records(path):
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text().strip().splitlines() if line.strip()]


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        history = work / "history.jsonl"

        run_pit(fixture, classes, tests, cp, work, history)
        first = records(history)
        if not first:
            print("check_history: no delta log written after the first run")
            return 1
        headers = [r for r in first if "run" in r]
        if len(headers) != 1:
            print(f"check_history: expected one header after the first run, got {len(headers)}")
            return 1
        header = headers[0]
        if not isinstance(header.get("configHash"), str) or not header["configHash"]:
            print("check_history: the header lacks a configHash")
            return 1

        run_pit(fixture, classes, tests, cp, work, history)
        second = records(history)
        headers = [r for r in second if "run" in r]
        if len(headers) != 2:
            print(f"check_history: expected two headers after two runs, got {len(headers)}")
            return 1
        transitions = [r for r in second if "from" in r]
        if transitions:
            print(f"check_history: an identical second run must append zero transitions, got {len(transitions)}")
            return 1

        # A config change is a re-baseline, never a diff (P4.1 I3): with a different mutator set
        # the previous run's mutants are not diffed away as `removed` — everything is `new` again.
        run_pit(fixture, classes, tests, cp, work, history, mutators="bradley.SCREENING_ZERO")
        third = records(history)
        headers = [r for r in third if "run" in r]
        if len(headers) != 3:
            print(f"check_history: expected three headers after three runs, got {len(headers)}")
            return 1
        if headers[2]["configHash"] == headers[0]["configHash"]:
            print("check_history: a different mutator set must change the configHash")
            return 1
        transitions = [r for r in third if "from" in r]
        removed = [r for r in third if "removed" in r]
        if transitions or removed:
            print(f"check_history: a config change must re-baseline, not diff: got {len(transitions)} "
                  f"transitions and {len(removed)} removed")
            return 1
        if not [r for r in third if "new" in r]:
            print("check_history: the re-baseline must carry every mutant as new")
            return 1

    print("check_history: the delta log is wired — first run is a re-baseline, an identical second "
          "run appends a header and zero transitions, and a config change re-baselines again")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
