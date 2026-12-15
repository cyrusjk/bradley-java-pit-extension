#!/usr/bin/env python3
"""End-to-end proof for P8.5 (env-specific run profiles): a fixture runs through PIT with
-Dbradley.profiles pointing at a profiles file, and a profile is selected through PIT's own
--mutators flag.

Selecting a profile applies its mutation list (including P8.4 set names, O1/O4) and its report
configuration — output directory, artifact filenames, section switches, sarif (O2/O11). An unknown
profile fails with PIT's unknown-mutator error (O3). A profile overlays configPath keys it names
and leaves the others (O5); a feature parameter wins over the profile (O6). Two selected profiles
fail loudly naming both (O7). An unused or absent property leaves the run untouched (O8). A
missing, blank or malformed profiles file (O9), an unknown member (O4) and a colliding profile
name (O10) each fail before mutation work naming the path, line, profile/member or name.

  check_profiles.py <fixture>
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

ENUMERATED = "bradley.SCREENING_ZERO,INCREMENTS"


def fail(msg):
    print(f"check_profiles: {msg}")
    return 1


def run_pit(fixture, classes, tests, cp, jars, report, mutators,
            profiles=None, sets=None, features=None):
    cmd = [str(corpus.JAVA)]
    if sets is not None:
        cmd += [f"-Dbradley.mutatorSets={sets}"]
    if profiles is not None:
        cmd += [f"-Dbradley.profiles={profiles}"]
    cmd += ["-cp", os.pathsep.join(jars),
            "org.pitest.mutationtest.commandline.MutationCoverageReport",
            "--reportDir", str(report),
            "--targetClasses", f"{corpus.package_of(fixture)}.*",
            "--targetTests", f"{corpus.package_of(fixture)}.*Test",
            "--sourceDirs", str(fixture / "src/main/java"),
            "--outputFormats", "bradley", "--timestampedReports", "false",
            "--mutators", mutators]
    if features:
        cmd += ["--features", features]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def findings_of(path):
    path = pathlib.Path(path)
    if not path.exists():
        return None
    return sorted(l for l in path.read_text().splitlines() if l.strip())


def expect_ok(label, run):
    if run.returncode != 0:
        print(f"check_profiles: {label} failed unexpectedly (non-zero exit)")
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

        # ---- Reference: enumerated mutators, no properties. ----
        ref_report = work / "ref-report"
        run = run_pit(fixture, classes, tests, cp, jars, ref_report, ENUMERATED)
        if not expect_ok("the enumerated reference run", run):
            return 1
        enumerated = findings_of(ref_report / "findings.jsonl")
        if not enumerated:
            return fail("the enumerated reference run recorded no findings")

        # ---- Profiles file + P8.4 sets file. ----
        sets_file = work / "sets.toml"
        sets_file.write_text('[sets]\nFAST = "bradley.SCREENING_ZERO,INCREMENTS"\n')
        out = work / "ci-out"
        profiles = work / "profiles.toml"
        profiles.write_text(
            "[profiles.ci]\n"
            'mutators = "FAST"\n'
            f'report.output.path = "{out}"\n'
            'report.output.report_file = "ci-report.html"\n'
            'report.output.baseline_file = "ci-baseline.jsonl"\n'
            'report.output.findings_file = "ci-findings.jsonl"\n'
            "report.sections.totals = false\n"
            "report.output.sarif = false\n"
            "\n"
            "[profiles.other]\n"
            'mutators = "bradley.SCREENING_ZERO"\n'
        )

        # ---- O1/O2/O4/O11: profile ci applies set composition + full report config. ----
        ci_report = work / "ci-report"
        run = run_pit(fixture, classes, tests, cp, jars, ci_report, "ci",
                      profiles=profiles, sets=sets_file)
        if not expect_ok("the profile-selected run", run):
            return 1
        if findings_of(out / "ci-findings.jsonl") != enumerated:
            return fail("O1/O4: profile ci does not record the enumerated set expansion")
        for name in ("ci-report.html", "ci-baseline.jsonl", "ci-findings.jsonl"):
            if not (out / name).exists():
                return fail(f"O11: profile filename {name} was not written under output.path")
        for name in ("bradley-report.html", "baseline.jsonl", "findings.jsonl", "bradley.sarif"):
            if (out / name).exists():
                return fail(f"O11: default artifact {name} exists despite the profile filenames")
        if (ci_report / "ci-report.html").exists():
            return fail("O2: the report stayed under reportDir, ignoring the profile output path")
        html = (out / "ci-report.html").read_text()
        if re.search(r'<section[^>]*\bid="totals"', html):
            return fail("O2: totals section rendered despite the profile disabling it")
        if '<section id="survivable"' not in html:
            return fail("O2: the profile's section switch reset an unnamed section")

        # ---- O3: an unknown profile fails with PIT's unknown-mutator error. ----
        run = run_pit(fixture, classes, tests, cp, jars, work / "unknown-report", "NOPE_PROFILE",
                      profiles=profiles)
        if run.returncode == 0:
            return fail("O3: the unknown profile did not fail the run")
        if "NOPE_PROFILE" not in run.stdout + run.stderr or "unknown" not in run.stdout + run.stderr:
            return fail("O3: the failure does not name the unknown profile")

        # ---- O5: profile overlays configPath keys only; unnamed keys stay. ----
        base_out = work / "base-out"
        base_config = work / "base.toml"
        base_config.write_text(
            "[report.sections]\n"
            "survivable = false\n"
            "\n"
            "[report.output]\n"
            f'path = "{base_out}"\n'
        )
        merge_profile = work / "merge.toml"
        merge_profile.write_text(
            "[profiles.merge]\n"
            'mutators = "bradley.SCREENING_ZERO"\n'
            "report.output.sarif = false\n"
        )
        run = run_pit(fixture, classes, tests, cp, jars, work / "merge-base-report",
                      "bradley.SCREENING_ZERO",
                      features=f"+bradley(configPath[{base_config}])")
        if not expect_ok("the configPath-only run", run):
            return 1
        if not (base_out / "bradley.sarif").exists():
            return fail("O5: configPath-only run did not write sarif")
        merge_out = work / "merge-out"
        base_config.write_text(
            "[report.sections]\n"
            "survivable = false\n"
            "\n"
            "[report.output]\n"
            f'path = "{merge_out}"\n'
        )
        run = run_pit(fixture, classes, tests, cp, jars, work / "merge-report",
                      "merge", profiles=merge_profile,
                      features=f"+bradley(configPath[{base_config}])")
        if not expect_ok("the profile-over-configPath run", run):
            return 1
        if (merge_out / "bradley.sarif").exists():
            return fail("O5: the profile did not override report.output.sarif")
        merge_html = (merge_out / "bradley-report.html").read_text()
        if re.search(r'<section[^>]*\bid="survivable"', merge_html):
            return fail("O5: the profile reset the configPath survivable=false key")
        if '<section id="totals"' not in merge_html:
            return fail("O5: the profile reset the configPath totals default")

        # ---- O6: a feature parameter wins over the profile. ----
        profile_history = work / "profile-history.jsonl"
        param_history = work / "param-history.jsonl"
        hist_profile = work / "hist.toml"
        hist_profile.write_text(
            "[profiles.hist]\n"
            'mutators = "bradley.SCREENING_ZERO"\n'
            f'history.path = "{profile_history}"\n'
        )
        run = run_pit(fixture, classes, tests, cp, jars, work / "hist-report",
                      "hist", profiles=hist_profile,
                      features=f"+bradley(historyPath[{param_history}])")
        if not expect_ok("the profile-plus-parameter run", run):
            return 1
        if not param_history.exists() or '"run"' not in param_history.read_text():
            return fail("O6: the delta log was not written at the historyPath parameter")
        if profile_history.exists():
            return fail("O6: the profile's history.path won over the historyPath parameter")

        # ---- O7: two selected profiles fail loudly naming both, no artifacts. ----
        two_report = work / "two-report"
        run = run_pit(fixture, classes, tests, cp, jars, two_report, "ci,other",
                      profiles=profiles, sets=sets_file)
        if run.returncode == 0:
            return fail("O7: two selected profiles did not fail the run")
        out_text = run.stdout + run.stderr
        if "ci" not in out_text or "other" not in out_text:
            return fail("O7: the failure does not name both profiles")
        if (two_report / "bradley-report.html").exists():
            return fail("O7: an artifact was written despite the two-profile failure")

        # ---- O8: unused profile property leaves the run untouched. ----
        plain_report = work / "plain-report"
        run = run_pit(fixture, classes, tests, cp, jars, plain_report, "bradley.SCREENING_ZERO")
        if not expect_ok("the plain reference run", run):
            return 1
        unused_report = work / "unused-report"
        run = run_pit(fixture, classes, tests, cp, jars, unused_report,
                      "bradley.SCREENING_ZERO", profiles=profiles)
        if not expect_ok("the unused-property run", run):
            return 1
        if findings_of(unused_report / "findings.jsonl") != findings_of(
                plain_report / "findings.jsonl"):
            return fail("O8: an unused profiles property moved the run's findings")
        if sorted(p.name for p in unused_report.iterdir()) != sorted(
                p.name for p in plain_report.iterdir()):
            return fail("O8: an unused profiles property moved the run's artifacts")

        # ---- O9: missing, blank and malformed files fail loudly. ----
        run = run_pit(fixture, classes, tests, cp, jars, work / "missing-report",
                      "bradley.SCREENING_ZERO", profiles=work / "absent-profiles.toml")
        if run.returncode == 0 or "absent-profiles.toml" not in run.stdout + run.stderr:
            return fail("O9: a missing profiles file did not fail naming the path")
        run = run_pit(fixture, classes, tests, cp, jars, work / "blank-report",
                      "bradley.SCREENING_ZERO", profiles="")
        if run.returncode == 0 or "bradley.profiles" not in run.stdout + run.stderr:
            return fail("O9: a blank profiles property did not fail naming the property")
        malformed = work / "malformed-profiles.toml"
        malformed.write_text("[other]\nci = \"MATH\"\n")
        run = run_pit(fixture, classes, tests, cp, jars, work / "malformed-report",
                      "bradley.SCREENING_ZERO", profiles=malformed)
        if run.returncode == 0:
            return fail("O9: a malformed profiles file did not fail the run")
        if "line 1" not in run.stdout + run.stderr or "other" not in run.stdout + run.stderr:
            return fail("O9: the malformed-file failure does not name the line and table")

        # ---- O4: an unknown member and a cycle fail naming profile/member/cycle. ----
        bad_member = work / "bad-member.toml"
        bad_member.write_text("[profiles.bad]\nmutators = \"MATH,NOPE_MEMBER\"\n")
        run = run_pit(fixture, classes, tests, cp, jars, work / "member-report",
                      "bad", profiles=bad_member)
        if run.returncode == 0:
            return fail("O4: the unknown profile member did not fail the run")
        if "bad" not in run.stdout + run.stderr or "NOPE_MEMBER" not in run.stdout + run.stderr:
            return fail("O4: the failure does not name the profile and the unknown member")
        cyclic = work / "cyclic.toml"
        cyclic.write_text("[profiles.ca]\nmutators = \"cb\"\n"
                          "[profiles.cb]\nmutators = \"ca\"\n")
        run = run_pit(fixture, classes, tests, cp, jars, work / "cycle-report",
                      "ca", profiles=cyclic)
        if run.returncode == 0 or "cycle" not in run.stdout + run.stderr:
            return fail("O4: the profile cycle did not fail loudly naming the cycle")

        # ---- O10: a profile name colliding with a registered mutator fails naming it. ----
        colliding = work / "colliding.toml"
        colliding.write_text("[profiles.INCREMENTS]\nmutators = \"MATH\"\n")
        run = run_pit(fixture, classes, tests, cp, jars, work / "collision-report",
                      "bradley.SCREENING_ZERO", profiles=colliding)
        if run.returncode == 0 or "INCREMENTS" not in run.stdout + run.stderr:
            return fail("O10: a colliding profile name did not fail naming the name")

    print("check_profiles: selecting a profile applies its set-expanded mutations and report "
          "config; filenames and output path flow through; a profile overlays configPath but "
          "loses to a feature parameter; an unknown profile, two profiles, a missing/blank/"
          "malformed file, an unknown member, a cycle and a colliding name each fail loudly; an "
          "unused property leaves the run untouched")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
