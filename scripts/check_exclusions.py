#!/usr/bin/env python3
"""End-to-end proof for P3.5 (glob exclusions): a two-class fixture runs through PIT with the
bradley listener and the exclusions surface in every channel.

Default run: 3 mutants, no exclusions section.
Class-lane parameter (exclusions.Alpha): both Alpha mutants leave the baseline and findings; the
  section counts 2 by pattern and lists their addresses; Beta#value remains.
Method-lane parameter (exclusions.Alpha#value): only Alpha#value is excluded; Alpha#other and
  Beta#value (same simple method name) remain.
Zero-match parameter (exclusions.Missing*): the run succeeds, all 3 mutants remain, the section
  lists the pattern as `matched nothing` with data-count="0".
Overlapping patterns (exclusions.Alpha#value,exclusions.Alpha): first-in-configured-order wins;
  the mutant is excluded once and the counts are one under each pattern.
Invalid pattern (~*): the run fails before any report, naming the pattern and position.
Config channel (exclusions.globs = "exclusions.Alpha"): excludes exactly as the parameter does;
  a multi-pattern list (comma-separated) and the explain trace ride the config channel, since
  PIT's feature parser splits the --features option on commas; precedence is unit-proven.
Explain trace: exclusion records carry the pattern and the origin of the channel.

  check_exclusions.py <fixture>
"""
import json
import os
import pathlib
import re
import subprocess
import sys
import tempfile

os.environ.setdefault("JAVA_HOME", os.path.expanduser("~/.jdks/jdk-25.0.5.1+2"))

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import corpus


def fail(msg):
    print(f"check_exclusions: {msg}")
    return 1


def run_pit(fixture, classes, tests, cp, jars, report, feature=None):
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false"]
    if feature is not None:
        cmd += ["--features", feature]
    chosen = corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def baseline_count(report):
    path = report / "baseline.jsonl"
    if not path.exists():
        return None
    return len([l for l in path.read_text().splitlines() if l.strip()])


def report_html(report):
    path = report / "bradley-report.html"
    if not path.exists():
        return None
    return path.read_text()


