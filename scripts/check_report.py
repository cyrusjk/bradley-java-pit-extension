#!/usr/bin/env python3
"""End-to-end proof for P8.1: a fixture annotated with @Survivable and @Domain runs through PIT
with the bradley listener, and the human-facing report (bradley-report.html) is written with the
exclusion-aware totals and the survivable section correct.

Fixture outcome (five mutants): exactValue KILLED (counted), plainValue SURVIVED (counted — the
de-annotated survivor), acknowledgedValue SURVIVED (acknowledged, text, domain payments),
scanWork SCREENING_ZERO KILLED and IncrementsMutator TIMED_OUT (acknowledged under the blanket
@Survivable on scanWorkReturnsTheTotal). So: killed=1, survived=1, acknowledged=3, score=50.0.

  check_report.py <fixture>
"""
import os
import pathlib
import re
import subprocess
import sys
import tempfile

# corpus.py resolves JAVA/JAVAC at import time; make sure a JDK is reachable first (the Gradle
# Exec environment does not necessarily carry JAVA_HOME, and bare javac is not on PATH there).
os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus


def get_attr(tag, name):
    m = re.search(r'\b%s="([^"]*)"' % re.escape(name), tag)
    return m.group(1) if m else None


def group(html, cls, attr, value):
    """The inner HTML of the <section class="cls" attr="value"> group, or None."""
    pattern = (r'<section class="%s" %s="%s">(.*?)</section>'
               % (re.escape(cls), re.escape(attr), re.escape(value)))
    m = re.search(pattern, html, re.S)
    return m.group(1) if m else None


def fail(msg):
    print(f"check_report: {msg}")
    return 1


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

        if run.returncode != 0:
            print("check_report: the run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1

        path = report / "bradley-report.html"
        if not path.exists():
            return fail("bradley-report.html was not written under reportDir")
        html = path.read_text()

        # Totals: one counted kill (exactValue), one counted survivor (plainValue); the three
        # acknowledged results leave both counts; 1 / (1 + 1) = 50.0%.
        m = re.search(r'<section[^>]*\bid="totals"[^>]*>', html)
        if not m:
            return fail('no <section id="totals"> in the report')
        tag = m.group(0)
        expected = {"data-killed": "1", "data-survived": "1",
                    "data-acknowledged": "3", "data-score": "50.0"}
        for name, want in expected.items():
            got = get_attr(tag, name)
            if got != want:
                return fail(f"totals {name}: expected {want}, got {got}")

        # Per-element groups: the two declaring test elements only (the de-annotated survivor
        # plainValueIsTouched must not appear at all).
        for absent in ("plainValueIsTouched", "exactValueIsExact"):
            if absent in html:
                return fail(f"{absent} should not appear in the full survivable report")
        ack_group = group(html, "element", "data-element",
                          "report.ReportFixtureTest#acknowledgedValueIsTouched")
        if ack_group is None:
            return fail("no element group for the acknowledgedValueIsTouched declaration")
        for needle in ('data-status="SURVIVED"', "replaced the entire body with zero",
                       "summary figure stays until the redesign"):
            if needle not in ack_group:
                return fail(f"acknowledgedValueIsTouched group is missing {needle!r}")
        scan_group = group(html, "element", "data-element",
                           "report.ReportFixtureTest#scanWorkReturnsTheTotal")
        if scan_group is None:
            return fail("no element group for the scanWorkReturnsTheTotal declaration")
        for needle in ('data-status="KILLED"', 'data-status="TIMED_OUT"',
                       "Changed increment from 1 to -1", "the scan is bounded by its limit"):
            if needle not in scan_group:
                return fail(f"scanWorkReturnsTheTotal group is missing {needle!r}")

        # Per-domain group: the declaring element carries @Domain("payments").
        domain_group = group(html, "domain", "data-domain", "payments")
        if domain_group is None:
            return fail('no domain group data-domain="payments"')
        if "summary figure stays until the redesign" not in domain_group:
            return fail("the payments domain group does not list its acknowledged result")

    print("check_report: totals exclude acknowledged results; section lists the per-element and "
          "per-domain acknowledged outcomes (kill, survivor, timeout)")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
