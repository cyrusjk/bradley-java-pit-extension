#!/usr/bin/env python3
"""End-to-end proof for P8.1 and P8.3: a fixture annotated with @Survivable and @Domain runs through
PIT with the bradley listener, and the human-facing report (bradley-report.html) is written with the
exclusion-aware totals, the survivable section, and (P8.3) the history bars.

Fixture outcome (five mutants): exactValue KILLED (counted), plainValue SURVIVED (counted — the
de-annotated survivor), acknowledgedValue SURVIVED (acknowledged, text, domain payments),
scanWork SCREENING_ZERO KILLED and IncrementsMutator TIMED_OUT (acknowledged under the blanket
@Survivable on scanWorkReturnsTheTotal). So: killed=1, survived=1, acknowledged=3, score=50.0.

P8.3: the first run wires historyPath and appends its delta (a re-baseline). Between the runs a
synthetic transition record flips one acknowledged mutant's recorded status (the writer reads
prior-run records from the log — the same construction ReportHistoryBarTest uses, but through the
real listener). The second run's report must then carry the bar: one cell per recorded prior run
in log order, plus the current run's cell from the finding. An absent-log run renders no bars.

The first run's findings.jsonl is also checked for the @Survivable attribution fields
(acknowledgement.element, .text, .domains) on acknowledged and unacknowledged records, and (R2) for
each line's derived `remediation:{action,reason}` — a survivor's `write a test` and a killed
mutant's safe default naming the status.

R5 (the three-tab report): the Coverage / Deltas / Trends tabs render in order on every run. The
first run's Coverage tab carries the package→class tree with located source; the Deltas tab
renders its absent-log state; the Trends tab charts the current run. The second run's Deltas tab
counts the log run and the current run's verdict changes. The third run wires a `[trends]`
config: the Trends tab draws the configured threshold lines, and the Deltas tab's coverage
change reads the coverage series the second run recorded.

  check_report.py <fixture>
"""
import json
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


def run_pit(fixture, classes, tests, cp, jars, work, report, history=None, coverage=None,
            config=None, mutators=None):
    cmd = [str(corpus.JAVA), "-cp", os.pathsep.join(jars),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--targetClasses", f"{corpus.package_of(fixture)}.*",
           "--targetTests", f"{corpus.package_of(fixture)}.*Test",
           "--sourceDirs", str(fixture / "src/main/java"),
           "--outputFormats", "bradley", "--timestampedReports", "false"]
    # The bradley feature string is space-separated inside the parens — PIT's --features splits
    # on commas, so a comma between params breaks the parse.
    features = []
    if history is not None:
        features.append(f"historyPath[{history}]")
    if coverage is not None:
        features.append(f"coveragePath[{coverage}]")
    if config is not None:
        features.append(f"configPath[{config}]")
    if features:
        cmd += ["--features", "+bradley(" + " ".join(features) + ")"]
    chosen = mutators if mutators is not None else corpus.mutators(fixture)
    if chosen:
        cmd += ["--mutators", chosen]
    for p in [classes, tests] + [pathlib.Path(x) for x in cp] + [pathlib.Path(j) for j in jars]:
        cmd += ["--classPath", str(p)]
    return subprocess.run(cmd, capture_output=True, text=True)


def records(path):
    if not path.exists():
        return []
    return [json.loads(line) for line in path.read_text().strip().splitlines() if line.strip()]


