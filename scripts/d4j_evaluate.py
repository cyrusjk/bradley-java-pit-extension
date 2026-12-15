#!/usr/bin/env python3
"""Evaluate Bradley's mutators against Defects4J bugs and record results.

For each bug: check out the fixed revision, build it with Defects4J's own build
(ant, via `defects4j compile`; Math's D4J build does not use the pom.xml), run
Bradley's mutators with eval_external.py over the packages the bug's fix
modified, and merge the result into the JSON file after every bug so a long
sweep can be interrupted and resumed.

Usage:
  d4j_evaluate.py --project Math --bugs 1-106 --work-dir /tmp/d4j-sweep \
      --out docs/results-math.json [--reset]

Requires:
  - Defects4J installed (DEFECTS4J_HOME, default /tmp/defects4j)
  - JDK 11 for Defects4J (D4J_JAVA_HOME, default ~/.local/jdk11)
  - A JDK for running Bradley's PIT runtime (BRADLEY_JAVA_HOME,
    default ~/.jdks/jdk-25.0.5.1+2)
  - build/pitest-runtime prepared (./gradlew preparePitestRuntime)
"""
import argparse
import json
import os
import pathlib
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
D4J_HOME = pathlib.Path(os.environ.get("DEFECTS4J_HOME", "/tmp/defects4j"))
D4J_JAVA = pathlib.Path(os.environ.get("D4J_JAVA_HOME", pathlib.Path.home() / ".local" / "jdk11"))
RUN_JAVA = pathlib.Path(os.environ.get("BRADLEY_JAVA_HOME", pathlib.Path.home() / ".jdks" / "jdk-25.0.5.1+2"))
EVAL_EXTERNAL = ROOT / "scripts" / "eval_external.py"

NON_VIABLE = ("NON_VIABLE", "RUN_ERROR", "MEMORY_ERROR")


def d4j_env():
    env = os.environ.copy()
    env["JAVA_HOME"] = str(D4J_JAVA)
    env["PATH"] = f"{D4J_JAVA}/bin:{D4J_HOME}/framework/bin:" + env.get("PATH", "")
    perl5 = env.get("PERL5LIB", "")
    if "/tmp/perl5/lib/perl5" not in perl5:
        env["PERL5LIB"] = f"/tmp/perl5/lib/perl5:{perl5}" if perl5 else "/tmp/perl5/lib/perl5"
    env["TZ"] = "America/Los_Angeles"  # Defects4J requires a US/Pacific TZ
    return env


def d4j(*args):
    return subprocess.run(["defects4j", *map(str, args)], capture_output=True, text=True, env=d4j_env())


def read_properties(work):
    props = {}
    for line in (work / "defects4j.build.properties").read_text().splitlines():
        if "=" in line and not line.startswith("#"):
            k, _, v = line.partition("=")
            props[k.strip()] = v.strip()
    return props


def parse_bugs(spec):
    ids = []
    for part in spec.split(","):
        part = part.strip()
        if "-" in part:
            a, b = part.split("-", 1)
            ids.extend(range(int(a), int(b) + 1))
        elif part:
            ids.append(int(part))
    return ids


def parse_mutations(xml_path):
    root = ET.parse(xml_path).getroot()
    statuses, by_mutator = {}, {}
    for m in root.iter("mutation"):
        s = m.get("status") or "UNKNOWN"
        mutator = m.findtext("mutator") or "-"
        statuses[s] = statuses.get(s, 0) + 1
        by_mutator.setdefault(mutator, {})
        by_mutator[mutator][s] = by_mutator[mutator].get(s, 0) + 1

    total = sum(statuses.values())
    non_viable = sum(statuses.get(s, 0) for s in NON_VIABLE)
    return {
        "total": total,
        "killed": statuses.get("KILLED", 0),
        "survived": statuses.get("SURVIVED", 0),
        "no_coverage": statuses.get("NO_COVERAGE", 0),
        "timed_out": statuses.get("TIMED_OUT", 0),
        "non_viable": non_viable,
        "kill_rate": statuses.get("KILLED", 0) / total if total else 0.0,
        "viability": (total - non_viable) / total if total else 0.0,
        "statuses": statuses,
        "by_mutator": by_mutator,
    }