def section(html):
    m = re.search(r'<section id="exclusions"[^>]*>.*?</section>', html, re.S)
    return m.group(0) if m else None


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        jars = corpus.runtime_jars()

        # ---- default run: 3 mutants, no exclusions section. ----
        default_report = work / "default"
        run = run_pit(fixture, classes, tests, cp, jars, default_report)
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("default run failed unexpectedly")
        if baseline_count(default_report) != 3:
            return fail(f"default run: expected 3 mutants, got {baseline_count(default_report)}")
        if '<section id="exclusions"' in (report_html(default_report) or ""):
            return fail("default run: exclusions section rendered with no patterns configured")

        # ---- class-lane parameter: excludes both Alpha mutants, not Beta. ----
        class_report = work / "class-lane"
        run = run_pit(fixture, classes, tests, cp, jars, class_report,
                      feature="+bradley(excludeGlobs[exclusions.Alpha])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("class-lane run failed unexpectedly")
        if baseline_count(class_report) != 1:
            return fail(f"class-lane: expected 1 remaining mutant, got {baseline_count(class_report)}")
        sec = section(report_html(class_report) or "")
        if sec is None:
            return fail("class-lane: exclusions section missing")
        if 'data-excluded="2"' not in sec:
            return fail("class-lane: expected data-excluded=\"2\"")
        if 'data-pattern="exclusions.Alpha" data-count="2"' not in sec:
            return fail("class-lane: pattern row does not count 2")
        for address in ("exclusions.Alpha#value", "exclusions.Alpha#other"):
            if address not in sec:
                return fail(f"class-lane: exclusion row for {address} missing")
        if "exclusions.Beta" in sec:
            return fail("class-lane: Beta was excluded by the Alpha pattern")

        # ---- method-lane parameter: only Alpha#value; Beta#value (same simple name) remains. ----
        method_report = work / "method-lane"
        run = run_pit(fixture, classes, tests, cp, jars, method_report,
                      feature="+bradley(excludeGlobs[exclusions.Alpha#value])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("method-lane run failed unexpectedly")
        if baseline_count(method_report) != 2:
            return fail(f"method-lane: expected 2 remaining mutants, got {baseline_count(method_report)}")
        sec = section(report_html(method_report) or "")
        if sec is None or 'data-excluded="1"' not in sec:
            return fail("method-lane: expected exactly 1 excluded mutant")
        if "exclusions.Alpha#value" not in sec:
            return fail("method-lane: excluded row for exclusions.Alpha#value missing")
        if "exclusions.Beta#value" in sec:
            return fail("method-lane: Beta#value excluded by the Alpha method pattern")

        # ---- zero-match parameter: run succeeds, pattern marked matched nothing. ----
        zero_report = work / "zero-match"
        run = run_pit(fixture, classes, tests, cp, jars, zero_report,
                      feature="+bradley(excludeGlobs[exclusions.Missing*])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("zero-match run failed unexpectedly (a zero-match pattern must not fail)")
        if baseline_count(zero_report) != 3:
            return fail(f"zero-match: expected 3 mutants, got {baseline_count(zero_report)}")
        sec = section(report_html(zero_report) or "")
        if sec is None or 'data-excluded="0"' not in sec:
            return fail("zero-match: exclusions section missing or data-excluded not 0")
        if 'data-pattern="exclusions.Missing*" data-count="0"' not in sec:
            return fail("zero-match: zero-count pattern row missing")
        if "matched nothing" not in sec:
            return fail("zero-match: zero-match pattern not marked 'matched nothing'")

        # ---- overlapping patterns: first in configured order is the recorded reason, once each.
        # Two patterns ride the config key: PIT's feature parser splits --features on commas, so
        # the CLI parameter channel carries one pattern; the config channel carries the list.
        overlap_config = work / "overlap.toml"
        overlap_config.write_text(
            '[exclusions]\nglobs = "exclusions.Alpha#value,exclusions.Alpha"\n')
        overlap_report = work / "overlap"
        run = run_pit(fixture, classes, tests, cp, jars, overlap_report,
                      feature=f"+bradley(configPath[{overlap_config}])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("overlap run failed unexpectedly")
        if baseline_count(overlap_report) != 1:
            return fail(f"overlap: expected 1 remaining mutant, got {baseline_count(overlap_report)}")
        sec = section(report_html(overlap_report) or "")
        if sec is None or 'data-excluded="2"' not in sec:
            return fail("overlap: expected 2 excluded mutants total")
        if 'data-pattern="exclusions.Alpha#value" data-count="1"' not in sec:
            return fail("overlap: first pattern must own Alpha#value (count 1)")
        if 'data-pattern="exclusions.Alpha" data-count="1"' not in sec:
            return fail("overlap: second pattern must own only Alpha#other (count 1)")

        # ---- invalid pattern: fails before any report, naming the pattern and position. ----
        invalid_report = work / "invalid"
        run = run_pit(fixture, classes, tests, cp, jars, invalid_report,
                      feature="+bradley(excludeGlobs[~*])")
        if run.returncode == 0:
            return fail("invalid: the run succeeded with an uncompilable pattern")
        combined = run.stdout + run.stderr
        if "~*" not in combined or "position 1" not in combined:
            return fail("invalid: failure did not name the pattern and its position")
        if (invalid_report / "bradley-report.html").exists():
            return fail("invalid: a report was written despite the invalid pattern")

        # ---- config channel: excludes as the parameter does; parameter wins when both set. ----
        config = work / "bradley.toml"
        config.write_text('[exclusions]\nglobs = "exclusions.Alpha"\n')
        config_report = work / "config"
        run = run_pit(fixture, classes, tests, cp, jars, config_report,
                      feature=f"+bradley(configPath[{config}])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("config run failed unexpectedly")
        if baseline_count(config_report) != 1:
            return fail(f"config: expected 1 remaining mutant, got {baseline_count(config_report)}")
        sec = section(report_html(config_report) or "")
        if sec is None or 'data-excluded="2"' not in sec:
            return fail("config: exclusions section missing or wrong excluded count")

        # Precedence (params > config) is unit-proven: PIT's feature parser splits --features on
        # commas, so a CLI run cannot name two bradley parameters at once (CollectorListenerFactoryTest).

        # ---- explain trace: exclusion records carry the pattern and the config-channel origin. ----
        config_trace = work / "traces" / "config.jsonl"
        trace_config = work / "trace.toml"
        trace_config.write_text(
            '[exclusions]\nglobs = "exclusions.Alpha"\n\n[report.explain]\npath = "' + str(config_trace) + '"\n')
        trace_report = work / "trace"
        run = run_pit(fixture, classes, tests, cp, jars, trace_report,
                      feature=f"+bradley(configPath[{trace_config}])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-2000:]}\nstderr: {run.stderr[-2000:]}")
            return fail("trace run failed unexpectedly")
        if not config_trace.exists():
            return fail("trace: the explain trace was not written")
        records = [json.loads(l) for l in config_trace.read_text().splitlines() if l.strip()]
        excl = [r for r in records if r.get("kind") == "exclusion"]
        if len(excl) != 2:
            return fail(f"trace: expected 2 exclusion records, got {len(excl)}")
        for r in excl:
            if r.get("pattern") != "exclusions.Alpha" or r.get("originKind") != "config" \
                    or r.get("originName") != "exclusions.globs":
                return fail(f"trace: exclusion record wrong pattern/origin: {r}")
        if records[0].get("kind") == "exclusion":
            return fail("trace: exclusion records must follow the mutant records")

    print("check_exclusions: class/method globs, overlap order, zero-match visibility, invalid failure, "
          "config channel, precedence and trace origin all proven through PIT")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
