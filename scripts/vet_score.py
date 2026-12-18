#!/usr/bin/env python3
"""Score the mutator-vetting corpus: metrics, gates, evidence grades, sampling.

Reads the committed per-mutant JSONL (docs/research/vetting-mutants/*.jsonl.gz), run
summaries (docs/research/vetting-runs/*.json), the corpus registry (scripts/vet-corpus.json,
for kSLOC) and, when present, the classification records (docs/research/vetting-classifications
.jsonl). Emits docs/research/vetting-results.json (counts and derived metrics; no verdicts
until classifications exist) and prints the per-scope and pooled markdown tables.

Sampling actions:
  --sample    draw the start-40 stratified survivor sample per mutator, proportional by scope,
              recorded seed; writes docs/research/vetting-sample.jsonl
  --expand    add 30 unclassified survivors per mutator (deterministic, a superset of the sample)
  --context   write per-sample source context (mutated method, line marked, description,
              killing-test/run info) to $BRADLEY_VET_HOME/context/ (never committed)
  --selftest  check Wilson CI, identity join, counts, metrics, sampling, method extraction

Usage:
  vet_score.py [--selftest] [--sample | --expand | --context] [--seed N] [--no-write]
"""
import argparse
import collections
import gzip
import hashlib
import json
import math
import os
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
RESEARCH = ROOT / "docs" / "research"
MUTANTS = RESEARCH / "vetting-mutants"
RUNS = RESEARCH / "vetting-runs"
REGISTRY = pathlib.Path(__file__).resolve().parent / "vet-corpus.json"
SAMPLE = RESEARCH / "vetting-sample.jsonl"
CLASSIFICATIONS = RESEARCH / "vetting-classifications.jsonl"
RESULTS = RESEARCH / "vetting-results.json"
SCORECARD = RESEARCH / "vetting-scorecard.md"

IDENTITY_FIELDS = ("mutatedClass", "mutatedMethod", "methodDescription", "lineNumber",
                   "mutator", "description")
BAD_STATUSES = ("NON_VIABLE", "RUN_ERROR", "MEMORY_ERROR")
MAIN_STATUSES = ("KILLED", "SURVIVED", "NO_COVERAGE", "TIMED_OUT")
VALID_LABELS = ("REAL_GAP", "EQUIVALENT", "ENV_CONDITIONED", "UNCLASSIFIABLE")
EQUIVALENT_CAUSES = ("default-value-write", "commutative-args", "symmetric-call",
                     "dead-or-unreached-branch", "unobservable-state",
                     "already-empty-or-zero", "other")
SEED = 20261216
SAMPLE_START = 40
SAMPLE_STEP = 30
Z95 = 1.959963984540054
MIN_RATE_N = 20
# Frozen by the 2026-12-18 Threshold calibration amendment in mutator-vetting.md.
# p_keep is the PIT DEFAULTS weakest-mutator precision (0.800); p_accept is the
# acceptance floor (0.60); p_drop is the drop boundary (0.40); cause_share is the
# TUNE dominant-cause share (0.40).
THRESHOLDS = {"soundness_pooled": 0.99, "soundness_scope": 0.98, "scope_n": 200,
              "timeout": 0.02, "stability": 0.02, "evidence_n": 100, "evidence_scopes": 3,
              "novelty": 0.50, "precision_boundary": 0.60, "precision_keep": 0.80,
              "precision_drop": 0.40, "cause_share": 0.40}

# Precision points a verdict-relevant CI must clear; used by sampling/expansion.
VERDICT_PRECISION_BOUNDS = (0.40, 0.60, 0.80)


class IntegrityError(Exception):
    pass


# ---------------------------------------------------------------- identities & counts

def norm_line(value):
    text = str(value).strip()
    try:
        return str(int(text))
    except ValueError:
        return text


def identity_key(rec):
    return tuple(norm_line(rec.get(f, "")) if f == "lineNumber" else str(rec.get(f, ""))
                 for f in IDENTITY_FIELDS)


def location_key(rec):
    return (str(rec.get("mutatedClass", "")), str(rec.get("mutatedMethod", "")),
            norm_line(rec.get("lineNumber", "")))


def sample_id_for(project, scope, set_name, key, occ):
    raw = json.dumps([project, scope, set_name, list(key), occ], separators=(",", ":"))
    return "VS-" + hashlib.sha256(raw.encode("utf-8")).hexdigest()[:12]


def status_counts_of(records):
    counts = collections.Counter((r.get("status") or "UNKNOWN") for r in records)
    return dict(sorted(counts.items()))


def verify_counts(records, summary, where):
    actual = status_counts_of(records)
    expected = {k: v for k, v in (summary.get("status_counts") or {}).items() if v}
    total = summary.get("total")
    if len(records) != total:
        raise IntegrityError(f"{where}: jsonl has {len(records)} records, summary total is {total}")
    if actual != expected:
        raise IntegrityError(f"{where}: status counts {actual} do not match summary {expected}")


def key_records(records):
    """Key records by identity; disambiguate duplicate identities deterministically.

    Returns ({(identity_tuple, occurrence): record}, dup_info). The plan's six-field identity
    is not unique (eval_external drops PIT's indexes/blocks), so duplicates are ordered by
    their canonical record text and numbered; never by file position alone.
    """
    groups = collections.defaultdict(list)
    for rec in records:
        groups[identity_key(rec)].append(rec)
    keyed = {}
    dup_keys = 0
    excess = 0
    max_mult = 1
    for key, group in groups.items():
        if len(group) > 1:
            dup_keys += 1
            excess += len(group) - 1
            max_mult = max(max_mult, len(group))
        ordered = sorted(group, key=lambda r: json.dumps(r, sort_keys=True, separators=(",", ":")))
        for occ, rec in enumerate(ordered):
            keyed[(key, occ)] = rec
    return keyed, {"keys": dup_keys, "excess": excess, "max_multiplicity": max_mult}


# ---------------------------------------------------------------- loading

def read_jsonl(path, gz=False):
    opener = gzip.open if gz else open
    with opener(path, "rt", encoding="utf-8") as fh:
        return [json.loads(line) for line in fh if line.strip()]


def load_registry():
    registry = json.loads(REGISTRY.read_text())
    return {(e["project"], e["scope"]): e for e in registry["entries"]}


def load_run(run_path):
    summary = json.loads(run_path.read_text())
    jsonl = MUTANTS / (run_path.stem + ".jsonl.gz")
    if not jsonl.exists():
        raise IntegrityError(f"{run_path.name}: missing mutant file {jsonl.name}")
    records = read_jsonl(jsonl, gz=True)
    verify_counts(records, summary, run_path.name)
    keyed, dups = key_records(records)
    return {"summary": summary, "records": records, "keyed": keyed, "dups": dups,
            "path": run_path, "jsonl": jsonl, "project": summary["project"],
            "scope": summary["scope"], "set": summary["set"], "tag": summary.get("tag")}


def load_all():
    entries = load_registry()
    baselines = {}
    repeats = collections.defaultdict(list)
    by_key = collections.defaultdict(list)
    for path in sorted(RUNS.glob("*.json")):
        run = load_run(path)
        by_key[(run["project"], run["scope"], run["set"])].append(run)
    for key, runs in by_key.items():
        mains = [r for r in runs if not r["tag"]]
        if len(mains) != 1:
            raise IntegrityError(f"{key}: expected one untagged run, found {len(mains)}")
        baselines[key] = mains[0]
        for r in runs:
            if r["tag"]:
                repeats[key].append(r)
    for key, run in baselines.items():
        if (run["project"], run["scope"]) not in entries:
            raise IntegrityError(f"{run['path'].name}: scope {run['project']}/{run['scope']} "
                                 "is not in scripts/vet-corpus.json")
    return entries, baselines, repeats


# ---------------------------------------------------------------- metrics

def make_cell(set_name, project, scope, ksloc, mutator, counts, novel):
    n = sum(counts.values())
    bad = sum(counts.get(s, 0) for s in BAD_STATUSES)
    viability = 1.0 - bad / n if n else None
    timed = counts.get("TIMED_OUT", 0)
    timeout_rate = timed / n if n else None
    killed = counts.get("KILLED", 0)
    survived = counts.get("SURVIVED", 0)
    kill_rate = killed / (killed + survived) if (killed + survived) else None
    survivor_load = survived / ksloc if ksloc else None
    reach = n / ksloc if ksloc else None
    site_novelty = novel / n if (novel is not None and n) else None
    return {
        "set": set_name, "project": project, "scope": scope, "mutator": mutator,
        "ksloc": ksloc, "n": n, "status_counts": dict(sorted(counts.items())),
        "viability": viability, "timeout_rate": timeout_rate, "kill_rate": kill_rate,
        "survivor_load": survivor_load, "reach": reach,
        "site_novelty": site_novelty, "novel_sites_mutants": novel,
    }


