#!/usr/bin/env python3
"""End-to-end proof for P7.3: a @Domain-annotated fixture runs through PIT with the bradley
listener, and the domain grouping reaches the per-domain fail threshold end-to-end — a domain
exceeding its threshold fails the run (naming the domain), a domain at its threshold passes, and
no threshold means no gating.

The labels themselves are proven by the unit tests (DomainResolverTest); this gate proves the
grouping fact reaches the threshold gate through a real PIT run.

  check_domain.py <fixture>
"""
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


def run_pit(fixture, classes, tests, cp, work, threshold=None):
    """Runs PIT once with the bradley listener; returns the subprocess."""
    jars = corpus.runtime_jars()
    report = work / "report"
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false"]
    if threshold is not None:
        cmd += ["--features", f"+bradley(domainFailThreshold[{threshold}])"]
    chosen = corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)

        # No threshold: the run is unaffected by any survivor count (P7.3 O9).
        run_no_threshold = run_pit(fixture, classes, tests, cp, work)
        if run_no_threshold.returncode != 0:
            print("check_domain: the run failed unexpectedly with no threshold (non-zero exit)")
            print(f"stdout: {run_no_threshold.stdout[-2000:]}")
            print(f"stderr: {run_no_threshold.stderr[-2000:]}")
            return 1

        # A domain at its threshold: the run passes (P7.3 O8 — threshold is not exceeded).
        # The fixture has 1 payments survivor, 1 critical survivor, 1 service survivor (package),
        # 1 ungrouped. A threshold of payments=1 should pass (1 is not > 1).
        run_at_threshold = run_pit(fixture, classes, tests, cp, work, threshold="payments=1")
        if run_at_threshold.returncode != 0:
            print("check_domain: a domain at its threshold failed the run (should pass)")
            print(f"stdout: {run_at_threshold.stdout[-2000:]}")
            print(f"stderr: {run_at_threshold.stderr[-2000:]}")
            return 1

        # A domain over its threshold: the run fails, naming the domain (P7.3 O7).
        # payments=0 means 1 survivor > 0 threshold → fail.
        run_over_threshold = run_pit(fixture, classes, tests, cp, work, threshold="payments=0")
        if run_over_threshold.returncode == 0:
            print("check_domain: a domain over its threshold did not fail the run")
            return 1
        combined = run_over_threshold.stdout + run_over_threshold.stderr
        if "payments" not in combined:
            print("check_domain: the failure does not name the domain 'payments'")
            print(f"stdout: {run_over_threshold.stdout[-2000:]}")
            print(f"stderr: {run_over_threshold.stderr[-2000:]}")
            return 1

    print("check_domain: domain grouping reaches the per-domain threshold end-to-end")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))