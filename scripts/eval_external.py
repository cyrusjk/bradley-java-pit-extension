#!/usr/bin/env python3
"""Run Bradley's mutators over an external codebase and report accuracy metrics.

G4 (docs/research/G4-evaluation.md) needs evidence, not a gut check. This is the reusable half of that
harness: it consumes a codebase's already-built classes, tests, and classpath, runs PIT with
Bradley's mutators, and emits the three accuracy dimensions — viability (do the mutants run?),
the status breakdown (feeding the precision sampling), and the survivor list (the human
classification pass).

The per-codebase build (Maven/Gradle/javac) is done once by hand; this script takes the result.

Usage:
  eval_external.py --name NAME --classes DIR --tests DIR --target PKG.GLOB \\
      [--target-tests GLOB] [--classpath JAR[:JAR...]] [--mutators M1,M2,...] \\
      [--mutator-set bradley-all|pit-defaults|default] [--jsonl PATH] \\
      [--excluded-classes GLOB] [--sample N] [--report DIR] [--threads N]

  --classes DIR        compiled main classes (the mutation target)
  --tests DIR          compiled test classes (the killing suite)
  --target PKG.GLOB    PIT --targetClasses filter, e.g. 'org.jsoup.nodes.*'
  --target-tests GLOB  PIT --targetTests filter (default: PKG.*Test)
  --classpath CP       colon-separated extra jars (the codebase's runtime deps), optional
  --mutators M         comma-separated mutator ids; overrides --mutator-set when given
  --mutator-set S      bradley-all (all ids in the generated docs/mutators.md table — OperatorTable
                       exposes no list accessor), pit-defaults (PIT's DEFAULTS group), or default
                       (the existing 18-id list)
  --jsonl PATH         stream one compact JSON object per mutation (all mutations.xml fields)
  --excluded-classes G PIT --excludedClasses filter
  --sample N           how many SURVIVED mutants to print for the human pass (default 15)
  --report DIR         where PIT writes mutations.xml (default: build/external-<name>)

Exit 0 on success, 1 on PIT failure, 2 on usage error.
"""
import argparse
import json
import os
import pathlib
import subprocess
import sys
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
# Override for long sweeps: a concurrent `preparePitestRuntime` rebuilds the jars in place.
RUNTIME = pathlib.Path(os.environ.get("BRADLEY_RUNTIME_DIR", ROOT / "build" / "pitest-runtime"))
# Prefer JAVA_HOME, fall back to PATH (subprocess resolves a bare "java").
_JAVA_HOME = os.environ.get("JAVA_HOME")
JAVA = pathlib.Path(_JAVA_HOME, "bin", "java") if _JAVA_HOME else pathlib.Path("java")

# The full Bradley mutator set (the same list check_dogfood.sh runs).
DEFAULT_MUTATORS = ",".join([
    "bradley.FIELD_WRITES", "bradley.FIELD_WRITES_STRICT", "bradley.SWAP_PARAMS",
    "bradley.SWAP_ALL_MATCH", "bradley.REMOVE_CHAINED_CALL", "bradley.REMOVE_PREDICATE_AND",
    "bradley.REMOVE_PREDICATE_OR", "bradley.REMOVE_PREDICATE_NEGATION",
    "bradley.SWAP_PREDICATE_AND", "bradley.SWAP_PREDICATE_OR", "bradley.REMOVE_STREAM_FILTER",
    "bradley.REMOVE_STREAM_DISTINCT", "bradley.REMOVE_STREAM_LIMIT", "bradley.REMOVE_STREAM_SORTED",
    "bradley.REMOVE_STREAM_SKIP", "bradley.SCREENING_NULL", "bradley.SCREENING_ZERO",
    "bradley.SCREENING_EMPTY",
])

def bradley_all_mutators():
    """The 35 registered mutator ids, read from the generated docs/mutators.md table.

    OperatorTable renders that table from the ServiceLoader registry but exposes no list
    accessor, so the generated table (kept in sync by :checkOperatorTable) is the source.
    """
    table = ROOT / "docs" / "mutators.md"
    ids = []
    for line in table.read_text().splitlines():
        if line.startswith("| `"):
            ids.append(line.split("`")[1])
    if not ids:
        sys.exit(f"eval_external: no mutator ids found in {table}")
    return ",".join(ids)


MUTATOR_SETS = {
    "bradley-all": bradley_all_mutators,
    "pit-defaults": lambda: "DEFAULTS",
    "default": lambda: DEFAULT_MUTATORS,
}

# Statuses that mean "the mutant built and tests actually ran against it" — the denominator of
# viability. The rest (NON_VIABLE, RUN_ERROR, MEMORY_ERROR) mean the operator broke the code.
RAN_CLEAN = {"KILLED", "SURVIVED", "NO_COVERAGE", "TIMED_OUT", "UNSTABLE_KILL"}


def runtime_jars():
    jars = sorted(str(p) for p in RUNTIME.glob("*.jar"))
    if not jars:
        sys.exit("eval_external: build/pitest-runtime is empty — run ./gradlew preparePitestRuntime")
    return jars