def cell_from_records(run, entry, pit_locations):
    by_mut = collections.defaultdict(list)
    for rec in run["records"]:
        by_mut[rec.get("mutator") or ""].append(rec)
    ksloc = float(entry["ksloc"])
    cells = []
    for mut in sorted(by_mut):
        recs = by_mut[mut]
        counts = status_counts_of(recs)
        novel = None
        if pit_locations is not None:
            novel = sum(1 for r in recs if location_key(r) not in pit_locations)
        cells.append(make_cell(run["set"], run["project"], run["scope"], ksloc, mut,
                               counts, novel))
    return cells


def pool_cells(set_name, mutator, cells):
    totals = collections.Counter()
    ksloc = 0.0
    novel = 0
    novel_known = True
    for cell in cells:
        totals.update(cell["status_counts"])
        ksloc += cell["ksloc"]
        if cell["site_novelty"] is None:
            novel_known = False
        else:
            novel += cell["novel_sites_mutants"]
    n = sum(totals.values())
    bad = sum(totals.get(s, 0) for s in BAD_STATUSES)
    survived = totals.get("SURVIVED", 0)
    killed = totals.get("KILLED", 0)
    pooled = {
        "set": set_name, "mutator": mutator, "n": n,
        "status_counts": dict(sorted(totals.items())),
        "ksloc": ksloc,
        "scopes": len(cells),
        "projects": len({c["project"] for c in cells}),
        "scope_refs": [f"{c['project']}/{c['scope']}" for c in cells],
        "viability": 1.0 - bad / n if n else None,
        "timeout_rate": totals.get("TIMED_OUT", 0) / n if n else None,
        "kill_rate": killed / (killed + survived) if (killed + survived) else None,
        "survivor_load": survived / ksloc if ksloc else None,
        "reach": n / ksloc if ksloc else None,
        "site_novelty": novel / n if (novel_known and n) else None,
        "novel_sites_mutants": novel if novel_known else None,
    }
    return pooled


def compute_stability(baselines, repeats):
    out = {}
    for key, reps in sorted(repeats.items()):
        base = baselines[key]
        base_keys = collections.Counter(k[0] for k in base["keyed"])
        for rep in reps:
            rep_keys = collections.Counter(k[0] for k in rep["keyed"])
            if base_keys != rep_keys:
                raise IntegrityError(
                    f"stability join {base['path'].name} vs {rep['path'].name}: identity key "
                    f"sets differ ({len(base_keys)} vs {len(rep_keys)} keys)")
            joined = collections.Counter()
            flips = collections.Counter()
            for (bkey, occ), rec in base["keyed"].items():
                other = rep["keyed"].get((bkey, occ))
                if other is None:
                    raise IntegrityError(f"stability join: key {bkey} / occ {occ} missing in repeat")
                mut = rec.get("mutator") or ""
                joined[mut] += 1
                if (rec.get("status") or "UNKNOWN") != (other.get("status") or "UNKNOWN"):
                    flips[mut] += 1
            for mut, count in joined.items():
                out.setdefault((key[2], mut), []).append({
                    "project": key[0], "scope": key[1], "tag": rep["tag"],
                    "n": count, "flips": flips.get(mut, 0),
                    "f": flips.get(mut, 0) / count if count else None,
                })
    return out


def stability_for(stab_map, set_name, mutator):
    rows = stab_map.get((set_name, mutator))
    if not rows:
        return None
    n = sum(r["n"] for r in rows)
    flips = sum(r["flips"] for r in rows)
    return {"n": n, "flips": flips, "f": flips / n if n else None, "comparisons": rows}


# ---------------------------------------------------------------- Wilson / classification

def wilson(x, n, z=Z95):
    if n <= 0:
        return None
    p = x / n
    denom = 1.0 + z * z / n
    center = (p + z * z / (2.0 * n)) / denom
    half = z * math.sqrt(p * (1.0 - p) / n + z * z / (4.0 * n * n)) / denom
    return (max(0.0, center - half), min(1.0, center + half))


def precision_stats(labels):
    """labels: list of (label, cause, consequence). Returns precision + Wilson CI + counts."""
    n = len(labels)
    label_counts = collections.Counter(item[0] for item in labels)
    real = label_counts.get("REAL_GAP", 0)
    causes = collections.Counter(item[1] for item in labels if item[0] == "EQUIVALENT")
    consequences = collections.Counter(item[2] for item in labels if item[0] == "REAL_GAP")
    precision = real / n if n else None
    return {
        "classified": n,
        "labels": dict(sorted(label_counts.items())),
        "real_gaps": real,
        "precision": precision,
        "wilson_95": list(wilson(real, n)) if n else None,
        "causes": dict(sorted(causes.items())),
        "consequences": dict(sorted(consequences.items())),
    }


# ---------------------------------------------------------------- gates & evidence grade

def fmt(value, digits=3):
    return "-" if value is None else f"{value:.{digits}f}"


def compute_gates(set_name, pooled, cells, stab):
    gates = {}
    n = pooled["n"]

    soundness_fails = []
    if pooled["viability"] is None or pooled["viability"] < THRESHOLDS["soundness_pooled"]:
        soundness_fails.append(f"pooled viability {fmt(pooled['viability'])} < "
                               f"{THRESHOLDS['soundness_pooled']}")
    for cell in cells:
        if cell["n"] >= THRESHOLDS["scope_n"] and (
                cell["viability"] is None or cell["viability"] < THRESHOLDS["soundness_scope"]):
            soundness_fails.append(
                f"{cell['project']}/{cell['scope']} N={cell['n']} viability "
                f"{fmt(cell['viability'])} < {THRESHOLDS['soundness_scope']}")
    gates["soundness"] = {
        "status": "PASS" if not soundness_fails else "FAIL",
        "detail": "; ".join(soundness_fails) or
        f"v>={THRESHOLDS['soundness_pooled']} pooled, scopes N>={THRESHOLDS['scope_n']} "
        f"v>={THRESHOLDS['soundness_scope']}",
    }

    t = pooled["timeout_rate"]
    gates["timeout"] = {
        "status": "PASS" if (t is not None and t <= THRESHOLDS["timeout"]) else "FAIL",
        "detail": f"timeout rate {fmt(t)} vs <= {THRESHOLDS['timeout']}",
    }

    if stab is None:
        gates["stability"] = {"status": "NOT_AVAILABLE",
                              "detail": "no repeat run data for this mutator"}
    else:
        f = stab["f"]
        gates["stability"] = {
            "status": "PASS" if (f is not None and f <= THRESHOLDS["stability"]) else "FAIL",
            "detail": f"status flip rate {fmt(f)} over {stab['n']} joined mutants vs <= "
                      f"{THRESHOLDS['stability']}",
        }

    scopes = len(cells)
    evidence_ok = (n >= THRESHOLDS["evidence_n"] and scopes >= THRESHOLDS["evidence_scopes"])
    gates["evidence"] = {
        "status": "PASS" if evidence_ok else "FAIL",
        "detail": f"N={n} (need >= {THRESHOLDS['evidence_n']}), scopes={scopes} "
                  f"(need >= {THRESHOLDS['evidence_scopes']})",
    }

    if set_name == "pit-defaults":
        gates["novelty"] = {"status": "N/A",
                            "detail": "PIT baseline set; site novelty is measured against it"}
    else:
        u = pooled["site_novelty"]
        if u is None:
            gates["novelty"] = {"status": "NOT_AVAILABLE",
                                "detail": "no PIT baseline run on every scope"}
        elif u >= THRESHOLDS["novelty"]:
            gates["novelty"] = {"status": "PASS",
                                "detail": f"site novelty {fmt(u)} >= {THRESHOLDS['novelty']}"}
        elif pooled.get("unique_yield") is not None and pooled["unique_yield"] > 0:
            gates["novelty"] = {"status": "PASS",
                                "detail": f"site novelty {fmt(u)} < {THRESHOLDS['novelty']} "
                                          f"but unique yield {fmt(pooled['unique_yield'])} > 0"}
        elif pooled.get("unique_yield") is None:
            gates["novelty"] = {"status": "PENDING",
                                "detail": f"site novelty {fmt(u)} < {THRESHOLDS['novelty']}; "
                                          "unique yield needs classification"}
        else:
            gates["novelty"] = {"status": "FAIL",
                                "detail": f"site novelty {fmt(u)} < {THRESHOLDS['novelty']} and "
                                          "unique yield 0"}
    return gates