def cell_statuses(html, marker):
    """The status names of every bar cell in the <li> whose body contains `marker`, in order."""
    li = None
    for m in re.finditer(r'<li class="ack".*?</li>', html, re.S):
        if marker in m.group(0):
            li = m.group(0)
            break
    if li is None:
        return None
    return [m.group(2) for m in re.finditer(r'title="run (\d+): ([A-Z_]+|no-data)"', li)]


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
        history = work / "history.jsonl"
        coverage = work / "coverage.jsonl"

        # ---- P8.1 phase: the first run, no history wired. ----
        run = run_pit(fixture, classes, tests, cp, jars, work, report)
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

        # P8.3#O3: no history wired → no bar cells at all.
        if 'title="run ' in html:
            return fail("P8.3#O3: a run without historyPath rendered bar cells")

        # ---- R5 phase: the three-tab structure on the first run. ----
        cov_i = html.find('id="tab-coverage"')
        del_i = html.find('id="tab-deltas"')
        tre_i = html.find('id="tab-trends"')
        if not (0 <= cov_i < del_i < tre_i):
            return fail("R5: the tabs must render in the order Coverage, Deltas, Trends")
        panel = html[html.find('id="panel-coverage"'):]
        if 'data-package="report"' not in panel:
            return fail("R5: the Coverage tab carries no package for the fixture")
        if "return 42;" not in panel:
            return fail("R5: the Coverage tab does not render the located source")
        if 'data-window="none"' not in html:
            return fail("R5: a run without a delta log must render the Deltas absent state")
        for chart in ('data-chart="score"', 'data-chart="coverage"',
                      'data-chart="verdict-changes"', 'data-chart="domain-survivors"',
                      'data-chart="operator-kill-rate"'):
            if chart not in html:
                return fail(f"R5: the Trends tab is missing {chart}")

        # findings.jsonl carries the @Survivable attribution alongside each mutant: element, text
        # and domains for the acknowledged results, element null / [] for the unacknowledged ones.
        findings = records(report / "findings.jsonl")
        if len(findings) != 5:
            return fail(f"findings.jsonl: expected 5 lines, got {len(findings)}")
        # R2: every findings line carries the derived remediation; a survivor is write a test,
        # and a killed mutant defaults to the safe action with its status named.
        for f in findings:
            rem = f.get("remediation")
            if not isinstance(rem, dict) or set(rem) != {"action", "reason"}:
                return fail(f"findings.jsonl: bad remediation object {rem!r}")
            if not rem["action"] or not rem["reason"]:
                return fail(f"findings.jsonl: empty remediation on {f}")
        if not any(f["remediation"] == {"action": "write a test",
                                        "reason": "taxonomy SURVIVED"} for f in findings):
            return fail("findings.jsonl: no survivor carries the SURVIVED remediation")
        if not any(f["remediation"] == {
                "action": "write a test",
                "reason": "no taxonomy classification for status KILLED: default to the safe action"}
                for f in findings):
            return fail("findings.jsonl: no killed mutant carries the safe default remediation")
        for f in findings:
            a = f.get("acknowledgement")
            if not isinstance(a, dict) or set(a) != {"element", "text", "domains"}:
                return fail(f"findings.jsonl: bad acknowledgement object {a!r}")
        elements = {f["acknowledgement"]["element"] for f in findings}
        want_elements = {"report.ReportFixtureTest#acknowledgedValueIsTouched",
                         "report.ReportFixtureTest#scanWorkReturnsTheTotal", None}
        if elements != want_elements:
            return fail(f"findings.jsonl: acknowledgement elements {elements} != {want_elements}")
        by_element = {f["acknowledgement"]["element"]: f["acknowledgement"] for f in findings}
        ack = by_element["report.ReportFixtureTest#acknowledgedValueIsTouched"]
        if ack["text"] != "summary figure stays until the redesign" or ack["domains"] != ["payments"]:
            return fail(f"findings.jsonl: wrong acknowledgedValue acknowledgement {ack}")
        scan = by_element["report.ReportFixtureTest#scanWorkReturnsTheTotal"]
        if scan["text"] != "the scan is bounded by its limit" or scan["domains"] != []:
            return fail(f"findings.jsonl: wrong scanWork acknowledgement {scan}")
        for f in findings:
            if f["acknowledgement"]["element"] is None and (
                    f["acknowledgement"]["text"] != "" or f["acknowledgement"]["domains"] != []):
                return fail(f"findings.jsonl: unacknowledged record has non-empty payload {f}")

        # ---- P8.3 phase: the second run, with history wired. ----
        # Run 1 with historyPath: appends its delta (a re-baseline — everything is `new`).
        run = run_pit(fixture, classes, tests, cp, jars, work, report, history=history)
        if run.returncode != 0:
            print("check_report: the history run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1
        first = records(history)
        headers = [r for r in first if "run" in r]
        if len(headers) != 1:
            return fail(f"P8.3: expected one header after the first history run, got {len(headers)}")
        config_hash = headers[0]["configHash"]

        # Pick one acknowledged mutant's key from the log (a `new` record) and append a synthetic
        # transition flipping its recorded status, so the second run's bar has a deterministic
        # prior-run history to render. The writer reads prior-run records from the log.
        news = [r for r in first if "new" in r]
        if not news:
            return fail("P8.3: the first history run recorded no `new` mutants")
        target = news[0]
        m = target["new"]["m"]
        flip_to = "SURVIVED" if target["new"]["status"] == "KILLED" else "KILLED"
        transition = {
            "from": target["new"]["status"], "to": flip_to, "m": m,
            "test": None, "l": "NORMAL", "ack": False,
        }
        with open(history, "a") as fh:
            fh.write(json.dumps(transition) + "\n")

        # The R5 config: the Trends thresholds, wired from run 2 on. Every later run keeps the
        # same feature set, so their config hashes match and their deltas diff.
        cfg = work / "bradley.toml"
        cfg.write_text('[trends]\nscore_target = "60"\ncoverage_target = "80"\n')

        # Run 2: the report must carry the bar for the flipped mutant — one cell for the prior
        # run (the flipped status) plus the current run's cell from the finding. Coverage is
        # wired from here on, so the third run's coverage change has a recorded run to read.
        run = run_pit(fixture, classes, tests, cp, jars, work, report, history=history,
                      coverage=coverage, config=cfg)
        if run.returncode != 0:
            print("check_report: the second history run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1
        html2 = (report / "bradley-report.html").read_text()

        # The flipped mutant's key: find its line item by its location and check the bar.
        # The `new` record carries the address (class, method, line) — locate the <li> by line.
        line = m["line"]
        desc = m.get("desc", "")
        # Find the <li> whose loc spans mention this line number.
        li_html = None
        for mm in re.finditer(r'<li class="ack".*?</li>', html2, re.S):
            if f":{line} " in mm.group(0):
                li_html = mm.group(0)
                break
        if li_html is None:
            return fail(f"P8.3: no acknowledged <li> for line {line} in the second report")
        cells = cell_statuses(html2, f":{line} ")
        if cells is None:
            return fail(f"P8.3: could not extract bar cells for line {line}")
        # Expect: one prior-run cell (the flipped status) + the current run's cell.
        if len(cells) < 2:
            return fail(f"P8.3: the bar for line {line} has {len(cells)} cells, expected >= 2 "
                        f"(prior run + current run)")
        if cells[0] != flip_to:
            return fail(f"P8.3: the first bar cell is {cells[0]!r}, expected the flipped prior "
                        f"status {flip_to!r}")
        # The current cell is the last one; it must be a status name (not no-data).
        if cells[-1] == "no-data":
            return fail("P8.3: the current run's cell rendered as no-data")

        # P8.3#O1: the bar's cell order follows the log order — the prior cell comes before the
        # current cell, which the indexing above already asserts (cells[0] is the prior run).

        # R5: run 2's feature set differs from run 1's — the config hash changed, so run 2's
        # delta is a re-baseline: everything reads as new, never as transitions.
        if "data-rebaseline=" not in html2:
            return fail("R5: run 2's re-baseline carries no banner")
        if '<tr data-run="1"' not in html2:
            return fail("R5: the Deltas tab has no row for the log run")
        current_row = re.search(r'<tr data-run="current"[^>]*data-added="(\d+)"', html2)
        if current_row is None or current_row.group(1) != "5":
            return fail("R5: the re-baselined current run does not read as 5 added mutants")

        # ---- R5 phase: the third run — a second synthetic transition appended after the second
        # run's header, so the third run (same feature set, same config hash) diffs against it. ----
        second = records(history)
        target_status = None
        for r in second:
            nm = r.get("new")
            if nm and nm["m"]["h"] == m["h"] and nm["m"]["op"] == m["op"]:
                target_status = nm["status"]
        if target_status is None:
            return fail("R5: the target mutant has no second-run record")
        flip_to_2 = "SURVIVED" if target_status == "KILLED" else "KILLED"
        with open(history, "a") as fh:
            fh.write(json.dumps({"from": target_status, "to": flip_to_2, "m": m,
                                 "test": None, "l": "NORMAL", "ack": False}) + "\n")
        run = run_pit(fixture, classes, tests, cp, jars, work, report, history=history,
                      coverage=coverage, config=cfg)
        if run.returncode != 0:
            print("check_report: the third run failed unexpectedly (non-zero exit)")
            print(f"stdout: {run.stdout[-2000:]}")
            print(f"stderr: {run.stderr[-2000:]}")
            return 1
        html3 = (report / "bradley-report.html").read_text()

        # The Trends tab draws the threshold lines it is configured with.
        if 'data-threshold="trends.score_target" data-value="60.0"' not in html3:
            return fail("R5: the Trends tab does not draw the configured score target")
        if 'data-threshold="trends.coverage_target" data-value="80.0"' not in html3:
            return fail("R5: the Trends tab does not draw the configured coverage target")
        # The third run diffs against the second: the flipped mutant's disagreement with the
        # run's truth is a verdict change of the current run.
        current_row3 = re.search(r'<tr data-run="current" data-verdict-changes="(\d+)"', html3)
        if current_row3 is None or int(current_row3.group(1)) < 1:
            return fail("R5: the current run's verdict-change count is below 1 — the flipped "
                        "mutant disagrees with the run's truth")
        # The Deltas tab's coverage change reads the series the second run recorded.
        if "data-covered-before=" not in html3:
            return fail("R5: the Deltas tab reports no coverage change against the recorded run")

    print("check_report: totals exclude acknowledged results; section lists the per-element and "
          "per-domain acknowledged outcomes (kill, survivor, timeout); P8.3 bars render the "
          "prior-run history in log order plus the current run's cell, and an absent log "
          "renders no bars; R5: the three tabs render in order, the coverage tree carries the "
          "located source, a changed config reads as a re-baseline, the diffs count the window, "
          "and the trends tab draws its configured threshold lines")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))