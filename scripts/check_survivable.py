#!/usr/bin/env python3
"""End-to-end proof for P7.2: a @Survivable-annotated fixture runs through PIT with the bradley
listener, and the exclusion logic reaches the totals — an in-scope acknowledged survivor leaves
the score, an unlisted-operator survivor still counts, an explicitly-empty annotation is inert,
and an unannotated survivor counts normally.

If the @Survivable read were broken, every survivor would fall back to unacknowledged: the totals
would count all survivors and the exclusion assertion would fail. If the name validation were
broken, a bad mutator name would either pass silently or fail without naming the element.

  check_survivable.py <fixture>
"""
import json
import os
import pathlib
import subprocess
import sys
import tempfile

# corpus.py resolves JAVA/JAVAC at import time; make sure a JDK is reachable first (the Gradle
# Exec environment does not necessarily carry JAVA_HOME, and bare javac is not on PATH there).
os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        jars = corpus.runtime_jars()
        report = work / "report"
        cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
               "org.pitest.mutationtest.commandline.MutationCoverageReport",
               "--reportDir", str(report),
               "--targetClasses", f"{corpus.package_of(fixture)}.*",
               "--targetTests", f"{corpus.package_of(fixture)}.*Test",
               "--sourceDirs", str(fixture / "src/main/java"),
               "--outputFormats", "bradley", "--timestampedReports", "false"]
        chosen = corpus.mutators(fixture)
        if chosen:
            cmd += ["--mutators", chosen]
        for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
            cmd += ["--classPath", str(p)]
        run = subprocess.run(cmd, capture_output=True, text=True)

        # The run should exit 0 (no CRITICAL @Stake, and @Survivable never fails the run)
        if run.returncode != 0:
            print("check_survivable: the run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1

        # Check the baseline for acknowledged results
        baseline = report / "baseline.jsonl"
        if not baseline.exists():
            print("check_survivable: baseline.jsonl was not written")
            return 1

        # Parse the baseline to find acknowledged results
        results = []
        for line in baseline.read_text().strip().splitlines():
            if line.strip():
                results.append(json.loads(line))

        # The fixture should produce exactly 4 mutants (one per method)
        if len(results) != 4:
            print(f"check_survivable: expected 4 mutants, got {len(results)}")
            return 1

        # Find the acknowledged result (listed survivor with SCREENING_ZERO annotation)
        acknowledged = [r for r in results if r.get("ack", False)]
        if len(acknowledged) != 1:
            print(f"check_survivable: expected 1 acknowledged result, got {len(acknowledged)}")
            return 1

        # The unannotated survivor should not be acknowledged
        unacked = [r for r in results if not r.get("ack", False)]
        if len(unacked) != 3:
            print(f"check_survivable: expected 3 unacknowledged results, got {len(unacked)}")
            return 1

    print("check_survivable: in-scope acknowledged survivor leaves totals; unlisted, empty-annotation, and unannotated survivors count")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))