def dominant_cause(cls):
    """The largest equivalence cause at/above the TUNE share, with its Wilson CI."""
    best = None
    for cause, info in (cls.get("cause_shares") or {}).items():
        if info["share"] is None or info["share"] < THRESHOLDS["cause_share"]:
            continue
        if best is None or info["share"] > best[1]["share"]:
            best = (cause, info)
    return best


def verdict_for(set_name, pooled, gates, grade, cls):
    """Apply the §4 verdict table with the frozen 2026-12-18 calibrated thresholds."""
    failed = [g for g, info in gates.items() if info["status"] == "FAIL"]
    base = {"evidence_grade": grade["grade"], "failed_gates": failed,
            "provisional": grade["grade"] != "E3"}
    if gates["evidence"]["status"] == "FAIL":
        return {**base, "verdict": "INSUFFICIENT",
                "detail": "evidence gate FAIL: " + gates["evidence"]["detail"] +
                          (f"; gate failures recorded: {', '.join(failed)}" if failed else "")}
    rework_gates = [g for g in ("soundness", "timeout", "stability") if gates[g]["status"] == "FAIL"]
    if rework_gates:
        detail = "; ".join(f"{g}: {gates[g]['detail']}" for g in rework_gates)
        return {**base, "verdict": "REWORK", "detail": detail}
    if gates["novelty"]["status"] == "FAIL":
        return {**base, "verdict": "REDUNDANT / DROP",
                "detail": "novelty gate FAIL: " + gates["novelty"]["detail"]}
    if cls is None:
        return {**base, "verdict": "INSUFFICIENT",
                "detail": "no classification sample for survivors"}
    p = cls["precision"]
    ci = cls["wilson_95"]
    dom = dominant_cause(cls)
    if p < THRESHOLDS["precision_boundary"]:
        if dom is not None:
            cause, info = dom
            lo, hi = info["wilson_95"]
            firm = lo > THRESHOLDS["cause_share"]
            return {**base, "verdict": "TUNE",
                    "dominant_cause": cause,
                    "detail": f"precision {fmt(p)} < {THRESHOLDS['precision_boundary']}; "
                              f"cause {cause} {info['count']}/{info['of_non_real']} "
                              f"= {fmt(info['share'])} (CI {fmt(lo)}-{fmt(hi)})"
                              + ("" if firm else " [share CI straddles boundary]")}
        return {**base, "verdict": "REDUNDANT / DROP",
                "detail": f"precision {fmt(p)} < {THRESHOLDS['precision_boundary']} "
                          "with no dominant tunable equivalence cause"}
    if p >= THRESHOLDS["precision_keep"] and len(cls.get("real_gap_scopes", [])) >= 2:
        note = "" if ci[0] > THRESHOLDS["precision_boundary"] else \
            f" [precision CI {fmt(ci[0])}-{fmt(ci[1])} straddles " \
            f"{THRESHOLDS['precision_boundary']}]"
        return {**base, "verdict": "KEEP",
                "detail": f"gates pass; precision {fmt(p)} (CI {fmt(ci[0])}-{fmt(ci[1])}) "
                          f">= {THRESHOLDS['precision_keep']}; real gaps in "
                          f"{len(cls.get('real_gap_scopes', []))} scopes; novelty gate "
                          f"{gates['novelty']['status']}" + note}
    reasons = []
    d = pooled.get("reach")
    if (d is not None and d < 1.0) or pooled.get("scopes", 0) < THRESHOLDS["evidence_scopes"]:
        reasons.append(f"reach narrow (d={fmt(d)}, scopes={pooled.get('scopes')})")
    if p < THRESHOLDS["precision_keep"]:
        reasons.append(f"precision {fmt(p)} (CI {fmt(ci[0])}-{fmt(ci[1])}) below KEEP floor "
                       f"{THRESHOLDS['precision_keep']}")
    if len(cls.get("real_gap_scopes", [])) < 2:
        reasons.append(f"real gaps observed in {len(cls.get('real_gap_scopes', []))} scope(s)")
    return {**base, "verdict": "CONDITIONAL", "detail": "; ".join(reasons)}


def evidence_grade(pooled, cells, stab, cls_info, pit_available):
    scopes = len(cells)
    projects = len({c["project"] for c in cells})
    n = pooled["n"]
    if n == 0:
        return {"grade": "E0", "reason": "no mutants"}
    blockers = None
    if scopes >= THRESHOLDS["evidence_scopes"] and projects >= THRESHOLDS["evidence_scopes"] \
            and n >= THRESHOLDS["evidence_n"]:
        blockers = []
        if cls_info is None:
            blockers.append("no classification sample")
        else:
            lo, hi = cls_info["wilson_95"]
            boundary = THRESHOLDS["precision_boundary"]
            if not (lo > boundary or hi < boundary):
                blockers.append(f"precision CI straddles {boundary}")
        if stab is None:
            blockers.append("no stability repeat data")
        elif stab["f"] > THRESHOLDS["stability"]:
            blockers.append("stability gate fails")
        if not pit_available:
            blockers.append("no PIT baseline on all scopes")
        if not blockers:
            return {"grade": "E3",
                    "reason": "3+ scopes/projects, N>=100, classification CI clears 0.60, "
                              "stability clean, PIT baseline present"}
        blockers_txt = "; ".join(blockers)
    else:
        blockers_txt = None
    suffix = f" (E3 withheld: {blockers_txt})" if blockers_txt else ""
    if scopes >= 2 and projects >= 2 and cls_info is not None:
        return {"grade": "E2",
                "reason": f"{scopes} scopes / {projects} projects with classification sample"
                          + suffix}
    if n >= THRESHOLDS["evidence_n"]:
        return {"grade": "E1", "reason": f"N={n} >= 100 on {scopes} scope(s)" + suffix}
    return {"grade": "E0",
            "reason": f"N={n} < 100; no usefulness grade (insufficient evidence)" + suffix}


# ---------------------------------------------------------------- sampling

def allocate_quotas(counts_by_scope, target):
    total = sum(counts_by_scope.values())
    if total == 0 or target <= 0:
        return {scope: 0 for scope in counts_by_scope}
    if target >= total:
        return dict(counts_by_scope)
    quotas = {}
    remainders = []
    for scope, count in counts_by_scope.items():
        exact = target * count / total
        quota = int(math.floor(exact))
        quotas[scope] = quota
        remainders.append((exact - quota, scope))
    left = target - sum(quotas.values())
    for _frac, scope in sorted(remainders, key=lambda item: (-item[0], item[1]))[:left]:
        quotas[scope] += 1
    for scope in quotas:
        quotas[scope] = min(quotas[scope], counts_by_scope[scope])
    return quotas


def choose_rows(rows, target, seed, existing):
    """Deterministic stratified selection; `existing` rows are kept and never dropped."""
    by_id = {r["sample_id"]: r for r in rows}
    for sid in existing:
        if sid not in by_id:
            raise IntegrityError(f"existing sample_id {sid} is not in the survivor pool")
    target = min(target, len(rows))
    selected = {sid: row for sid, row in existing.items()}
    scope_of = {sid: f"{row['project']}/{row['scope']}" for sid, row in selected.items()}
    scopes = collections.defaultdict(list)
    for row in rows:
        scopes[f"{row['project']}/{row['scope']}"].append(row)
    counts = {scope: len(lst) for scope, lst in scopes.items()}
    quotas = allocate_quotas(counts, target)
    for scope in sorted(scopes):
        ordered = sorted(scopes[scope],
                         key=lambda r: hashlib.sha256(f"{seed}:{r['sample_id']}".encode()).hexdigest())
        have = sum(1 for sid in selected if scope_of.get(sid) == scope)
        for row in ordered:
            if have >= quotas.get(scope, 0):
                break
            if row["sample_id"] not in selected:
                selected[row["sample_id"]] = row
                scope_of[row["sample_id"]] = scope
                have += 1
    if len(selected) < target:
        remaining = [r for r in rows if r["sample_id"] not in selected]
        remaining.sort(key=lambda r: hashlib.sha256(
            f"{seed}:{r['sample_id']}".encode()).hexdigest())
        for row in remaining:
            if len(selected) >= target:
                break
            selected[row["sample_id"]] = row
    return sorted(selected.values(), key=lambda r: r["sample_id"])


