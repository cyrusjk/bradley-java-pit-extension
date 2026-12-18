#!/usr/bin/env python3
"""Run the mutator-vetting harness over one registered project scope.

Reads scripts/vet-corpus.json (the corpus registry, validated strictly), runs PIT via
eval_external.py for the requested mutator set(s), and writes under $BRADLEY_VET_HOME
(default ~/.cache/bradley-vet):

  runs/<project>/<scope>/<set>[-<tag>].xml      PIT mutations.xml
  runs/<project>/<scope>/<set>[-<tag>].jsonl    one compact JSON object per mutation
  runs/<project>/<scope>/run.json               per-set summaries: elapsed, threads, jdk,
                                                mutator set, status counts, command, timestamp

Resumable: a set is skipped when its XML parses and run.json records that set; --force reruns.
One scope at a time (an exclusive .lock per scope dir). Registry paths are resolved relative to
$BRADLEY_VET_HOME (absolute paths are kept as-is).

Usage:
  vet_run.py --validate                      validate the registry and exit
  vet_run.py --project ID [--scope NAME] [--set bradley-all|pit-defaults|both]
             [--mutators ID,...] [--tag LABEL] [--threads 4] [--force]
             [--jvm-args ARG,...]

Exit 0 on success, 1 on failure, 2 on usage/validation error.
"""
import argparse
import datetime
import json
import os
import pathlib
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET

HERE = pathlib.Path(__file__).resolve().parent
EVAL = HERE / "eval_external.py"
REGISTRY = HERE / "vet-corpus.json"

PROJECT_KEYS = {
    "project", "scope", "repo", "ref", "sha", "jdk", "build_cmd", "test_cmd",
    "source_dirs", "classes", "tests", "classpath_file", "targets", "target_tests",
    "exclusions", "ksloc", "coordinates", "work_dir", "jvm_args", "excluded_test_classes",
}
REQUIRED = PROJECT_KEYS - {"coordinates", "work_dir", "jvm_args", "excluded_test_classes"}
STRING_FIELDS = ("project", "scope", "repo", "ref", "sha", "jdk", "build_cmd", "test_cmd",
                 "classes", "tests", "classpath_file")


def validate(registry):
    """Strict loader: exact keys, required fields, types, unique project/scope pairs."""
    errors = []
    if not isinstance(registry, dict):
        return ["registry root must be an object"]
    if registry.get("version") != 1:
        errors.append("version must be 1")
    if set(registry) - {"version", "entries"}:
        errors.append(f"unknown top-level keys: {sorted(set(registry) - {'version', 'entries'})}")
    entries = registry.get("entries")
    if not isinstance(entries, list):
        return errors + ["entries must be a list"]
    seen = set()
    for i, e in enumerate(entries):
        where = f"entries[{i}]"
        if not isinstance(e, dict):
            errors.append(f"{where}: must be an object")
            continue
        missing = REQUIRED - set(e)
        if missing:
            errors.append(f"{where}: missing keys {sorted(missing)}")
        unknown = set(e) - PROJECT_KEYS
        if unknown:
            errors.append(f"{where}: unknown keys {sorted(unknown)}")
        for f in STRING_FIELDS:
            if f in e and (not isinstance(e[f], str) or not e[f].strip()):
                errors.append(f"{where}.{f}: must be a non-empty string")
        for f in ("source_dirs", "targets", "target_tests"):
            if f in e and (not isinstance(e[f], list) or not e[f]
                           or not all(isinstance(x, str) and x.strip() for x in e[f])):
                errors.append(f"{where}.{f}: must be a non-empty list of strings")
        if "coordinates" in e and (not isinstance(e["coordinates"], list)
                                   or not all(isinstance(x, str) and x.strip()
                                              for x in e["coordinates"])):
            errors.append(f"{where}.coordinates: must be a list of strings")
        if "jvm_args" in e and (not isinstance(e["jvm_args"], list)
                                or not all(isinstance(x, str) and x.strip() for x in e["jvm_args"])):
            errors.append(f"{where}.jvm_args: must be a list of strings")
        if "ksloc" in e and (not isinstance(e["ksloc"], (int, float))
                             or isinstance(e["ksloc"], bool) or e["ksloc"] <= 0):
            errors.append(f"{where}.ksloc: must be a positive number")
        if "exclusions" in e or "excluded_test_classes" in e:
            for field in ("exclusions", "excluded_test_classes"):
                if field not in e:
                    continue
                ex = e[field]
                if not isinstance(ex, list):
                    errors.append(f"{where}.{field}: must be a list")
                else:
                    for j, x in enumerate(ex):
                        if (not isinstance(x, dict) or set(x) != {"class", "reason"}
                                or not all(isinstance(x[k], str) and x[k].strip()
                                           for k in ("class", "reason"))):
                            errors.append(f"{where}.{field}[{j}]: needs exactly class and reason")
        key = (e.get("project"), e.get("scope"))
        if key in seen:
            errors.append(f"{where}: duplicate project/scope {key[0]}/{key[1]}")
        seen.add(key)
    return errors


