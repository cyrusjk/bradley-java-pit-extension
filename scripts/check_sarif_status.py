#!/usr/bin/env python3
"""End-to-end proof for P5.2 Amendment 2: a real PIT run (fixture-report, four statuses) writes
bradley.sarif whose results carry the full Bradley status, and the document is schema-valid.

Every baseline.jsonl mutant is matched to its SARIF result through the stable key triple
(h, op, d) in partialFingerprints: a non-KILLED mutant must have exactly one result with
properties["bradley/status"] equal to its status and level matching its significance; a KILLED
mutant must have none. The distinct statuses in the run must be at least four (KILLED, SURVIVED,
TIMED_OUT, NO_COVERAGE).

  check_sarif_status.py <fixture>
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

LEVEL = {"CRITICAL": "error", "IMPORTANT": "warning", "NORMAL": "note", "IGNORABLE": "none"}


def fail(msg):
    print(f"check_sarif_status: {msg}")
    return 1


def run_pit(fixture, classes, tests, cp, report):
    jars = corpus.runtime_jars()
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
    return subprocess.run(cmd, capture_output=True, text=True)


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        report = work / "report"
        run = run_pit(fixture, classes, tests, cp, report)
        if run.returncode != 0:
            print("check_sarif_status: the run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1

        sarif_path = report / "bradley.sarif"
        baseline_path = report / "baseline.jsonl"
        if not sarif_path.exists():
            return fail("bradley.sarif was not written under reportDir")
        if not baseline_path.exists():
            return fail("baseline.jsonl was not written under reportDir")

        baseline = [json.loads(line) for line in baseline_path.read_text().splitlines() if line.strip()]
        mutants = [r for r in baseline if "h" in r]
        statuses = sorted({r["s"] for r in mutants})
        if len(statuses) < 4:
            return fail(f"the fixture run spans {len(statuses)} status(es) {statuses}, expected >= 4")

        doc = json.loads(sarif_path.read_text())
        results = doc["runs"][0]["results"]
        by_key = {}
        for result in results:
            fp = result["partialFingerprints"]
            key = (fp["bradley/methodContentHash"], fp["bradley/operator"],
                   fp["bradley/deltaSignature"])
            by_key.setdefault(key, []).append(result)

        non_killed = [r for r in mutants if r["s"] != "KILLED"]
        if len(results) != len(non_killed):
            return fail(f"SARIF has {len(results)} results, expected one per non-KILLED mutant "
                        f"({len(non_killed)})")

        seen_statuses = set()
        for mutant in mutants:
            key = (mutant["h"], mutant["op"], mutant["d"])
            matched = by_key.get(key, [])
            if mutant["s"] == "KILLED":
                if matched:
                    return fail(f"KILLED mutant {key} has a SARIF result")
                continue
            if len(matched) != 1:
                return fail(f"mutant {key} ({mutant['s']}) has {len(matched)} SARIF results, expected 1")
            result = matched[0]
            got_status = result.get("properties", {}).get("bradley/status")
            if got_status != mutant["s"]:
                return fail(f"mutant {key}: SARIF status {got_status!r} != baseline status "
                            f"{mutant['s']!r}")
            want_level = LEVEL[mutant.get("l", "NORMAL")]
            if result.get("level") != want_level:
                return fail(f"mutant {key}: SARIF level {result.get('level')!r} != {want_level!r} "
                            f"for significance {mutant.get('l', 'NORMAL')}")
            seen_statuses.add(got_status)

        if len(seen_statuses) < 3:
            return fail(f"only {len(seen_statuses)} distinct status(es) in SARIF {sorted(seen_statuses)}")
        # KILLED must be in the run's statuses and absent from SARIF (its own distinguishing form).
        if "KILLED" not in statuses or "KILLED" in seen_statuses:
            return fail(f"KILLED must be spanned by the run and absent from SARIF; got {statuses}")

        schema = subprocess.run(
            [sys.executable, str(corpus.ROOT / "scripts" / "check_sarif.py"), str(sarif_path)],
            capture_output=True, text=True)
        if schema.returncode != 0:
            print(schema.stdout[-2000:])
            print(schema.stderr[-2000:], file=sys.stderr)
            return fail("check_sarif.py rejected the emitted document")

    print("check_sarif_status: run spans statuses " + ", ".join(statuses)
          + "; SARIF preserves " + ", ".join(sorted(seen_statuses))
          + " via properties.bradley/status, omits KILLED, and is schema-valid")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