def build_pool(baselines):
    pool = []
    for (project, scope, set_name), run in sorted(baselines.items()):
        for (key, occ), rec in run["keyed"].items():
            if (rec.get("status") or "") != "SURVIVED":
                continue
            pool.append({
                "project": project, "scope": scope, "set": set_name, "key": key, "occ": occ,
                "rec": rec,
                "sample_id": sample_id_for(project, scope, set_name, key, occ),
            })
    return pool


def group_pool(pool):
    groups = collections.defaultdict(list)
    for item in pool:
        groups[(item["set"], item["rec"].get("mutator") or "")].append(item)
    return groups


def make_sample_row(item, seed):
    rec = item["rec"]
    line = rec.get("lineNumber")
    try:
        line = int(line)
    except (TypeError, ValueError):
        pass
    return {
        "sample_id": item["sample_id"],
        "project": item["project"],
        "scope": item["scope"],
        "set": item["set"],
        "mutator": rec.get("mutator") or "",
        "class": rec.get("mutatedClass") or "",
        "method": rec.get("mutatedMethod") or "",
        "method_description": rec.get("methodDescription") or "",
        "line": line,
        "description": rec.get("description") or "",
        "source_file": rec.get("sourceFile") or "",
        "occurrence": item["occ"],
        "status": rec.get("status") or "",
        "killing_test": rec.get("killingTest") or "",
        "seed": seed,
        "label": "",
        "cause": "",
        "consequence": "",
        "reason": "",
    }


def load_sample_rows(path=SAMPLE):
    if not path.exists():
        return []
    rows = read_jsonl(path)
    seen = set()
    for row in rows:
        sid = row.get("sample_id")
        if not sid:
            raise IntegrityError(f"{path.name}: row without sample_id")
        if sid in seen:
            raise IntegrityError(f"{path.name}: duplicate sample_id {sid}")
        seen.add(sid)
    return rows


def write_sample_rows(rows):
    ordered = sorted(rows, key=lambda r: (r["set"], r["mutator"], r["project"], r["scope"],
                                          r["sample_id"]))
    tmp = SAMPLE.with_suffix(".jsonl.tmp")
    with tmp.open("w", encoding="utf-8") as fh:
        for row in ordered:
            fh.write(json.dumps(row, sort_keys=True, separators=(",", ":")) + "\n")
    tmp.replace(SAMPLE)


def do_sample(pool, existing_rows, seed):
    groups = group_pool(pool)
    existing_by_group = collections.defaultdict(dict)
    for row in existing_rows:
        existing_by_group[(row["set"], row["mutator"])][row["sample_id"]] = row
    out = {row["sample_id"]: row for row in existing_rows}
    for gkey in sorted(set(existing_by_group) - set(groups)):
        raise IntegrityError(f"sample rows exist for {gkey} but no survivors are in the data")
    for gkey, items in sorted(groups.items()):
        pool_rows = [make_sample_row(item, seed) for item in items]
        ids = {r["sample_id"] for r in pool_rows}
        existing = existing_by_group.get(gkey, {})
        for sid in existing:
            if sid not in ids:
                raise IntegrityError(f"sample row {sid} no longer matches a survivor of {gkey}")
        # An unclassified pilot sample is redrawn to the start-40 rule once the pool grows;
        # classified rows freeze the group.
        if existing and not any(r.get("label") for r in existing.values()):
            out = {sid: row for sid, row in out.items() if sid not in existing}
            existing = {}
        elif existing:
            print(f"vet_score: keep existing sample for {gkey[0]} / {gkey[1]} "
                  f"({len(existing)} of {len(pool_rows)} survivors)")
            continue
        target = min(SAMPLE_START, len(pool_rows))
        chosen = choose_rows(pool_rows, target, seed, {})
        for row in chosen:
            out[row["sample_id"]] = row
        print(f"vet_score: sample {gkey[0]} / {gkey[1]}: drew {len(chosen)} of "
              f"{len(pool_rows)} survivors")
    return list(out.values())


def straddles(ci, bound):
    return ci is not None and ci[0] < bound < ci[1]


def mutator_needs_expansion(cls):
    """Verdict-relevant CI straddle: a threshold crossing that can flip the §4 verdict.

    p < 0.60: the 0.60 acceptance boundary (TUNE/DROP vs CONDITIONAL/KEEP), the 0.40
    drop boundary, and any equivalence cause share's 0.40 boundary. 0.60 <= p < 0.80:
    the 0.80 KEEP floor (KEEP vs CONDITIONAL). p >= 0.80: the verdict is already KEEP
    on the point estimate, so a CI crossing 0.80 only changes the provisional tag.
    """
    if cls is None or cls.get("wilson_95") is None or cls.get("precision") is None:
        return False
    p = cls["precision"]
    ci = cls["wilson_95"]
    if p <= THRESHOLDS["precision_boundary"]:
        if straddles(ci, THRESHOLDS["precision_boundary"]) or \
                straddles(ci, THRESHOLDS["precision_drop"]):
            return True
        for info in (cls.get("cause_shares") or {}).values():
            if info["share"] is not None and 0 < info["share"] < 1 and \
                    straddles(info["wilson_95"], THRESHOLDS["cause_share"]):
                return True
        return False
    if p < THRESHOLDS["precision_keep"]:
        return straddles(ci, THRESHOLDS["precision_keep"])
    return False


def do_expand(pool, existing_rows, seed, eligible=None):
    groups = group_pool(pool)
    existing_by_group = collections.defaultdict(dict)
    for row in existing_rows:
        existing_by_group[(row["set"], row["mutator"])][row["sample_id"]] = row
    out = {row["sample_id"]: row for row in existing_rows}
    for gkey in sorted(set(existing_by_group) - set(groups)):
        raise IntegrityError(f"sample rows exist for {gkey} but no survivors are in the data")
    for gkey, items in sorted(groups.items()):
        if eligible is not None and gkey not in eligible:
            continue
        pool_rows = [make_sample_row(item, seed) for item in items]
        ids = {r["sample_id"] for r in pool_rows}
        existing = existing_by_group.get(gkey, {})
        for sid in existing:
            if sid not in ids:
                raise IntegrityError(f"sample row {sid} no longer matches a survivor of {gkey}")
        target = min(len(existing) + SAMPLE_STEP, len(pool_rows))
        if target <= len(existing):
            print(f"vet_score: expand {gkey[0]} / {gkey[1]}: pool exhausted "
                  f"({len(existing)} of {len(pool_rows)} sampled)")
            continue
        chosen = choose_rows(pool_rows, target, seed, existing)
        for row in chosen:
            if row["sample_id"] not in out:
                out[row["sample_id"]] = row
        print(f"vet_score: expand {gkey[0]} / {gkey[1]}: added "
              f"{len(chosen) - len(existing)} (now {len(chosen)} of {len(pool_rows)})")
    return list(out.values())


def sampling_summary(pool, sample_rows, classifications, seed):
    groups = group_pool(pool)
    by_group = collections.defaultdict(list)
    for row in sample_rows:
        by_group[(row["set"], row["mutator"])].append(row)
    result = {"seed": seed, "sample_rows": len(sample_rows), "mutators": {}}
    for gkey, items in sorted(groups.items()):
        sampled = len(by_group.get(gkey, []))
        pool_n = len(items)
        label = f"{gkey[0]}/{gkey[1]}"
        if sampled == 0:
            reason = "not sampled"
        elif sampled >= pool_n:
            reason = "all survivors sampled (pool exhausted)"
        else:
            cs = (classifications or {}).get(label)
            if cs and cs["wilson_95"] is not None:
                if mutator_needs_expansion(cs):
                    reason = (f"verdict-relevant CI straddles a threshold at "
                              f"n={cs['classified']}; expansion available")
                else:
                    reason = f"verdict-relevant CIs clear thresholds at n={cs['classified']}"
            else:
                reason = f"start sample ({SAMPLE_START})"
        result["mutators"][label] = {
            "pool_survivors": pool_n, "sample_size": sampled, "stopping_reason": reason,
            "expansion_step_seed": seed,
        }
    return result


# ---------------------------------------------------------------- classification integration