def evaluate_bug(project, bug_id, work_dir, reports_dir, threads):
    """Build (if needed), mutate the bug's modified packages, return a record."""
    started = time.time()
    record = {"bug_id": bug_id, "status": "ok"}
    work = work_dir / f"{project}-{bug_id}"

    if not (work / "target" / "classes").is_dir() or not (work / "target" / "test-classes").is_dir():
        r = d4j("checkout", "-p", project, "-v", f"{bug_id}f", "-w", work)
        if r.returncode != 0:
            record.update(status="skipped", reason=f"checkout failed: {r.stderr.strip()[-300:]}")
            return record
        r = d4j("compile", "-w", work)
        if r.returncode != 0:
            record.update(status="skipped", reason=f"compile failed: {r.stderr.strip()[-300:]}")
            return record

    props = read_properties(work)
    modified = [c.strip() for c in props.get("d4j.classes.modified", "").split(",") if c.strip()]
    packages = sorted({c.rsplit(".", 1)[0] for c in modified})
    if not packages:
        record.update(status="skipped", reason="no modified classes in defects4j.build.properties")
        return record

    # Tests for a package can live in its subpackages (Math 1.x/2.x keeps
    # org.apache.commons.math.stat tests under stat.descriptive etc.), so
    # enumerate test classes recursively rather than using a pkg.*Test glob.
    tests_root = work / "target" / "test-classes"
    test_classes, tested = [], []
    for pkg in packages:
        pdir = tests_root / pkg.replace(".", "/")
        found = sorted(f for f in pdir.rglob("*Test.class") if "$" not in f.name)
        if found:
            tested.append(pkg)
            test_classes += [str(f.relative_to(tests_root))[:-6].replace(os.sep, ".")
                             for f in found]
    if tested:
        packages = tested
        target_tests = ",".join(test_classes)
    else:
        target_tests = ",".join(p + ".*Test" for p in packages)
    record["packages"] = packages

    r = d4j("export", "-p", "cp.test", "-w", work)
    if r.returncode != 0:
        record.update(status="skipped", reason=f"export cp.test failed: {r.stderr.strip()[-300:]}")
        return record
    classpath = r.stdout.strip().splitlines()[-1]

    report_dir = reports_dir / f"{project}-{bug_id}"
    env = os.environ.copy()
    env["JAVA_HOME"] = str(RUN_JAVA)
    env["PATH"] = f"{RUN_JAVA}/bin:" + env.get("PATH", "")
    cmd = [sys.executable, str(EVAL_EXTERNAL),
           "--name", f"{project}-{bug_id}",
           "--classes", str(work / "target" / "classes"),
           "--tests", str(work / "target" / "test-classes"),
           "--target", ",".join(p + ".*" for p in packages),
           "--target-tests", target_tests,
           "--source-dirs", str(work / "src" / "main" / "java"),
           "--classpath", classpath,
           "--report", str(report_dir),
           "--threads", str(threads)]
    r = subprocess.run(cmd, capture_output=True, text=True, env=env)
    xml = report_dir / "mutations.xml"
    if r.returncode != 0 or not xml.exists():
        tail = (r.stdout + r.stderr).strip()[-300:]
        record.update(status="skipped", reason=f"pit failed: {tail}")
        record["elapsed_s"] = round(time.time() - started, 1)
        return record

    record.update(parse_mutations(xml))
    record["elapsed_s"] = round(time.time() - started, 1)
    return record


