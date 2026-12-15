#!/usr/bin/env python3
"""End-to-end proof for P8.2 (the config-file surface) and P3.3 (the state/gating settings): a
fixture runs through PIT once with no config (defaults), once with a TOML config that disables both
report sections, disables the SARIF output and redirects the output path, and — for P3.3 — once
with a config that names the state and gating keys.

Default run: bradley-report.html carries both <section id="totals"> and <section id="survivable">,
and bradley.sarif is written under reportDir.
Configured run: all Bradley artifacts land under report.output.path; the report has neither
section; bradley.sarif is absent from both the configured path and the run's reportDir.
State-config run (P3.3): the delta log is appended at history.path, the coverage series at
coverage.path, and coverage.retention prunes the series to the last run across two runs.
Threshold-config run (P3.3): a domain.fail_threshold a domain exceeds fails the run naming it.

  check_config.py <fixture>
"""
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
    print(f"check_config: {msg}")
    return 1


def run_pit(fixture, classes, tests, cp, jars, report, config_path=None):
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false"]
    if config_path is not None:
        cmd += ["--features", f"+bradley(configPath[{config_path}])"]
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
        jars = corpus.runtime_jars()

        # ---- default run: no configPath = shipped defaults. ----
        default_report = work / "default-report"
        run = run_pit(fixture, classes, tests, cp, jars, default_report)
        if run.returncode != 0:
            print("check_config: the default run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1
        default_html = default_report / "bradley-report.html"
        if not default_html.exists():
            return fail("default run: bradley-report.html was not written under reportDir")
        html = default_html.read_text()
        if '<section id="totals"' not in html:
            return fail("default run: totals section is missing (absent config must default on)")
        if '<section id="survivable"' not in html:
            return fail("default run: survivable section is missing")
        if not (default_report / "bradley.sarif").exists():
            return fail("default run: bradley.sarif was not written")

        # ---- configured run: sections off, custom output path, sarif off. ----
        run_report = work / "configured-report-dir"
        custom_out = work / "configured-output"
        config = work / "bradley.toml"
        config.write_text(
            "[report.sections]\n"
            "totals = false\n"
            "survivable = false\n"
            "history_bars = false\n"
            "\n"
            "[report.output]\n"
            f"path = \"{custom_out}\"\n"
            "sarif = false\n"
        )
        run = run_pit(fixture, classes, tests, cp, jars, run_report, config_path=config)
        if run.returncode != 0:
            print("check_config: the configured run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1
        report = custom_out / "bradley-report.html"
        if not report.exists():
            return fail("configured run: bradley-report.html was not written under report.output.path")
        if (run_report / "bradley-report.html").exists():
            return fail("configured run: the report stayed under reportDir, ignoring output.path")
        for artifact in ("baseline.jsonl", "findings.jsonl"):
            if not (custom_out / artifact).exists():
                return fail(f"configured run: {artifact} was not written under output.path")
        if (custom_out / "bradley.sarif").exists() or (run_report / "bradley.sarif").exists():
            return fail("configured run: bradley.sarif was written despite output.sarif = false")
        cfg_html = report.read_text()
        if re.search(r'<section[^>]*\bid="totals"', cfg_html):
            return fail("configured run: totals section rendered despite totals = false")
        if re.search(r'<section[^>]*\bid="survivable"', cfg_html):
            return fail("configured run: survivable section rendered despite survivable = false")
        if 'title="run ' in cfg_html:
            return fail("configured run: history bar cells rendered despite history_bars = false")

        # ---- state-config run (P3.3): history/metrics/coverage paths + retention flow through from
        # config. Two runs: coverage.retention and metrics.retention prune their series to the last
        # run (one line each). The
        # state paths sit directly under work, whose parent exists (the listener appends to an
        # existing directory, as the parameter path does). ----
        state_history = work / "state-history.jsonl"
        state_metrics = work / "state-metrics.jsonl"
        state_coverage = work / "state-coverage.jsonl"
        state_config = work / "state.toml"
        state_config.write_text(
            "[history]\n"
            f'path = "{state_history}"\n'
            "\n"
            "[metrics]\n"
            f'path = "{state_metrics}"\n'
            'retention = "1"\n'
            "\n"
            "[coverage]\n"
            f'path = "{state_coverage}"\n'
            'retention = "1"\n'
        )
        for _ in range(2):
            run = run_pit(fixture, classes, tests, cp, jars, work / "state-report",
                          config_path=state_config)
            if run.returncode != 0:
                print("check_config: the state-config run failed unexpectedly (non-zero exit)")
                print(f"stdout: {run.stdout[-2000:]}")
                print(f"stderr: {run.stderr[-2000:]}")
                return 1
        if not state_history.exists():
            return fail("state-config run: no delta log was written at history.path")
        if not [l for l in state_history.read_text().splitlines() if '"run"' in l]:
            return fail("state-config run: the delta log at history.path carries no run header")
        if not state_coverage.exists():
            return fail("state-config run: no coverage series was written at coverage.path")
        coverage_lines = [l for l in state_coverage.read_text().splitlines() if l.strip()]
        if len(coverage_lines) != 1:
            return fail(f"state-config run: coverage.retention = 1 should prune the series to one "
                        f"line, got {len(coverage_lines)}")
        if not state_metrics.exists():
            return fail("state-config run: no mutation series was written at metrics.path")
        metrics_lines = [l for l in state_metrics.read_text().splitlines() if l.strip()]
        if len(metrics_lines) != 1:
            return fail(f"state-config run: metrics.retention = 1 should prune the series to one "
                        f"line, got {len(metrics_lines)}")

        # ---- threshold-config run (P3.3): domain.fail_threshold gates the run from config. The
        # fixture's payments domain carries a survivor, so payments=0 exceeds it and fails the run. ----
        threshold_config = work / "threshold.toml"
        threshold_config.write_text('[domain]\nfail_threshold = "payments=0"\n')
        run = run_pit(fixture, classes, tests, cp, jars, work / "threshold-report",
                      config_path=threshold_config)
        if run.returncode == 0:
            return fail("threshold-config run: payments=0 did not fail the run")
        if "payments" not in run.stdout + run.stderr:
            return fail("threshold-config run: the failure does not name the domain 'payments'")

    print("check_config: default run renders both sections and sarif; configured run moves the "
          "artifacts to output.path and omits the disabled sections and sarif; the state-config "
          "run writes the delta log, mutation series and coverage series at the configured paths, "
          "prunes the series to the retention, and the threshold-config run fails on the domain "
          "threshold")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