def resolve_sample_record(baselines, row):
    run = baselines.get((row["project"], row["scope"], row["set"]))
    if run is None:
        raise IntegrityError(f"sample {row['sample_id']}: no run for "
                             f"{row['project']}/{row['scope']}/{row['set']}")
    key = tuple(norm_line(row.get(f, "")) if f == "line" else str(row.get(f, ""))
                for f in ("class", "method", "method_description", "line", "mutator",
                          "description"))
    # sample row field names -> identity tuple order: class, method, descriptor, line,
    # mutator, description; identity_key order is class, method, descriptor, line, mutator, desc.
    occ = int(row.get("occurrence", 0))
    rec = run["keyed"].get((key, occ))
    if rec is None:
        matches = [r for (k, o), r in run["keyed"].items() if k == key and o == occ]
        if not matches:
            raise IntegrityError(f"sample {row['sample_id']} does not resolve to a mutant in "
                                 f"{run['path'].name}")
        rec = matches[0]
    if (rec.get("status") or "") != "SURVIVED":
        raise IntegrityError(f"sample {row['sample_id']} resolves to a "
                             f"{rec.get('status')} mutant, not SURVIVED")
    return rec


def compute_classifications(sample_rows, baselines, pit_locations, pooled):
    if not CLASSIFICATIONS.exists():
        return None
    rows = read_jsonl(CLASSIFICATIONS)
    sample_by_id = {}
    for row in sample_rows:
        resolve_sample_record(baselines, row)
        sample_by_id[row["sample_id"]] = row
    seen = set()
    grouped = collections.defaultdict(list)
    for crow in rows:
        sid = crow.get("sample_id")
        if not sid:
            raise IntegrityError("classification row without sample_id")
        if sid in seen:
            raise IntegrityError(f"duplicate classification row for {sid}")
        seen.add(sid)
        srow = sample_by_id.get(sid)
        if srow is None:
            raise IntegrityError(f"classification {sid} does not resolve to a sample row")
        for field in ("project", "scope", "set", "mutator", "class", "method", "line",
                      "description"):
            if field in crow and str(crow[field]) != str(srow[field]):
                raise IntegrityError(f"classification {sid}: {field}={crow[field]!r} disagrees "
                                     f"with sample row {srow[field]!r}")
        label = (crow.get("label") or "").strip()
        if not label:
            continue
        if label not in VALID_LABELS:
            raise IntegrityError(f"classification {sid}: unknown label {label!r}")
        cause = (crow.get("cause") or "").strip()
        consequence = (crow.get("consequence") or "").strip()
        if label == "EQUIVALENT" and cause not in EQUIVALENT_CAUSES:
            raise IntegrityError(f"classification {sid}: EQUIVALENT needs a valid cause, "
                                 f"got {cause!r}")
        if label == "REAL_GAP" and consequence not in ("high", "low"):
            raise IntegrityError(f"classification {sid}: REAL_GAP needs consequence high/low, "
                                 f"got {consequence!r}")
        grouped[(srow["set"], srow["mutator"])].append((label, cause, consequence, srow))

    out = {}
    for (set_name, mutator), items in sorted(grouped.items()):
        stats = precision_stats([(l, c, k) for l, c, k, _s in items])
        label = f"{set_name}/{mutator}"
        locs = pit_locations.get((items[0][3]["project"], items[0][3]["scope"]))
        novel_real = 0
        real_scopes = set()
        for label_name, _cause, _cons, srow in items:
            if label_name != "REAL_GAP":
                continue
            real_scopes.add(f"{srow['project']}/{srow['scope']}")
            if locs is None:
                continue
            loc = (str(srow["class"]), str(srow["method"]), norm_line(srow["line"]))
            if loc not in locs:
                novel_real += 1
        pooled_row = pooled.get((set_name, mutator))
        ksloc = pooled_row["ksloc"] if pooled_row else None
        non_real = stats["classified"] - stats["real_gaps"]
        stats["real_gap_scopes"] = sorted(real_scopes)
        stats["cause_shares"] = {}
        for cause, count in sorted(stats["causes"].items()):
            stats["cause_shares"][cause] = {
                "count": count, "of_non_real": non_real,
                "share": count / non_real if non_real else None,
                "wilson_95": list(wilson(count, non_real)) if non_real else None,
            }
        stats["unique_real_gap_survivors"] = novel_real
        # Sample estimate: share of survivors that are REAL_GAP at a site with no PIT mutant
        # times the survivor load (survivors per kSLOC).
        stats["unique_yield"] = (
            (novel_real / stats["classified"]) * pooled_row["survivor_load"]
            if pooled_row and stats["classified"]
            and pooled_row["survivor_load"] is not None else None)
        stats["actionable_yield"] = (
            stats["precision"] * pooled_row["survivor_load"]
            if pooled_row and stats["precision"] is not None
            and pooled_row["survivor_load"] is not None else None)
        out[label] = stats
    return out


# ---------------------------------------------------------------- source context

def code_only(line, in_block):
    """Strip comments and string/char literals from one source line for brace counting."""
    out = []
    i = 0
    n = len(line)
    quote = None
    while i < n:
        if in_block:
            end = line.find("*/", i)
            if end == -1:
                return "".join(out), True
            in_block = False
            i = end + 2
            continue
        ch = line[i]
        if quote:
            if ch == "\\":
                i += 2
                continue
            if ch == quote:
                quote = None
            i += 1
            continue
        if ch == "/" and i + 1 < n and line[i + 1] == "/":
            break
        if ch == "/" and i + 1 < n and line[i + 1] == "*":
            in_block = True
            i += 2
            continue
        if ch in ("\"", "'"):
            quote = ch
            i += 1
            continue
        out.append(ch)
        i += 1
    return "".join(out), in_block


def method_span(lines, line_no, method_name, class_name):
    """Best-effort (start, end) 0-based line span of the enclosing method."""
    idx = line_no - 1
    if not (0 <= idx < len(lines)):
        return None
    simple = class_name.split(".")[-1]
    inner = simple.split("$")[-1]
    if method_name == "<init>":
        names = [inner, simple]
    elif method_name == "<clinit>":
        return None
    else:
        names = [method_name]
    for i in range(idx, max(-1, idx - 400), -1):
        stripped = lines[i].strip()
        if stripped.startswith("//") or stripped.startswith("*") or stripped.startswith("/*"):
            continue
        if not any(re.search(r"\b" + re.escape(nm) + r"\s*\(", lines[i]) for nm in names):
            continue
        depth = 0
        started = False
        in_block = False
        end = None
        for j in range(i, min(len(lines), i + 4000)):
            code, in_block = code_only(lines[j], in_block)
            for ch in code:
                if ch == "{":
                    depth += 1
                    started = True
                elif ch == "}":
                    depth -= 1
                    if started and depth == 0:
                        end = j
                        break
            if end is not None:
                break
        # A same-named overload earlier in the file must not win: the span has to contain the
        # mutated line.
        if started and end is not None and i <= idx <= end:
            return (i, end)
    return None


def find_source(home, entry, row):
    cls = row["class"]
    source_file = row.get("source_file") or (cls.split("$")[0].split(".")[-1] + ".java")
    pkg = cls.rsplit(".", 1)[0] if "." in cls else ""
    rel = pathlib.Path(*pkg.split(".")) / source_file if pkg else pathlib.Path(source_file)
    for sd in entry["source_dirs"]:
        cand = home / sd / rel
        if cand.is_file():
            return cand
    for sd in entry["source_dirs"]:
        base = home / sd
        if not base.is_dir():
            continue
        matches = list(base.rglob(source_file))
        exact = [m for m in matches if m.as_posix().endswith(rel.as_posix())]
        if exact:
            return exact[0]
        if len(matches) == 1:
            return matches[0]
    return None


def write_context_files(home, entries, rows, baselines):
    ctx_dir = home / "context"
    ctx_dir.mkdir(parents=True, exist_ok=True)
    written = 0
    missing = []
    for row in rows:
        entry = entries.get((row["project"], row["scope"]))
        if entry is None:
            raise IntegrityError(f"sample {row['sample_id']}: scope not in registry")
        rec = resolve_sample_record(baselines, row)
        source = find_source(home, entry, row)
        if source is None:
            missing.append(row["sample_id"])
            continue
        lines = source.read_text(encoding="utf-8", errors="replace").splitlines()
        try:
            line_no = int(row["line"])
        except (TypeError, ValueError):
            line_no = 0
        span = method_span(lines, line_no, row["method"], row["class"])
        if span:
            start, end = span
            span_note = "enclosing method"
        else:
            start = max(0, line_no - 1 - 16)
            end = min(len(lines) - 1, line_no - 1 + 15)
            span_note = "window (method span not resolved)"
        killing = rec.get("killingTest")
        header = [
            f"sample_id: {row['sample_id']}",
            f"project/scope/set: {row['project']} / {row['scope']} / {row['set']}",
            f"mutant: {row['class']}.{row['method']}{row['method_description']}:{row['line']}",
            f"mutator: {row['mutator']}",
            f"description: {row['description']}",
            f"status: {rec.get('status')}",
            f"killing_test: {killing if killing else '(none recorded; test did not kill it)'}",
            f"tests_run: {rec.get('numberOfTestsRun')}",
            f"occurrence: {row['occurrence']}",
            f"source: {source.relative_to(home)}",
            f"context: {span_note}",
            "---",
        ]
        for k in range(start, end + 1):
            marker = ">>" if k == line_no - 1 else "  "
            header.append(f"{marker}{k + 1:5d}: {lines[k]}")
        (ctx_dir / f"{row['sample_id']}.txt").write_text("\n".join(header) + "\n",
                                                         encoding="utf-8")
        written += 1
    print(f"vet_score: context written for {written} sample rows to {ctx_dir}")
    if missing:
        print(f"vet_score: {len(missing)} sample rows missing source under {home / 'src'}: "
              + ", ".join(missing[:10]), file=sys.stderr)
        return 1
    return 0


