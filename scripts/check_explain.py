#!/usr/bin/env python3
"""End-to-end proof for P3.2 (the explain surface): a fixture runs through PIT with and without
explain parameters and config, proving the switches reach the listener through the bradley feature
and the effective policy with origins is emitted.

Default run: the console carries the policy block with default origins; no trace is configured.
Parameter run: the trace lands at explainPath with parameter origins; one mutant record per
finding; the @Survivable and @Domain records name their annotation; every mutant record carries
the R2 remediation:{action,reason}, equal to the matching findings.jsonl line's remediation.
Config run: console=false suppresses the block; the config-named trace is still written, with
config origins.
Disable run: a pre-existing trace file is left byte-identical, and the console says disabled.

The params > config precedence chain is proven at unit level (ExplainPolicyTest): the PIT CLI
carries one setting per feature (the first --features occurrence wins, and the CLI splits the
option on commas), so a run combining a config and an explain parameter is not expressible
end to end — each channel is proven here, the chain in the unit tests.

  check_explain.py <fixture>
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


def fail(msg):
    print(f"check_explain: {msg}")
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


def require_run(run, label):
    if run.returncode != 0:
        print(f"check_explain: the {label} run failed unexpectedly (non-zero exit)")
        print(f"stdout: {run.stdout[-2000:]}")
        print(f"stderr: {run.stderr[-2000:]}")
        return False
    return True


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        jars = corpus.runtime_jars()

        # ---- default run: no parameters, no config. ----
        default_report = work / "default-report"
        run = run_pit(fixture, classes, tests, cp, jars, default_report)
        if not require_run(run, "default"):
            return 1
        out = run.stdout
        if "bradley explain — effective policy" not in out:
            return fail("default run: the console carries no policy block (console is on by default)")
        for line in ("  explain.console = true (default)",
                     "  explain.path = <unset> (default)",
                     "  explain.disabled = false (default)",
                     "  report.sections.totals = true (default)",
                     "  report.output.sarif = true (default)",
                     "bradley explain — trace: not configured"):
            if line not in out:
                return fail(f"default run: console block is missing {line!r}")
        if " (config " in out or " (parameter " in out:
            return fail("default run: a non-default origin appears with no parameters and no config")

        # ---- parameter run: explainPath writes the trace there, with parameter origins. ----
        param_trace = work / "traces" / "param-run.jsonl"
        param_report = work / "param-report"
        run = run_pit(fixture, classes, tests, cp, jars, param_report,
                      feature=f"+bradley(explainPath[{param_trace}])")
        if not require_run(run, "parameter"):
            return 1
        if f"  explain.path = {param_trace} (parameter explainPath)" not in run.stdout:
            return fail("parameter run: the console does not name the parameter origin for the path")
        if not param_trace.exists():
            return fail("parameter run: no trace file at explainPath")
        trace_lines = param_trace.read_text().splitlines()
        findings_lines = (param_report / "findings.jsonl").read_text().splitlines()
        policy = trace_lines[0]
        if not policy.startswith('{"kind":"policy",'):
            return fail("parameter run: the trace does not lead with the policy record")
        if '"precedence":"params > config > default; config > annotation > default"' not in policy:
            return fail("parameter run: the policy record names neither precedence chain")
        if '"key":"explain.path","value":"' not in policy:
            return fail("parameter run: the policy record has no explain.path rule")
        if '"originKind":"parameter","originName":"explainPath"' not in policy:
            return fail("parameter run: the explain.path origin is not the parameter")
        mutant_records = [l for l in trace_lines[1:] if l.startswith('{"kind":"mutant",')]
        if len(mutant_records) != len(findings_lines):
            return fail(f"parameter run: {len(mutant_records)} mutant records for "
                        f"{len(findings_lines)} findings")
        if not any('"originName":"@Survivable"' in l and "#acknowledgedValueIsTouched" in l
                   for l in mutant_records):
            return fail("parameter run: no record names the @Survivable declaring element")
        if not any('"originName":"@Domain"' in l for l in mutant_records):
            return fail("parameter run: no record names the @Domain annotation")
        if not any('"killingTest":null' in l for l in mutant_records):
            return fail("parameter run: no survivor record carries a null killing test")
        findings_by_key = {}
        for line in findings_lines:
            f = json.loads(line)
            findings_by_key[(f["h"], f["op"], f["d"])] = f
        for line in mutant_records:
            r = json.loads(line)
            key = (r["h"], r["op"], r["d"])
            f = findings_by_key.get(key)
            if f is None:
                return fail(f"parameter run: trace record {key} has no matching finding")
            if set(r.get("remediation") or {}) != {"action", "reason"}:
                return fail(f"parameter run: trace record {key} has no remediation object")
            if r["remediation"] != f.get("remediation"):
                return fail(f"parameter run: trace remediation {r['remediation']!r} disagrees "
                            f"with findings for {key}: {f.get('remediation')!r}")
            if not r["remediation"]["action"] or not r["remediation"]["reason"]:
                return fail(f"parameter run: empty remediation on trace record {key}")

        # ---- config run: console=false suppresses the block; the trace is still written. ----
        cfg_trace = work / "traces" / "config-run.jsonl"
        cfg_report = work / "config-report"
        config = work / "bradley.toml"
        config.write_text("[report.explain]\n"
                          f'path = "{cfg_trace}"\n'
                          "console = false\n")
        run = run_pit(fixture, classes, tests, cp, jars, cfg_report,
                      feature=f"+bradley(configPath[{config}])")
        if not require_run(run, "config"):
            return 1
        if "bradley explain" in run.stdout:
            return fail("config run: the policy block printed despite console=false")
        if not cfg_trace.exists():
            return fail("config run: the config-named trace was not written")
        if '"originKind":"config","originName":"report.explain.path"' \
                not in cfg_trace.read_text().splitlines()[0]:
            return fail("config run: the policy record does not name the config origin")
        if '"originKind":"config","originName":"report.explain.console"' \
                not in cfg_trace.read_text().splitlines()[0]:
            return fail("config run: the console rule does not name the config origin")

        # ---- disable run: a pre-existing trace file is left byte-identical. ----
        disabled_trace = work / "traces" / "disabled-run.jsonl"
        disabled_trace.parent.mkdir(parents=True, exist_ok=True)
        disabled_trace.write_text("previous trace, untouched\n")
        disabled_report = work / "disabled-report"
        disabled_config = work / "disabled.toml"
        disabled_config.write_text("[report.explain]\n"
                                   f'path = "{disabled_trace}"\n'
                                   "disabled = true\n")
        run = run_pit(fixture, classes, tests, cp, jars, disabled_report,
                      feature=f"+bradley(configPath[{disabled_config}])")
        if not require_run(run, "disable"):
            return 1
        if disabled_trace.read_text() != "previous trace, untouched\n":
            return fail("disable run: the pre-existing trace file was rewritten")
        if f"bradley explain — trace: {disabled_trace} (disabled)" not in run.stdout:
            return fail("disable run: the console does not report the disabled trace")

    print("check_explain: the default run prints the policy block with default origins; the "
          "parameter and config runs emit the trace with parameter/config origins, one mutant "
          "record per finding carrying the remediation matching findings.jsonl, and the disable "
          "key leaves a previous trace untouched")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))