#!/usr/bin/env python3
"""End-to-end proof for P8.6 (the access-path model): a fixture carrying one class per DESIGN §5
type role runs through PIT with the bradley listener and the access-path model on.

Fixture: 7 types × (FIELD_WRITES on the setter, SCREENING_ZERO on the body method) = 14 mutants
(PlainService carries a second screening method whose survivor is the test-gap case).

The report's taxonomy section: 6 suppressed, 1 relocated, 7 unfalsifiable survivors, 1 dead
survivor (Opaque's field nothing reads), 1 survived (test gap), 0 ineffective; one row per type
role with its mutant and suppression counts.

The explain trace: every mutant record carries its accessPath facts (typeRole, typeRoleReason,
operatorRole, policy, reason, relocationTarget, stateRead) and the derived classification —
config holder / framework bean / entity / generated / wiring field writes suppressed or relocated
(UNFALSIFIABLE), the unclassified type mutating by default with the unclassifiable reason recorded
and its unread survivor classified DEAD, a plain-service survivor classified SURVIVED, and a
non-survivor carrying classification null.

R2 (per-status remediation): every findings.jsonl line carries `remediation:{action,reason}` derived
from the classification (DEAD `delete the code`, SURVIVED `write a test`, UNFALSIFIABLE action for the
suppressed/relocated survivors, the safe default naming the status for a killed mutant); each
non-killed SARIF result's properties carry the same `bradley/reviewerAction` and
`bradley/remediationReason`; the Coverage tab renders one action span per finding.

  check_accesspath.py <fixture>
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

FIELD_WRITES = "bradley.FIELD_WRITES"
SCREENING = "bradley.SCREENING_ZERO"


def fail(msg):
    print(f"check_accesspath: {msg}")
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


def report_html(report):
    path = report / "bradley-report.html"
    return path.read_text() if path.exists() else None


def taxonomy_section(html):
    m = re.search(r'<section id="taxonomy"[^>]*>.*?</section>', html, re.S)
    return m.group(0) if m else None


def trace_records(trace):
    return [json.loads(line) for line in trace.read_text().splitlines() if line.strip()]


def mutant_for(records, file_name, description=None, op=None, status=None):
    for r in records:
        if r.get("kind") != "mutant" or r.get("file") != file_name:
            continue
        if description is not None and r.get("desc") != description:
            continue
        if op is not None and r.get("op") != op:
            continue
        if status is not None and r.get("status") != status:
            continue
        return r
    return None


def expect_access_path(r, label, checks):
    if r is None:
        return f"{label}: no mutant record found"
    ap = r.get("accessPath")
    if ap is None:
        return f"{label}: record carries no accessPath"
    for key, want in checks.items():
        got = r.get("classification") if key == "classification" else ap.get(key)
        if got != want:
            return f"{label}: {key} is {got!r}, expected {want!r}"
    return None


def main(argv):
    if len(argv) != 2:
        print(__doc__)
        return 2
    fixture = corpus.ROOT / "corpus" / argv[1]

    with tempfile.TemporaryDirectory() as tmp:
        work = pathlib.Path(tmp)
        classes, tests, cp = corpus.compile_fixture(fixture, work)
        jars = corpus.runtime_jars()

        trace = work / "traces" / "accesspath.jsonl"
        config = work / "bradley.toml"
        config.write_text(
            '[report.explain]\nconsole = false\npath = "' + str(trace) + '"\n')
        report = work / "report"
        run = run_pit(fixture, classes, tests, cp, jars, report,
                      feature=f"+bradley(configPath[{config}])")
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-3000:]}\nstderr: {run.stderr[-3000:]}")
            return fail("the run failed unexpectedly")

        # ---- 14 mutants, the pre-matrix findings/baseline counts unchanged. ----
        findings = [l for l in (report / "findings.jsonl").read_text().splitlines() if l.strip()]
        if len(findings) != 14:
            return fail(f"expected 14 findings, got {len(findings)}")
        baseline = [l for l in (report / "baseline.jsonl").read_text().splitlines() if l.strip()]
        if len(baseline) != 14:
            return fail(f"expected 14 baseline entries, got {len(baseline)}")

        # ---- R2: every findings line carries the derived remediation (action + reason). ----
        finding_records = [json.loads(line) for line in findings]
        by_key = {(f["h"], f["op"], f["d"]): f for f in finding_records}
        for f in finding_records:
            rem = f.get("remediation")
            if not isinstance(rem, dict) or set(rem) != {"action", "reason"}:
                return fail(f"findings.jsonl: bad remediation object {rem!r}")
            if not rem["action"] or not rem["reason"]:
                return fail(f"findings.jsonl: empty remediation on {f['h']} {f['op']}")

        # ---- report taxonomy section: classifications and suppression counts. ----
        html = report_html(report)
        sec = taxonomy_section(html or "")
        if sec is None:
            return fail("the report carries no taxonomy section")
        for attr, want in (("data-survived", "1"), ("data-unfalsifiable", "7"),
                           ("data-ineffective", "0"), ("data-dead", "1"),
                           ("data-suppressed", "6"), ("data-relocated", "1")):
            if f'{attr}="{want}"' not in sec:
                return fail(f"taxonomy section: {attr} is not {want}")
        for classification in ("SURVIVED", "UNFALSIFIABLE", "INEFFECTIVE", "DEAD"):
            if f'data-classification="{classification}"' not in sec:
                return fail(f"taxonomy section: no {classification} row")
        role_rows = {
            "plain service": ('3', '0', '0'),
            "framework bean": ('2', '1', '0'),
            "config holder": ('2', '1', '0'),
            "entity / DTO / serialised record": ('2', '1', '0'),
            "generated": ('2', '1', '1'),
            "test double / wiring": ('2', '2', '0'),
            "unclassified": ('1', '0', '0'),
        }
        for role, (count, suppressed, relocated) in role_rows.items():
            row = f'data-type-role="{role}" data-count="{count}" data-suppressed="{suppressed}" data-relocated="{relocated}"'
            if row not in sec:
                return fail(f"taxonomy section: expected row {row!r}")

        # ---- explain trace: every mutant carries its access path + classification. ----
        if not trace.exists():
            return fail("the explain trace was not written")
        records = trace_records(trace)
        mutants = [r for r in records if r.get("kind") == "mutant"]
        if len(mutants) != 14:
            return fail(f"trace: expected 14 mutant records, got {len(mutants)}")
        if any(r.get("accessPath") is None for r in mutants):
            return fail("trace: a mutant record carries no accessPath")
        suppressed = [r for r in mutants if r["accessPath"]["policy"] == "SUPPRESS"]
        relocated = [r for r in mutants if r["accessPath"]["policy"] == "RELOCATE"]
        if len(suppressed) != 6 or len(relocated) != 1:
            return fail(f"trace: expected 6 suppressed and 1 relocated, got "
                        f"{len(suppressed)} and {len(relocated)}")

        checks = [
            ("plain service field write",
             mutant_for(records, "PlainService.java", description="removed the write to count"),
             {"typeRole": "plain service", "policy": "MUTATE", "operatorRole": "fieldWrite",
              "stateRead": True, "classification": None}),
            ("plain service survivor",
             mutant_for(records, "PlainService.java", op=SCREENING, status="SURVIVED"),
             {"typeRole": "plain service", "policy": "MUTATE", "stateRead": True,
              "classification": "SURVIVED"}),
            ("framework bean reflective write",
             mutant_for(records, "InjectedBean.java", description="removed the write to label"),
             {"typeRole": "framework bean", "policy": "SUPPRESS", "stateRead": False,
              "classification": "UNFALSIFIABLE"}),
            ("framework bean screening",
             mutant_for(records, "InjectedBean.java", op=SCREENING),
             {"typeRole": "framework bean", "policy": "MUTATE", "classification": None}),
            ("config holder write",
             mutant_for(records, "ServerConfig.java", description="removed the write to timeout"),
             {"typeRole": "config holder", "policy": "SUPPRESS",
              "classification": "UNFALSIFIABLE"}),
            ("config holder screening",
             mutant_for(records, "ServerConfig.java", op=SCREENING),
             {"typeRole": "config holder", "policy": "MUTATE", "classification": None}),
            ("entity write",
             mutant_for(records, "OrderRecord.java", description="removed the write to quantity"),
             {"typeRole": "entity / DTO / serialised record", "policy": "SUPPRESS",
              "classification": "UNFALSIFIABLE"}),
            ("generated write relocates",
             mutant_for(records, "GeneratedHolder.java", description="removed the write to id"),
             {"typeRole": "generated", "policy": "RELOCATE", "relocationTarget": None,
              "reason": "generated × fieldWrite: generated member, no generating annotation"
                        " — drop with reason",
              "classification": "UNFALSIFIABLE"}),
            ("generated screening suppresses",
             mutant_for(records, "GeneratedHolder.java", op=SCREENING),
             {"typeRole": "generated", "policy": "SUPPRESS", "classification": "UNFALSIFIABLE"}),
            ("wiring write suppresses",
             mutant_for(records, "WiringSupport.java", description="removed the write to retries"),
             {"typeRole": "test double / wiring", "policy": "SUPPRESS",
              "classification": "UNFALSIFIABLE"}),
            ("wiring screening suppresses",
             mutant_for(records, "WiringSupport.java", op=SCREENING),
             {"typeRole": "test double / wiring", "policy": "SUPPRESS",
              "classification": "UNFALSIFIABLE"}),
            ("unclassified mutates by default",
             mutant_for(records, "Opaque.java", description="removed the write to hidden"),
             {"typeRole": "unclassified", "policy": "MUTATE", "stateRead": False,
              "typeRoleReason": "no role markers; no direct field read in bytecode",
              "reason": "unclassified type: mutate by default", "classification": "DEAD"}),
        ]
        for label, record, want in checks:
            problem = expect_access_path(record, label, want)
            if problem:
                return fail(problem)

        # ---- R2: the reviewer action per finding is derived from its classification, and a
        # non-survivor defaults to the safe SURVIVED action with its status named. ----
        def remediation_of(record):
            if record is None:
                return None
            f = by_key.get((record["h"], record["op"], record["d"]))
            return None if f is None else f["remediation"]

        remedy_checks = [
            ("plain service survivor", remediation_of(
                mutant_for(records, "PlainService.java", op=SCREENING, status="SURVIVED")),
             {"action": "write a test", "reason": "taxonomy SURVIVED"}),
            ("suppressed bean write", remediation_of(
                mutant_for(records, "InjectedBean.java",
                           description="removed the write to label")),
             {"action": "none — not assertable in a unit test",
              "reason": "taxonomy UNFALSIFIABLE"}),
            ("relocated generated write", remediation_of(
                mutant_for(records, "GeneratedHolder.java",
                           description="removed the write to id")),
             {"action": "none — not assertable in a unit test",
              "reason": "taxonomy UNFALSIFIABLE"}),
            ("dead survivor", remediation_of(
                mutant_for(records, "Opaque.java",
                           description="removed the write to hidden")),
             {"action": "delete the code", "reason": "taxonomy DEAD"}),
            ("killed defaults to safe action", remediation_of(
                mutant_for(records, "PlainService.java",
                           description="removed the write to count")),
             {"action": "write a test",
              "reason": "no taxonomy classification for status KILLED: default to the safe action"}),
        ]
        for label, got, want in remedy_checks:
            if got != want:
                return fail(f"R2 {label}: remediation {got!r}, expected {want!r}")

        # ---- R2: the SARIF non-killed result carries the same remediation as the finding. ----
        sarif_path = report / "bradley.sarif"
        if not sarif_path.exists():
            return fail("bradley.sarif was not written")
        sarif = json.loads(sarif_path.read_text())
        results = sarif["runs"][0]["results"]
        if not results:
            return fail("SARIF carries no results")
        for result in results:
            fp = result["partialFingerprints"]
            key = (fp["bradley/methodContentHash"], fp["bradley/operator"],
                   fp["bradley/deltaSignature"])
            finding = by_key.get(key)
            if finding is None:
                return fail(f"SARIF result {key} has no matching finding")
            props = result["properties"]
            if props.get("bradley/reviewerAction") != finding["remediation"]["action"]:
                return fail(f"SARIF reviewerAction disagrees with findings for {key}: "
                            f"{props.get('bradley/reviewerAction')!r}")
            if props.get("bradley/remediationReason") != finding["remediation"]["reason"]:
                return fail(f"SARIF remediationReason disagrees with findings for {key}")

        # ---- R2: the Coverage tab renders one action span per finding with its own action. ----
        panel = (html or "")[html.find('id="panel-coverage"'):]
        spans = re.findall(
            r'<span class="action" data-reviewer-action="([^"]*)" data-reason="([^"]*)">'
            r'([^<]*)</span>', panel)
        if len(spans) != 14:
            return fail(f"R2: Coverage tab carries {len(spans)} action spans, expected 14")
        for action, reason, text in spans:
            if action != text or not action or not reason:
                return fail(f"R2: malformed action span {action!r}/{reason!r}/{text!r}")
        if ("delete the code", "taxonomy DEAD", "delete the code") not in spans:
            return fail("R2: Coverage tab does not render the DEAD action")
        if not any(a == "write a test" and r == "taxonomy SURVIVED" for a, r, _ in spans):
            return fail("R2: Coverage tab does not render the SURVIVED action")

        # Reasons are never empty: every suppression/relocation names its matrix cell.
        for r in mutants:
            if not r["accessPath"]["reason"] or not r["accessPath"]["typeRoleReason"]:
                return fail(f"trace: empty reason on {r.get('file')} {r.get('desc')}")

        # ---- absent facts: a run with no trace config still renders the taxonomy section, and
        # the findings/baseline counts are the same as with the trace (the model never filters). ----
        plain = work / "plain"
        run = run_pit(fixture, classes, tests, cp, jars, plain)
        if run.returncode != 0:
            print(f"stdout: {run.stdout[-3000:]}\nstderr: {run.stderr[-3000:]}")
            return fail("the second run failed unexpectedly")
        if taxonomy_section(report_html(plain) or "") is None:
            return fail("the taxonomy section renders only with a trace configured")
        if len([l for l in (plain / "findings.jsonl").read_text().splitlines() if l.strip()]) != 14:
            return fail("the report-less run produced a different finding count")

    print("check_accesspath: every type role carries its matrix policy with a visible reason; "
          "unclassified mutates by default; the taxonomy and suppression counts reach the report "
          "and the trace")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