# ---------------------------------------------------------------- tables & results

def print_cells_table(set_name, label, cells):
    print(f"\n### {set_name} — {label}\n")
    print("| Mutator | N | KILLED | SURVIVED | NO_COVERAGE | TIMED_OUT | OTHER | viability | "
          "timeout | kill | survivor_load | reach | site_novelty |")
    print("|---|---|---|---|---|---|---|---|---|---|---|---|---|")
    for cell in cells:
        counts = cell["status_counts"]
        n = cell["n"]
        rates = n >= MIN_RATE_N
        other = sum(v for k, v in counts.items() if k not in MAIN_STATUSES)
        print(f"| {cell['mutator']} | {n} | {counts.get('KILLED', 0)} | "
              f"{counts.get('SURVIVED', 0)} | {counts.get('NO_COVERAGE', 0)} | "
              f"{counts.get('TIMED_OUT', 0)} | {other} | "
              f"{fmt(cell['viability']) if rates else '-'} | "
              f"{fmt(cell['timeout_rate']) if rates else '-'} | "
              f"{fmt(cell['kill_rate']) if rates else '-'} | "
              f"{fmt(cell['survivor_load'])} | {fmt(cell['reach'])} | "
              f"{fmt(cell['site_novelty']) if rates else '-'} |")


def print_pooled_table(set_name, pooled_rows, classifications):
    print(f"\n### {set_name} — pooled\n")
    header = ("| Mutator | Scopes | N | KILLED | SURVIVED | NO_COVERAGE | TIMED_OUT | OTHER | "
              "viability | timeout | kill | survivor_load | reach | site_novelty | "
              "failed gates | evidence | verdict |")
    if classifications:
        header = header[:-1] + " precision (95% CI) | sample n |"
    print(header)
    print("|" + "---|" * (header.count("|") - 1))
    for cell in pooled_rows:
        counts = cell["status_counts"]
        n = cell["n"]
        rates = n >= MIN_RATE_N
        other = sum(v for k, v in counts.items() if k not in MAIN_STATUSES)
        failed = [g for g, info in cell["gates"].items() if info["status"] == "FAIL"]
        gate_txt = ", ".join(failed) if failed else "-"
        grade = cell["evidence_grade"]
        row = (f"| {cell['mutator']} | {cell['scopes']} | {n} | {counts.get('KILLED', 0)} | "
               f"{counts.get('SURVIVED', 0)} | {counts.get('NO_COVERAGE', 0)} | "
               f"{counts.get('TIMED_OUT', 0)} | {other} | "
               f"{fmt(cell['viability']) if rates else '-'} | "
               f"{fmt(cell['timeout_rate']) if rates else '-'} | "
               f"{fmt(cell['kill_rate']) if rates else '-'} | "
               f"{fmt(cell['survivor_load'])} | {fmt(cell['reach'])} | "
               f"{fmt(cell['site_novelty']) if rates else '-'} | {gate_txt} | "
               f"{grade['grade']} | {cell['verdict']['verdict']} |")
        if classifications:
            cs = cell.get("classification")
            if cs:
                lo, hi = cs["wilson_95"]
                row = row[:-1] + (f" {fmt(cs['precision'])} ({fmt(lo)}–{fmt(hi)}) | "
                                  f"{cs['classified']} |")
            else:
                row = row[:-1] + " - | 0 |"
        print(row)


def print_gate_notes(results):
    notes = []
    for cell in results["pooled"]:
        for gate, info in cell["gates"].items():
            if info["status"] in ("FAIL", "PENDING", "NOT_AVAILABLE"):
                notes.append(f"- {cell['set']} / {cell['mutator']}: {gate}={info['status']} "
                             f"({info['detail']})")
    if notes:
        print("\n### Gate notes\n")
        print("\n".join(notes))


def print_classification_table(results):
    if not results.get("classifications"):
        return
    print("\n### Classification\n")
    print("| Set/Mutator | classified | REAL_GAP | EQUIVALENT | ENV_CONDITIONED | "
          "UNCLASSIFIABLE | precision | Wilson 95% | yield | unique yield | causes |")
    print("|---|---|---|---|---|---|---|---|---|---|---|")
    for label, cs in sorted(results["classifications"].items()):
        labels = cs["labels"]
        lo, hi = cs["wilson_95"]
        causes = ", ".join(f"{k}={v}" for k, v in sorted(cs["causes"].items())) or "-"
        print(f"| {label} | {cs['classified']} | {labels.get('REAL_GAP', 0)} | "
              f"{labels.get('EQUIVALENT', 0)} | {labels.get('ENV_CONDITIONED', 0)} | "
              f"{labels.get('UNCLASSIFIABLE', 0)} | {fmt(cs['precision'])} | "
              f"{fmt(lo)}–{fmt(hi)} | {fmt(cs.get('actionable_yield'))} | "
              f"{fmt(cs['unique_yield'])} | {causes} |")


def print_verdicts_table(results):
    print("\n### Verdicts\n")
    print("| Set/Mutator | verdict | evidence | failed gates | detail |")
    print("|---|---|---|---|---|")
    for cell in results["pooled"]:
        v = cell.get("verdict")
        if not v:
            continue
        failed = ", ".join(v.get("failed_gates", [])) or "-"
        detail = str(v.get("detail", "")).replace("|", "\\|")
        prov = " (provisional)" if v.get("provisional") else ""
        print(f"| {cell['set']}/{cell['mutator']} | {v['verdict']}{prov} | "
              f"{v['evidence_grade']} | {failed} | {detail} |")


def render_tables(results):
    import contextlib
    import io
    buf = io.StringIO()
    with contextlib.redirect_stdout(buf):
        print_tables(results)
        print_verdicts_table(results)
    return buf.getvalue()


# ---------------------------------------------------------------- scoring pipeline

