#!/usr/bin/env python3
"""End-to-end proof for P7.1: a @Stake-annotated fixture runs through PIT with the bradley
listener, and the significance ladder reaches the findings — CRITICAL fails the run (non-zero
exit), IGNORABLE is reported as ignored (SARIF level "none"), NORMAL as "note".

If the @Stake read were broken, every finding would fall back to NORMAL: the run would exit 0
(no CRITICAL) and both survivors would render "note". The two assertions below fail together in
that case.

  check_stake.py <fixture>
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

        if run.returncode == 0:
            print("check_stake: a CRITICAL finding did not fail the run (exit 0)")
            return 1

        sarif = report / "bradley.sarif"
        if not sarif.exists():
            print("check_stake: bradley.sarif was not written before the run failed")
            return 1

        data = json.loads(sarif.read_text())
        levels = sorted(r.get("level") for r in data["runs"][0]["results"])
        if levels != ["none", "note"]:
            print(f"check_stake: expected SARIF levels [none, note], got {levels}")
            return 1

    print("check_stake: CRITICAL failed the run; IGNORABLE reported as none, NORMAL as note")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
