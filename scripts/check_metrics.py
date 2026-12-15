#!/usr/bin/env python3
"""End-to-end proof for P6.6: the mutation series (one aggregate line per run) and the coverage
series (one line per covered class) are append-only and carry the run's real data.

  check_metrics.py <fixture>
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile

# corpus.py resolves JAVA/JAVAC at import time from JAVA_HOME, defaulting to the project's JDK 25
# toolchain (the gate runs with `JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./gradlew ...`).
os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus


def run_pit(fixture, classes, tests, cp, work, coverage_path=None, metrics_path=None):
    """Runs PIT once with the bradley listener; returns the subprocess (exit code is ignored)."""
    jars = corpus.runtime_jars()
    report = work / "report"
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false"]
    params = []
    if metrics_path is not None:
        params.append(f"metricsPath[{metrics_path}]")
    if coverage_path is not None:
        params.append(f"coveragePath[{coverage_path}]")
    if params:
        cmd += ["--features", "+bradley(" + ",".join(params) + ")"]
    chosen = corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def lines(path):
    if not path.exists():
        return []
    return path.read_text().strip().splitlines()


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)

        # Mutation series: a run named with a metrics path appends exactly one aggregate line (O1).
        # The @Stake fixture fails (CRITICAL) but must still append its metrics line first.
        metrics = work / "metrics.jsonl"
        run_pit(fixture, classes, tests, cp, work, metrics_path=str(metrics))
        got = lines(metrics)
        if len(got) != 1:
            print(f"check_metrics: expected one line after the first run, got {len(got)}")
            return 1
        line = json.loads(got[0])
        if line.get("mutantTotal") != 4:
            print(f"check_metrics: mutantTotal should be 4, got {line.get('mutantTotal')}")
            return 1
        if abs(line.get("score", -1) - 2.0 / 3.0) > 1e-9:
            print(f"check_metrics: score should be 2/3 (KILLED 2 / non-ignorable SURVIVED 1), got {line.get('score')}")
            return 1
        statuses = line.get("statuses", {})
        if statuses.get("KILLED") != 2 or statuses.get("SURVIVED") != 2:
            print(f"check_metrics: statuses should be KILLED 2 / SURVIVED 2, got {statuses}")
            return 1
        if not isinstance(line.get("commit"), str) or not line.get("commit"):
            print(f"check_metrics: commit should be the project's HEAD (a non-empty hash), got {line.get('commit')}")
            return 1
        if "coverage" in line:
            print("check_metrics: the mutation line must NOT carry a coverage field (it is its own series)")
            return 1

        # Append-only: a second run appends a second line (O1).
        run_pit(fixture, classes, tests, cp, work, metrics_path=str(metrics))
        if len(lines(metrics)) != 2:
            print(f"check_metrics: expected two lines after two runs, got {len(lines(metrics))}")
            return 1

        # Coverage series: a run named with a coverage path appends one line per covered class (O8).
        coverage = work / "coverage.jsonl"
        run_pit(fixture, classes, tests, cp, work, coverage_path=str(coverage))
        cov = lines(coverage)
        if len(cov) != 2:
            print(f"check_metrics: expected 2 coverage lines (one per covered class), got {len(cov)}")
            return 1
        class_names = {json.loads(cl).get("className") for cl in cov}
        if class_names != {"stake.Staked", "stake.Ledger"}:
            print(f"check_metrics: coverage should name Staked and Ledger (all covered classes reported), got {sorted(class_names)}")
            return 1
        for cl in cov:
            obj = json.loads(cl)
            covered, total = obj.get("coveredLines"), obj.get("totalLines")
            if not (isinstance(covered, int) and isinstance(total, int)
                    and covered >= 0 and total > 0 and covered <= total):
                print(f"check_metrics: bad coverage counts {covered}/{total} in {cl}")
                return 1

        # Append-only: a second run appends the same per-class set (O8).
        run_pit(fixture, classes, tests, cp, work, coverage_path=str(coverage))
        if len(lines(coverage)) != 4:
            print(f"check_metrics: expected 4 coverage lines after two runs, got {len(lines(coverage))}")
            return 1

        # O6/O11: no path named -> nothing written anywhere, nothing modified.
        untouched = work / "should-not-exist.jsonl"
        run_pit(fixture, classes, tests, cp, work)
        if untouched.exists():
            print("check_metrics: a run with no metrics path created a metrics file")
            return 1
        if len(lines(coverage)) != 4:
            print("check_metrics: a run with no coverage path modified the coverage file")
            return 1
        if len(lines(metrics)) != 2:
            print("check_metrics: a run with no metrics path modified the metrics file")
            return 1

    print("check_metrics: mutation series (score/statuses/commit) and coverage series (per-class "
          "lines) both written from a real run; append and no-path hold")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