def run_pit(args):
    report = pathlib.Path(args.report)
    report.mkdir(parents=True, exist_ok=True)
    cmd = [str(JAVA), "-cp", os.pathsep.join(runtime_jars()),
           "org.pitest.mutationtest.commandline.MutationCoverageReport",
           "--reportDir", str(report),
           "--sourceDirs", args.source_dirs,
           "--targetClasses", args.target,
           "--targetTests", args.target_tests,
           "--outputFormats", "XML",
           "--timestampedReports", "false",
           "--threads", str(args.threads),
           "--mutators", args.mutators]
    if args.excluded_classes:
        cmd += ["--excludedClasses", args.excluded_classes]
    if args.excluded_test_classes:
        cmd += ["--excludedTestClasses", args.excluded_test_classes]
    if args.jvm_args:
        cmd += ["--jvmArgs", args.jvm_args]
    # The minion resolves JUnit from the supplied classPathElements (project deps first, then the
    # runtime jars) instead of pitest-runtime's bundled junit-platform winning over the project's.
    cmd += ["--includeLaunchClasspath", "false"]
    # Test classes first, as surefire puts them: test resources shadow main resources.
    classpath = [pathlib.Path(args.tests), pathlib.Path(args.classes)]
    classpath += [pathlib.Path(p) for p in args.classpath.split(":") if p]
    classpath += [pathlib.Path(j) for j in runtime_jars()]
    for p in classpath:
        cmd += ["--classPath", str(p)]
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        print(r.stdout[-4000:])
        print(r.stderr[-4000:], file=sys.stderr)
        sys.exit(f"eval_external: PIT failed ({r.returncode})")
    xml = report / "mutations.xml"
    if not xml.exists():
        sys.exit("eval_external: PIT produced no mutations.xml — empty targetClasses filter?")
    return xml


def report(name, xml, sample):
    root = ET.parse(xml).getroot()
    muts = list(root.iter("mutation"))
    statuses = {}
    by_mutator = {}
    survivors = []
    for m in muts:
        status = m.get("status") or "UNKNOWN"
        mutator = m.findtext("mutator") or "-"
        statuses[status] = statuses.get(status, 0) + 1
        by_mutator.setdefault(mutator, {}).setdefault(status, 0)
        by_mutator[mutator][status] = by_mutator[mutator][status] + 1
        if status == "SURVIVED":
            survivors.append(m)

    total = len(muts)
    if total == 0:
        print(f"{name}: 0 mutants (empty targetClasses filter, or no mutators applied)")
        return
    clean = sum(statuses.get(s, 0) for s in RAN_CLEAN)
    print(f"{name}: {total} mutants")
    print("  " + "  ".join(f"{k}={v}" for k, v in sorted(statuses.items())))
    print(f"  viability: {clean}/{total} = {clean / total:.3f} (fraction that built and ran cleanly)")
    print("  per mutator:")
    for mutator in sorted(by_mutator):
        s = by_mutator[mutator]
        print(f"    {mutator}: " + "  ".join(f"{k}={v}" for k, v in sorted(s.items())))
    if survivors:
        print(f"  {len(survivors)} SURVIVED, sampling {min(sample, len(survivors))} for the human pass:")
        for m in survivors[:sample]:
            cls = (m.findtext("mutatedClass") or "").split("/")[-1]
            desc = " ".join((m.findtext("description") or "").split())
            print(f"    {cls}.{m.findtext('mutatedMethod')}:{m.findtext('lineNumber')} "
                  f"{m.findtext('mutator')}  {desc}")
    else:
        print("  no survivors")


def write_jsonl(xml, path):
    """One compact JSON record per mutation: every mutation attribute and child element as-is."""
    out = pathlib.Path(path)
    out.parent.mkdir(parents=True, exist_ok=True)
    count = 0
    with out.open("w") as fh:
        for m in ET.parse(xml).getroot().iter("mutation"):
            rec = {k: v for k, v in m.attrib.items()}
            for child in m:
                rec[child.tag] = child.text
            fh.write(json.dumps(rec, separators=(",", ":"), sort_keys=True) + "\n")
            count += 1
    return count


def main(argv):
    p = argparse.ArgumentParser()
    p.add_argument("--name", required=True)
    p.add_argument("--classes", required=True)
    p.add_argument("--tests", required=True)
    p.add_argument("--target", required=True)
    p.add_argument("--target-tests", default=None)
    p.add_argument("--source-dirs", required=True,
                   help="comma-separated source dirs — PIT requires at least one for line attribution")
    p.add_argument("--classpath", default="")
    p.add_argument("--mutators", default=None,
                   help="comma-separated mutator ids; overrides --mutator-set")
    p.add_argument("--mutator-set", choices=sorted(MUTATOR_SETS), default="default")
    p.add_argument("--jsonl", default=None, help="write one JSON object per mutation to PATH")
    p.add_argument("--excluded-classes", default=None)
    p.add_argument("--excluded-test-classes", default=None,
                   help="PIT --excludedTestClasses glob list: test classes excluded from discovery")
    p.add_argument("--jvm-args", default=None,
                   help="comma-separated args passed to PIT minion JVMs (--jvmArgs)")
    p.add_argument("--sample", type=int, default=15)
    p.add_argument("--report", default=None)
    p.add_argument("--threads", type=int, default=8)
    args = p.parse_args(argv)
    if args.mutators is None:
        args.mutators = MUTATOR_SETS[args.mutator_set]()
    if args.target_tests is None:
        args.target_tests = args.target.rstrip(".*") + ".*Test"
    if args.report is None:
        args.report = str(ROOT / "build" / ("external-" + args.name))
    xml = run_pit(args)
    if args.jsonl:
        write_jsonl(xml, args.jsonl)
    report(args.name, xml, args.sample)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