def score(entries, baselines, repeats, sample_rows):
    pit_locations = {}
    for (project, scope, set_name), run in baselines.items():
        if set_name == "pit-defaults":
            pit_locations[(project, scope)] = {location_key(r) for r in run["records"]}

    cells_by_scope = {}
    for (project, scope, set_name), run in sorted(baselines.items()):
        entry = entries[(project, scope)]
        locs = None
        if set_name != "pit-defaults":
            locs = pit_locations.get((project, scope))
        cells_by_scope[(set_name, project, scope)] = cell_from_records(run, entry, locs)

    mut_cells = collections.defaultdict(list)
    for (set_name, _project, _scope), cells in cells_by_scope.items():
        for cell in cells:
            mut_cells[(set_name, cell["mutator"])].append(cell)

    pooled = {}
    for (set_name, mutator), cells in sorted(mut_cells.items()):
        pooled[(set_name, mutator)] = pool_cells(
            set_name, mutator, sorted(cells, key=lambda c: (c["project"], c["scope"])))

    stab_map = compute_stability(baselines, repeats)

    classifications = compute_classifications(sample_rows, baselines, pit_locations, pooled)
    if classifications:
        for (set_name, mutator), cell in pooled.items():
            cs = classifications.get(f"{set_name}/{mutator}")
            if cs:
                cell["classification"] = cs
                cell["actionable_yield"] = cs["actionable_yield"]
                cell["unique_yield"] = cs["unique_yield"]

    pooled_out = []
    for (set_name, mutator), cell in sorted(pooled.items()):
        cells = sorted(mut_cells[(set_name, mutator)],
                       key=lambda c: (c["project"], c["scope"]))
        stab = stability_for(stab_map, set_name, mutator)
        if stab is not None:
            cell["stability"] = {"n": stab["n"], "flips": stab["flips"], "f": stab["f"],
                                 "comparisons": stab["comparisons"]}
        pit_available = (set_name == "pit-defaults") or all(
            f"{c['project']}/{c['scope']}" in
            {f"{p}/{s}" for (p, s) in pit_locations}
            for c in cells)
        cell["gates"] = compute_gates(set_name, cell, cells, stab)
        cell["evidence_grade"] = evidence_grade(cell, cells, stab,
                                                cell.get("classification"), pit_available)
        cell["verdict"] = verdict_for(set_name, cell, cell["gates"],
                                      cell["evidence_grade"], cell.get("classification"))
        pooled_out.append(cell)

    cells_out = []
    for key in sorted(cells_by_scope):
        cells_out.extend(sorted(cells_by_scope[key], key=lambda c: c["mutator"]))

    scopes_out = []
    scope_keys = sorted({(r["project"], r["scope"]) for r in baselines.values()})
    for project, scope in scope_keys:
        entry = entries[(project, scope)]
        runs_out = []
        for (p, s, set_name), run in sorted(baselines.items()):
            if (p, s) != (project, scope):
                continue
            summary = run["summary"]
            runs_out.append({
                "set": set_name, "tag": run["tag"], "total": summary["total"],
                "status_counts": summary["status_counts"],
                "elapsed_seconds": summary.get("elapsed_seconds"),
                "threads": summary.get("threads"), "jdk": summary.get("jdk"),
                "timestamp": summary.get("timestamp"), "duplicates": run["dups"],
            })
        scopes_out.append({"project": project, "scope": scope, "ksloc": entry["ksloc"],
                           "runs": runs_out})

    pool = build_pool(baselines)
    sampling = sampling_summary(pool, sample_rows, classifications, SEED) if sample_rows else None
    gate_failures = {}
    stability_out = []
    for cell in pooled_out:
        label = f"{cell['set']}/{cell['mutator']}"
        failing = [g for g, info in cell["gates"].items() if info["status"] == "FAIL"]
        if failing:
            gate_failures[label] = failing
        if "stability" in cell:
            stability_out.append({"set": cell["set"], "mutator": cell["mutator"],
                                  **cell["stability"]})

    results = {
        "schema": 1,
        "generated_by": "scripts/vet_score.py",
        "seed": SEED,
        "scopes": scopes_out,
        "cells": cells_out,
        "pooled": pooled_out,
        "gate_failures": gate_failures,
        "stability": stability_out,
        "sampling": sampling,
        "classifications": classifications,
    }
    return results


def print_tables(results):
    by_set = collections.defaultdict(list)
    for cell in results["cells"]:
        by_set[cell["set"]].append(cell)
    pooled_by_set = collections.defaultdict(list)
    for cell in results["pooled"]:
        pooled_by_set[cell["set"]].append(cell)
    for set_name in sorted(by_set):
        grouped = collections.defaultdict(list)
        for cell in by_set[set_name]:
            grouped[(cell["project"], cell["scope"])].append(cell)
        for (project, scope), cells in sorted(grouped.items()):
            print_cells_table(set_name, f"{project}/{scope}", cells)
        print_pooled_table(set_name, pooled_by_set[set_name],
                           bool(results.get("classifications")))
    print_gate_notes(results)
    print_classification_table(results)
    if results.get("sampling"):
        sampling = results["sampling"]
        print(f"\n### Sampling (seed {sampling['seed']}, {sampling['sample_rows']} rows)\n")
        print("| Set/Mutator | pool survivors | sample size | stopping reason |")
        print("|---|---|---|---|")
        for label, info in sorted(sampling["mutators"].items()):
            print(f"| {label} | {info['pool_survivors']} | {info['sample_size']} | "
                  f"{info['stopping_reason']} |")


# ---------------------------------------------------------------- selftest