def rebuild_aggregate(results):
    bugs = results["bugs"]
    ok = [b for b in bugs if b.get("status") == "ok"]
    agg = {
        "bugs_total": len(bugs),
        "bugs_evaluated": len(ok),
        "bugs_skipped": len(bugs) - len(ok),
        "total_mutants": sum(b["total"] for b in ok),
        "total_killed": sum(b["killed"] for b in ok),
        "total_survived": sum(b["survived"] for b in ok),
        "total_no_coverage": sum(b["no_coverage"] for b in ok),
        "total_timed_out": sum(b["timed_out"] for b in ok),
        "total_non_viable": sum(b["non_viable"] for b in ok),
    }
    if agg["total_mutants"]:
        agg["kill_rate"] = agg["total_killed"] / agg["total_mutants"]
        agg["viability"] = (agg["total_mutants"] - agg["total_non_viable"]) / agg["total_mutants"]
    results["aggregate"] = agg
    return results


def save(results, out_path):
    tmp = out_path.with_suffix(out_path.suffix + ".tmp")
    tmp.write_text(json.dumps(results, indent=2) + "\n")
    tmp.replace(out_path)


def main():
    p = argparse.ArgumentParser(description="Evaluate Bradley against Defects4J (incremental, resumable)")
    p.add_argument("--project", required=True)
    p.add_argument("--bugs", default="", help="Bug ids, e.g. 1,2,3 or 1-106 (default: all D4J bug ids)")
    p.add_argument("--work-dir", default="/tmp/d4j-sweep", help="Bug checkouts + builds")
    p.add_argument("--reports-dir", default=None, help="PIT reports (default: <work-dir>/reports)")
    p.add_argument("--out", default=None, help="Results JSON, written after every bug")
    p.add_argument("--threads", type=int, default=8)
    p.add_argument("--reset", action="store_true", help="Discard existing results and rescan nothing")
    p.add_argument("--rescan", action="store_true", help="Re-evaluate bugs that already have results")
    args = p.parse_args()

    work_dir = pathlib.Path(args.work_dir)
    reports_dir = pathlib.Path(args.reports_dir) if args.reports_dir else work_dir / "reports"
    work_dir.mkdir(parents=True, exist_ok=True)
    reports_dir.mkdir(parents=True, exist_ok=True)

    if args.bugs:
        bug_ids = parse_bugs(args.bugs)
    else:
        r = d4j("bids", "-p", args.project)
        if r.returncode != 0:
            sys.exit(f"defects4j bids failed: {r.stderr}")
        bug_ids = [int(x) for x in r.stdout.split()]

    out_path = pathlib.Path(args.out) if args.out else None
    results = {"project": args.project, "bugs": []}
    if out_path and out_path.exists() and not args.reset:
        results = json.loads(out_path.read_text())
    done = {b["bug_id"] for b in results["bugs"] if b.get("status") == "ok"}
    existing = {b["bug_id"]: b for b in results["bugs"]}

    for bug_id in bug_ids:
        if bug_id in done and not args.rescan:
            print(f"{args.project}-{bug_id}: already evaluated, skipping")
            continue
        print(f"--- {args.project}-{bug_id} ---", flush=True)
        rec = evaluate_bug(args.project, bug_id, work_dir, reports_dir, args.threads)
        existing[bug_id] = rec
        results["bugs"] = [existing[i] for i in sorted(existing)]
        rebuild_aggregate(results)
        if out_path:
            save(results, out_path)
        if rec["status"] == "ok":
            print(f"  {rec['total']} mutants, {rec['killed']} killed "
                  f"({100 * rec['kill_rate']:.1f}%), viability {rec['viability']:.3f}, "
                  f"{rec['elapsed_s']}s", flush=True)
        else:
            print(f"  SKIPPED: {rec['reason']}", flush=True)

        # Free the report XML's space once the numbers are in the JSON.
        xml = reports_dir / f"{args.project}-{bug_id}" / "mutations.xml"
        if xml.exists():
            xml.unlink()

    if out_path:
        print(f"\nResults written to {out_path}")


if __name__ == "__main__":
    main()