def load_registry():
    registry = json.loads(REGISTRY.read_text())
    errors = validate(registry)
    if errors:
        sys.exit("vet_run: invalid registry:\n  " + "\n  ".join(errors))
    return registry["entries"]


def resolve(home, p):
    path = pathlib.Path(p)
    return path if path.is_absolute() else home / path


def java_binary():
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        return str(pathlib.Path(java_home, "bin", "java")), java_home
    return "java", None


def jdk_version(java):
    try:
        r = subprocess.run([java, "-version"], capture_output=True, text=True)
        lines = (r.stderr or r.stdout).splitlines()
        return lines[0].strip() if lines else "unknown"
    except OSError:
        return "unknown"


def run_json_path(scope_dir):
    return scope_dir / "run.json"


def load_run_json(path):
    if not path.exists():
        return {"runs": {}}
    try:
        data = json.loads(path.read_text())
    except (ValueError, OSError):
        return {"runs": {}}
    if not isinstance(data, dict) or not isinstance(data.get("runs"), dict):
        return {"runs": {}}
    return data


def xml_ok(path):
    if not path.exists():
        return False
    try:
        ET.parse(path)
        return True
    except ET.ParseError:
        return False


def status_counts(xml):
    counts = {}
    total = 0
    for m in ET.parse(xml).getroot().iter("mutation"):
        s = m.get("status") or "UNKNOWN"
        counts[s] = counts.get(s, 0) + 1
        total += 1
    return counts, total


def cp_entries(path):
    text = path.read_text()
    return [p for p in text.replace("\n", ":").replace(" ", ":").split(":") if p]


def run_set(entry, home, args, set_name, base, scope_dir):
    xml_out = scope_dir / f"{base}.xml"
    jsonl_out = scope_dir / f"{base}.jsonl"
    tmp_report = scope_dir / f".pit-{base}"
    if tmp_report.exists():
        shutil.rmtree(tmp_report)
    cp_file = resolve(home, entry["classpath_file"])
    if not cp_file.exists():
        sys.exit(f"vet_run: classpath file missing: {cp_file}")
    source_dirs = [str(resolve(home, d)) for d in entry["source_dirs"]]
    cmd = [sys.executable, str(EVAL),
           "--name", f"{entry['project']}-{entry['scope']}",
           "--classes", str(resolve(home, entry["classes"])),
           "--tests", str(resolve(home, entry["tests"])),
           "--source-dirs", ",".join(source_dirs),
           "--target", ",".join(entry["targets"]),
           "--target-tests", ",".join(entry["target_tests"]),
           "--classpath", ":".join(cp_entries(cp_file)),
           "--report", str(tmp_report),
           "--threads", str(args.threads),
           "--jsonl", str(jsonl_out)]
    if set_name == "custom":
        cmd += ["--mutators", args.mutators]
    else:
        cmd += ["--mutator-set", set_name]
    excluded = ",".join(x["class"] for x in entry["exclusions"])
    if excluded:
        cmd += ["--excluded-classes", excluded]
    excluded_tests = ",".join(x["class"] for x in entry.get("excluded_test_classes", []))
    if excluded_tests:
        cmd += ["--excluded-test-classes", excluded_tests]
    effective_jvm_args = list(entry.get("jvm_args") or []) + (args.jvm_args.split(",") if args.jvm_args else [])
    if effective_jvm_args:
        cmd += ["--jvm-args=" + ",".join(effective_jvm_args)]
    work_dir = resolve(home, entry["work_dir"]) if entry.get("work_dir") else None
    start = datetime.datetime.now(datetime.timezone.utc)
    r = subprocess.run(cmd, capture_output=True, text=True, cwd=work_dir)
    if r.returncode != 0:
        print(r.stdout[-4000:])
        print(r.stderr[-4000:], file=sys.stderr)
        sys.exit(f"vet_run: PIT failed for {base} ({r.returncode})")
    pit_xml = tmp_report / "mutations.xml"
    if not pit_xml.exists():
        sys.exit(f"vet_run: PIT produced no mutations.xml for {base}")
    shutil.move(str(pit_xml), str(xml_out))
    shutil.rmtree(tmp_report, ignore_errors=True)
    counts, total = status_counts(xml_out)
    lines = sum(1 for _ in jsonl_out.open())
    if lines != total:
        sys.exit(f"vet_run: jsonl has {lines} lines but XML has {total} mutations for {base}")
    elapsed = (datetime.datetime.now(datetime.timezone.utc) - start).total_seconds()
    java, java_home = java_binary()
    summary = {
        "project": entry["project"],
        "scope": entry["scope"],
        "set": set_name,
        "tag": args.tag,
        "mutators": args.mutators if set_name == "custom" else set_name,
        "total": total,
        "status_counts": counts,
        "elapsed_seconds": round(elapsed, 2),
        "threads": args.threads,
        "jdk": jdk_version(java),
        "java_home": java_home,
        "work_dir": str(work_dir) if work_dir else None,
        "jvm_args": effective_jvm_args,
        "command": cmd,
        "timestamp": start.isoformat(timespec="seconds"),
        "xml": xml_out.name,
        "jsonl": jsonl_out.name,
    }
    rj = run_json_path(scope_dir)
    data = load_run_json(rj)
    data["runs"][base] = summary
    tmp = rj.with_suffix(".json.tmp")
    tmp.write_text(json.dumps(data, indent=2, sort_keys=True) + "\n")
    tmp.replace(rj)
    return summary