def selftest():
    # Wilson CI against textbook values
    lo, hi = wilson(5, 10)
    assert abs(lo - 0.2366) < 2e-3 and abs(hi - 0.7634) < 2e-3, (lo, hi)
    lo, hi = wilson(0, 10)
    assert lo == 0.0 and abs(hi - 0.2775) < 2e-3, (lo, hi)
    lo, hi = wilson(10, 10)
    assert abs(lo - 0.7225) < 2e-3 and abs(hi - 1.0) < 1e-9, (lo, hi)
    lo, hi = wilson(24, 40)
    assert abs(lo - 0.4460) < 2e-3 and abs(hi - 0.7365) < 2e-3, (lo, hi)
    assert wilson(0, 0) is None

    # identity join: duplicates disambiguated independent of file order
    def rec(cls, line, mut, desc, status, kill=""):
        return {"mutatedClass": cls, "mutatedMethod": "m", "methodDescription": "()V",
                "lineNumber": str(line), "mutator": mut, "description": desc,
                "status": status, "killingTest": kill}

    records = [rec("C", 1, "M1", "d1", "KILLED"),
               rec("C", 1, "M1", "d1", "SURVIVED"),
               rec("C", 2, "M1", "d2", "SURVIVED")]
    ka, dupsa = key_records(records)
    kb, dupsb = key_records(list(reversed(records)))
    assert dupsa == dupsb == {"keys": 1, "excess": 1, "max_multiplicity": 2}, dupsa
    assert {k: v["status"] for k, v in ka.items()} == {k: v["status"] for k, v in kb.items()}
    base_key = identity_key(records[0])
    k1 = (base_key, 0)
    k2 = (base_key, 1)
    assert ka[k1]["status"] != ka[k2]["status"]
    # join keys cover the same identity multiset as the source
    assert collections.Counter(k[0] for k in ka) == collections.Counter(
        identity_key(r) for r in records)

    # count verification accepts exact summary and rejects mismatch
    verify_counts(records, {"total": 3, "status_counts": {"KILLED": 1, "SURVIVED": 2}}, "ok")
    try:
        verify_counts(records, {"total": 3, "status_counts": {"KILLED": 2, "SURVIVED": 1}},
                      "bad")
        raise AssertionError("verify_counts accepted a mismatched summary")
    except IntegrityError:
        pass
    try:
        verify_counts(records, {"total": 4, "status_counts": {"KILLED": 1, "SURVIVED": 2}},
                      "bad")
        raise AssertionError("verify_counts accepted a mismatched total")
    except IntegrityError:
        pass

    # metrics + novelty
    counts = {"KILLED": 3, "SURVIVED": 5, "NO_COVERAGE": 1, "TIMED_OUT": 1}
    cell = make_cell("bradley-all", "p", "s", 10.0, "BM", counts, novel=8)
    assert cell["n"] == 10
    assert abs(cell["viability"] - 1.0) < 1e-9
    assert abs(cell["timeout_rate"] - 0.1) < 1e-9
    assert abs(cell["kill_rate"] - 3 / 8) < 1e-9
    assert abs(cell["survivor_load"] - 0.5) < 1e-9
    assert abs(cell["reach"] - 1.0) < 1e-9
    assert abs(cell["site_novelty"] - 0.8) < 1e-9
    bad_cell = make_cell("bradley-all", "p", "s", 10.0, "BM",
                         {"KILLED": 1, "RUN_ERROR": 1}, novel=0)
    assert abs(bad_cell["viability"] - 0.5) < 1e-9
    gates = compute_gates("bradley-all", pool_cells("bradley-all", "BM", [bad_cell]),
                          [bad_cell], None)
    assert gates["soundness"]["status"] == "FAIL"
    assert gates["stability"]["status"] == "NOT_AVAILABLE"
    assert gates["evidence"]["status"] == "FAIL"
    assert gates["novelty"]["status"] == "PENDING", gates["novelty"]

    # site novelty is location-based, not identity-based
    pit_locs = {location_key(rec("C", 1, "P", "x", "KILLED"))}
    entry = {"ksloc": 10.0}
    run = {"project": "p", "scope": "s", "set": "bradley-all", "records": [
        rec("C", 1, "BM", "d1", "SURVIVED"),
        rec("D", 1, "BM", "d2", "SURVIVED"),
    ]}
    cells = cell_from_records(run, entry, pit_locs)
    assert len(cells) == 1
    assert abs(cells[0]["site_novelty"] - 0.5) < 1e-9, cells[0]

    # sampling: deterministic, proportional, superset on expand, all when <= 40
    rows = []
    for i in range(60):
        rows.append({"sample_id": f"A{i:03d}", "project": "p", "scope": "wide"})
    for i in range(10):
        rows.append({"sample_id": f"B{i:03d}", "project": "p", "scope": "narrow"})
    sel1 = choose_rows(rows, 40, 123, {})
    sel2 = choose_rows(list(reversed(rows)), 40, 123, {})
    assert [r["sample_id"] for r in sel1] == [r["sample_id"] for r in sel2]
    assert len(sel1) == 40
    c_wide = sum(1 for r in sel1 if r["scope"] == "wide")
    c_narrow = sum(1 for r in sel1 if r["scope"] == "narrow")
    assert (c_wide, c_narrow) == (34, 6), (c_wide, c_narrow)
    existing = {r["sample_id"]: r for r in sel1}
    sel3 = choose_rows(rows, 55, 123, existing)
    assert len(sel3) == 55
    assert set(existing) <= {r["sample_id"] for r in sel3}
    assert sum(1 for r in sel3 if r["scope"] == "wide") == 47
    assert sum(1 for r in sel3 if r["scope"] == "narrow") == 8
    sel4 = choose_rows(rows, 70, 123, existing)
    assert len(sel4) == 70
    assert len(choose_rows(rows[:15], 40, 123, {})) == 15
    try:
        choose_rows(rows, 40, 123, {"NOPE": {"sample_id": "NOPE", "project": "p",
                                             "scope": "wide"}})
        raise AssertionError("choose_rows accepted a stale sample id")
    except IntegrityError:
        pass

    # sample_id stable and occurrence-distinct
    rec_key = identity_key(records[0])
    assert sample_id_for("p", "s", "bradley-all", rec_key, 0) == \
        sample_id_for("p", "s", "bradley-all", rec_key, 0)
    assert sample_id_for("p", "s", "bradley-all", rec_key, 0) != \
        sample_id_for("p", "s", "bradley-all", rec_key, 1)

    # classification precision
    labels = [("REAL_GAP", "", "high")] * 24 + [("EQUIVALENT", "other", "")] * 16
    stats = precision_stats(labels)
    assert abs(stats["precision"] - 0.6) < 1e-9
    assert stats["classified"] == 40 and stats["real_gaps"] == 24
    assert stats["labels"] == {"EQUIVALENT": 16, "REAL_GAP": 24}
    assert stats["causes"] == {"other": 16}
    assert stats["consequences"] == {"high": 24}
    assert abs(stats["wilson_95"][0] - 0.4460) < 2e-3

    # verdicts and expansion eligibility
    assert straddles((0.446, 0.737), 0.60) and not straddles((0.912, 1.0), 0.80)
    cls = {"precision": 0.5, "wilson_95": (0.446, 0.737),
           "cause_shares": {"default-value-write": {"share": 0.5, "wilson_95": (0.3, 0.7)}},
           "real_gap_scopes": ["p/s"]}
    assert mutator_needs_expansion(cls)
    assert not mutator_needs_expansion({"precision": 0.85, "wilson_95": (0.7, 0.95),
                                        "cause_shares": {}, "real_gap_scopes": ["p/s"]})
    cell_keep = {"reach": 2.0, "scopes": 5}
    gates_pass = {"evidence": {"status": "PASS", "detail": "ok"},
                  "soundness": {"status": "PASS", "detail": "ok"},
                  "timeout": {"status": "PASS", "detail": "ok"},
                  "stability": {"status": "PASS", "detail": "ok"},
                  "novelty": {"status": "PASS", "detail": "ok"}}
    grade = {"grade": "E3", "reason": "ok"}
    keep_cls = {"precision": 0.9, "wilson_95": (0.80, 0.95), "cause_shares": {},
                "real_gap_scopes": ["p/a", "p/b"]}
    assert verdict_for("bradley-all", cell_keep, gates_pass, grade, keep_cls)["verdict"] == "KEEP"
    drop_cls = {"precision": 0.5, "wilson_95": (0.4, 0.6), "cause_shares": {},
                "real_gap_scopes": ["p/a", "p/b"]}
    assert verdict_for("bradley-all", cell_keep, gates_pass, grade, drop_cls)["verdict"] == \
        "REDUNDANT / DROP"
    tune_cls = {"precision": 0.5, "wilson_95": (0.4, 0.6),
                "cause_shares": {"commutative-args": {"count": 18, "of_non_real": 20,
                                                      "share": 0.9,
                                                      "wilson_95": (0.70, 0.99)}},
                "real_gap_scopes": ["p/a", "p/b"]}
    assert verdict_for("bradley-all", cell_keep, gates_pass, grade, tune_cls)["verdict"] == "TUNE"
    gates_ew = dict(gates_pass, evidence={"status": "FAIL", "detail": "N<100"})
    assert verdict_for("bradley-all", cell_keep, gates_ew, {"grade": "E0", "reason": "x"},
                       drop_cls)["verdict"] == "INSUFFICIENT"
    gates_rw = dict(gates_pass, timeout={"status": "FAIL", "detail": "t>0.02"})
    assert verdict_for("bradley-all", cell_keep, gates_rw, grade, keep_cls)["verdict"] == "REWORK"

    # method extraction
    source = ["class X {", "  void foo() {", "    int a = 1;", "    if (a > 0) {",
              "      a++;", "    }", "  }", "  void bar() {}", "}"]
    assert method_span(source, 5, "foo", "com.x.X") == (1, 6)
    assert method_span(source, 5, "lambda$foo$0", "com.x.X") is None
    assert method_span(source, 8, "bar", "com.x.X") == (7, 7)
    overloaded = ["class X {", "  int f(int a) {", "    return a;", "  }",
                  "  int f(int a, int b) {", "    return a + b;", "  }", "}"]
    assert method_span(overloaded, 6, "f", "com.x.X") == (4, 6)


# ---------------------------------------------------------------- main

def main(argv):
    parser = argparse.ArgumentParser(description="Score the mutator-vetting corpus.")
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument("--sample", action="store_true",
                        help="draw the start-40 stratified survivor sample")
    parser.add_argument("--expand", action="store_true",
                        help="add 30 unclassified survivor rows per mutator")
    parser.add_argument("--context", action="store_true",
                        help="write per-sample source context under $BRADLEY_VET_HOME/context")
    parser.add_argument("--seed", type=int, default=SEED)
    parser.add_argument("--no-write", action="store_true",
                        help="score and print without rewriting vetting-results.json")
    args = parser.parse_args(argv)

    if args.selftest:
        selftest()
        print("vet_score: selftest ok")
        return 0

    if sum(bool(x) for x in (args.sample, args.expand, args.context)) > 1:
        parser.error("--sample, --expand and --context are mutually exclusive")
    try:
        entries, baselines, repeats = load_all()
        if args.sample or args.expand or args.context:
            existing = load_sample_rows()
            if args.context:
                if not existing:
                    sys.exit("vet_score: --context needs docs/research/vetting-sample.jsonl "
                             "(run --sample first)")
                home = pathlib.Path(os.environ.get("BRADLEY_VET_HOME", "~/.cache/bradley-vet")
                                    ).expanduser()
                return write_context_files(home, entries, existing, baselines)
            pool = build_pool(baselines)
            if args.sample:
                rows = do_sample(pool, existing, args.seed)
            else:
                results = score(entries, baselines, repeats, existing)
                classes = results.get("classifications") or {}
                eligible = set()
                for label, cs in classes.items():
                    set_name, mutator = label.split("/", 1)
                    if mutator_needs_expansion(cs):
                        eligible.add((set_name, mutator))
                print("vet_score: expand eligible: " +
                      (", ".join(f"{s}/{m}" for s, m in sorted(eligible)) or "(none)"))
                rows = do_expand(pool, existing, args.seed, eligible)
            write_sample_rows(rows)
            print(f"vet_score: wrote {len(rows)} rows to {SAMPLE}")
            return 0
        sample_rows = load_sample_rows()
        for row in sample_rows:
            resolve_sample_record(baselines, row)
        results = score(entries, baselines, repeats, sample_rows)
        text = render_tables(results)
        if not args.no_write:
            tmp = RESULTS.with_suffix(".json.tmp")
            tmp.write_text(json.dumps(results, indent=2, sort_keys=True) + "\n",
                           encoding="utf-8")
            tmp.replace(RESULTS)
            header = ("# Mutator vetting scorecard\n\nGenerated by `scripts/vet_score.py`; "
                      "thresholds frozen in the 2026-12-18 `Threshold calibration` amendment "
                      "of `mutator-vetting.md`.\n")
            SCORECARD.write_text(header + text, encoding="utf-8")
        print(text)
        if not args.no_write:
            print(f"\nvet_score: wrote {RESULTS}")
            print(f"vet_score: wrote {SCORECARD}")
        return 0
    except IntegrityError as exc:
        sys.exit(f"vet_score: integrity error: {exc}")


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