def main(argv):
    p = argparse.ArgumentParser(description="Run the mutator-vetting harness over one scope.")
    p.add_argument("--validate", action="store_true", help="validate vet-corpus.json and exit")
    p.add_argument("--project")
    p.add_argument("--scope", default=None, help="scope name (default: the project's only scope)")
    p.add_argument("--set", dest="mutator_set", choices=["bradley-all", "pit-defaults", "both"],
                   default="both")
    p.add_argument("--mutators", default=None, help="comma-separated ids (runs a custom set)")
    p.add_argument("--tag", default=None, help="label suffix on the output file names")
    p.add_argument("--jvm-args", default=None,
                   help="extra comma-separated args for PIT minion JVMs, appended to entry jvm_args")
    p.add_argument("--threads", type=int, default=4)
    p.add_argument("--force", action="store_true", help="rerun even if a valid result exists")
    args = p.parse_args(argv)
    entries = load_registry()
    if args.validate:
        print(f"vet-corpus.json: ok ({len(entries)} entries)")
        return 0
    if not args.project:
        p.error("--project is required unless --validate is given")
    matches = [e for e in entries if e["project"] == args.project
               and (args.scope is None or e["scope"] == args.scope)]
    if not matches:
        sys.exit(f"vet_run: no registry entry for project={args.project} scope={args.scope}")
    if len(matches) > 1:
        names = sorted(e["scope"] for e in matches)
        sys.exit(f"vet_run: project {args.project} has several scopes {names}; pass --scope")
    entry = matches[0]
    home = pathlib.Path(os.environ.get("BRADLEY_VET_HOME", "~/.cache/bradley-vet")).expanduser()
    scope_dir = home / "runs" / entry["project"] / entry["scope"]
    scope_dir.mkdir(parents=True, exist_ok=True)
    lock = scope_dir / ".lock"
    try:
        lock.touch(exist_ok=False)
    except FileExistsError:
        # shortcut: a killed run leaves .lock behind, delete it by hand; upgrade to PID liveness check if it bites
        sys.exit(f"vet_run: {scope_dir} is locked (another run in progress, or stale .lock)")
    try:
        for d in entry["source_dirs"] + [entry["classes"], entry["tests"]]:
            if not resolve(home, d).exists():
                sys.exit(f"vet_run: missing build output {resolve(home, d)}")
        sets = ["custom"] if args.mutators else (
            ["bradley-all", "pit-defaults"] if args.mutator_set == "both"
            else [args.mutator_set])
        data = load_run_json(run_json_path(scope_dir))
        for set_name in sets:
            base = set_name + (f"-{args.tag}" if args.tag else "")
            xml_out = scope_dir / f"{base}.xml"
            recorded = data["runs"].get(base)
            if (not args.force and xml_ok(xml_out) and recorded
                    and recorded.get("set") == set_name
                    and recorded.get("mutators") == (args.mutators if set_name == "custom"
                                                     else set_name)):
                print(f"vet_run: skip {entry['project']}/{entry['scope']}/{base} (resumable)")
                continue
            summary = run_set(entry, home, args, set_name, base, scope_dir)
            print(f"vet_run: {entry['project']}/{entry['scope']}/{base}: "
                  f"{summary['total']} mutants in {summary['elapsed_seconds']}s")
    finally:
        lock.unlink(missing_ok=True)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
