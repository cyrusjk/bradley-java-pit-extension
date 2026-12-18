# Independent review pass 1 (deepseek-flash) — mutator vetting results and guide

Reviewed at commit `7bc426e` (VET 11). Sources: `docs/research/mutator-vetting.md`,
`docs/research/vetting-results.json`, `docs/research/vetting-scorecard.md`,
`docs/research/vetting-classifications.jsonl` (+ `-double`), `docs/research/vetting-sample.jsonl`,
`docs/research/vetting-mutants/*.jsonl.gz` (28 main runs), `docs/research/vetting-runs/*.json`
(34), `vetting-stability.json`, `vetting-composition.json`, `vetting-agreement.json`,
`vetting-env.json`, `scripts/vet-corpus.json`, `scripts/vet_score.py`. I recomputed every
headline number from the committed raw data with a script written from scratch (Wilson CI at
z = 1.95996, pooled sums, identity-join stability, kappa, strict-pair sites, verdict/grade rules
from §4 and the 2026-12-18 amendment). I did not read the other pass's review file.

## Verdict

**needs revision:**

1. `unique_yield` / `unique_real_gap_survivors` are computed against the wrong PIT location
   set (the first sample row's scope only), so every `y_u` figure in §13, §14.4
   (`mutator-vetting.md:630-649`, `:651`), §14.7 (`:684`) and the scorecard's classification
   table (`vetting-scorecard.md:602-639`) is wrong — by 2× to 16× for the mutators the guide
   leans on (finding F1). No verdict changes, because every novelty gate that passes via
   `y_u > 0` still has corrected `y_u > 0`, and `ADD_LAST_VARARG` passes on `u = 0.539`.
2. The firm E3 grades and KEEP verdicts for `REMOVE_CHAINED_CALL` / `_STRICT` (and the E3
   grades for `FIELD_WRITES` / `_STRICT`, `ADD_LAST_VARARG`, `REMOVE_LAST_VARARG`) rest on
   the composition-contaminated wide runs, while §6 requires "integrity checks clean" for E3
   and the report itself says the alone runs are "the valid per-mutator measurement" and were
   not re-scored (finding F2). The KEEP direction survives a recomputation; the grade, the
   `failed gates: -` column and the missing provisional flag do not.
3. `SWAP_PARAMS` REWORK is driven entirely by 52 `RUN_ERROR` records in one scope
   (`netty/buffer-util`); without them the soundness gate passes and the verdict is
   CONDITIONAL (finding F3). The evidence is present, but the verdict row does not say this.
4. Several guide/prose numbers do not reconcile with the committed rows: the SWAP_PARAMS
   `u ≥ 0.50` grouping and "surviving real gaps are at sites PIT flags" (`:651`),
   "already-empty-or-zero 47 of 87" (`:682`), "E2 … N 1–93" (`:681`), and the "11/11"
   exclusion wording (`:672`) — finding F4.
5. The stability flip rates include the env-changed `spring-framework` `envalt` run in the
   denominator, contrary to §3/§4's "identical re-runs", and §14.8 does not list it as a
   stability input (finding F5). No gate outcome changes.
6. The plan's §6 "no positive verdict from E2" and §4's "E2 provisional verdict only" are
   in tension for `SCREENING_BOOLEAN` CONDITIONAL (provisional) at E2 (finding F6, low).

Everything else I recomputed matched the author's numbers exactly — see the "tried and could
not break it" list and the recomputation table below.

## Findings (by severity)

### F1 — MATERIAL: `unique_yield` uses one scope's PIT locations for every scope

`scripts/vet_score.py:847-858` hoists the PIT location lookup out of the per-row loop:

```python
locs = pit_locations.get((items[0][3]["project"], items[0][3]["scope"]))   # line 847
for label_name, _cause, _cons, srow in items:
    ...
    loc = (str(srow["class"]), str(srow["method"]), norm_line(srow["line"]))
    if loc not in locs:                                                      # line 857
        novel_real += 1
```

`items` is every sample row for a mutator across all 14 scopes, so `locs` is only the first
row's scope PIT locations (e.g. `commons-configuration/core-config`). Every later scope's
classes are absent from that set and are counted "novel"; for PIT DEFAULTS rows the result is
nonzero "novel" real gaps against PIT's own run (the report's own §14.4 says PIT rows are the
reference set with novelty N/A, yet `vetting-results.json` records
`unique_real_gap_survivors = 31`, `unique_yield = 2.486` for `ConditionalsBoundaryMutator`).

Minimal repro (from the scratch recomputation):

- For every one of the 36 grouped `(set, mutator)` samples, counting a row "novel" iff its
  `(class, method, line)` is absent from the PIT locations of **the first row's** scope
  reproduces the author's `unique_real_gap_survivors` **exactly (36/36)**.
- Comparing each row against the PIT locations of **its own** scope gives very different
  counts:

| Mutator | sample n | sampled REAL_GAP | novel (correct) | novel (author) | y_u correct | y_u author | u |
|---|---|---|---|---|---|---|---|
| `bradley.REMOVE_CHAINED_CALL` | 40 | 37 | 7 | 34 | **0.461** | 2.241 | 0.264 |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | 40 | 36 | 9 | 35 | **0.583** | 2.266 | 0.270 |
| `bradley.SCREENING_BOOLEAN` | 100 | 65 | 12 | 62 | **0.085** | 0.441 | 0.182 |
| `bradley.SCREENING_EMPTY` | 40 | 40 | 9 | 39 | **0.119** | 0.516 | 0.267 |
| `bradley.SCREENING_NULL` | 40 | 33 | 11 | 33 | **0.226** | 0.679 | 0.336 |
| `bradley.SCREENING_VOID` | 40 | 32 | 18 | 30 | **0.418** | 0.697 | 0.464 |
| `bradley.SCREENING_ZERO` | 40 | 34 | 2 | 33 | **0.030** | 0.489 | 0.203 |
| `bradley.ADD_LAST_VARARG` | 40 | 4 | 0 | 3 | **0.000** | 0.050 | 0.539 |
| `bradley.REMOVE_LAST_VARARG` | 236 | 182 | 103 | 180 | **0.234** | 0.410 | 0.539 |
| `bradley.FIELD_WRITES` | 100 | 69 | 60 | 69 | **2.269** | 2.610 | 0.877 |
| `bradley.FIELD_WRITES_STRICT` | 100 | 80 | 70 | 80 | **2.587** | 2.957 | 0.894 |
| `bradley.SWAP_PARAMS` | 100 | 66 | 29 | 66 | **0.700** | 1.593 | 0.407 |
| `bradley.CLOCK_EPOCH` | 40 | 8 | 7 | 8 | **0.028** | 0.032 | 0.559 |
| `bradley.REMOVE_STREAM_FILTER` / `_STRICT` | 22 | 21 | 3 | 5 | **0.020** | 0.033 | 0.250 / 0.261 |
| `bradley.REMOVE_STREAM_SORTED` / `_STRICT` | 3 | 3 | 1 | 2 | **0.012** | 0.025 | 0.250 |

Affected report text: the whole `unique yield y_u` column in §14.4 (`mutator-vetting.md:620-649`),
the §13 claim "because `y_u` is positive (2.24/2.27 real-gap survivors per kSLOC)"
(`:483-484`), the §14.4 sentence "only through `y_u > 0` (0.44–2.27 …)" (`:651`), the §14.7
"Overlap with stock PIT" row (`:684`, `y_u 2.24 / 2.27 / 0.44–0.70 / 2.61`), and the scorecard's
`unique yield` column (`vetting-scorecard.md:604-639`). The amendment's formula restatement
(`:459-460`) is right; the numerator it multiplies is wrong.

Verdict impact: **none of the 40 verdicts flips.** Every mutator with `u < 0.50` that passed the
novelty gate on `y_u > 0` still has corrected `y_u > 0`; `ADD_LAST_VARARG` (corrected `y_u = 0`)
passes on `u = 0.539 ≥ 0.50`. `SWAP_MAP`, `REMOVE_STREAM_DISTINCT`, `CHARSET_*`, `ENV_MISSING`
had both zero before and after. The qualitative conclusion ("screening and chained-call are
complementary despite site overlap") still holds — at 0.03–0.70 real-gap survivors/kSLOC, not
0.44–2.27 — but the numbers the guide cites are wrong and `y_u` for the PIT baseline rows should
be N/A.

### F2 — MATERIAL: firm E3/KEEP on rows whose own integrity check failed

`mutator-vetting.md:697` states plainly: "the scored metrics, classification pools and verdicts
in this report are computed from the committed wide runs; the alone runs are the valid
per-mutator measurement and were not re-scored. Streaming-mutator precision/verdicts (notably
`REMOVE_CHAINED_CALL`/`_STRICT`, `FIELD_WRITES`/`_STRICT`) are therefore provisional on
composition as well as on the flags already marked." Yet:

- §14.3 (`:564-565`) and the scorecard verdict table (`vetting-scorecard.md:694-695`) print
  `REMOVE_CHAINED_CALL` and `_STRICT` as **KEEP, E3, failed gates `-`**, with no provisional
  marker. §6 defines E3 as including "stability and integrity checks clean" (`:278`), and §3's
  integrity check is exactly the per-mutator-alone diff (`:169-172`). For these rows that check
  came back dirty: `vetting-composition.json` records `REMOVE_CHAINED_CALL` on the pilot
  44 status changes out of 387 (38 `SURVIVED→KILLED`, 5 `SURVIVED→NO_COVERAGE`, 1
  `NO_COVERAGE→KILLED`), 294/387 lines moved, 387/387 blocks moved; `REMOVE_CHAINED_CALL_STRICT`
  8 changes; `REMOVE_LAST_VARARG` 3; `REMOVE_STREAM_FILTER` 1.
- Two of the 40 classified `REMOVE_CHAINED_CALL` rows are those known false survivors:
  `LegendreHighPrecisionRuleFactory.computeRule:213` ×2 (wide line 213 = method-end stamp;
  alone the mutant sits on lines 105–207 and is KILLED by `LegendreHighPrecisionTest.testCos`).
  Both are labelled REAL_GAP (defensible on the §5 rubric, but they are in the survivor pool
  only because of the stamp leak).
- Site novelty `u` is line-stamp based. For the streaming mutators the stamp is the method
  end, so `u` (and therefore the novelty gate and the corrected `y_u` numerator) is measured
  against drifted lines. The report already concedes the wide runs are invalid for "block-driven
  verdicts" (`:697`); it does not say the novelty numbers for those rows inherit the drift.
- `bradley.ADD_LAST_VARARG` carries E3/TUNE with no composition check at all: 12 mutators were
  alone-checked (`vetting-composition.json` `selected`), and `ADD_LAST_VARARG` is not among them
  although `AddLastVarargMutator` is built on `VarargMutatorBase extends AbstractFrameMutator`
  (the same WINDOW=256 buffering family the findings:20 entry names, and its twin
  `REMOVE_LAST_VARARG` was checked and moved 3/21 statuses on the pilot).
  `SCREENING_NULL`/`EMPTY`/`VOID` were not alone-checked either; they share
  `ScreeningMutatorFactory`/`ScreeningBody` whose entry-stamp fix was verified on
  `SCREENING_ZERO`/`BOOLEAN`, so that gap is much weaker, but it is still inference.

What I could check: the KEEP **direction** survives. Excluding the contaminated pilot scope,
`REMOVE_CHAINED_CALL` precision is 34/37 = 0.919 (95% CI 0.787–0.972); dropping the two known
false survivors gives 35/38 = 0.921; real gaps still span 11–12 scopes; corrected `y_u` = 0.461
> 0; `u` and the gates do not flip. So the revision is to the evidence grade/flag and the claim
"integrity checks clean", not to the verdict label — unless the row is re-scored from alone runs
(which is the honest fix per the report's own statement).

### F3 — MEDIUM: `SWAP_PARAMS` REWORK is one project's minion-crash artefact

`SWAP_PARAMS` status counts: N 4,961, 52 bad records — **all 52 in `netty/buffer-util`**
(`RUN_ERROR`, 52 of 1,376 mutants there, viability 0.9622); no other scope has any
`RUN_ERROR`/`MEMORY_ERROR`/`NON_VIABLE` for this mutator. Pooled viability is
1 − 52/4961 = **0.98952**, which fails the `≥ 0.99` pooled gate by 2.4 mutants. Excluding
`netty/buffer-util`, pooled viability is 1.000, every scope gates pass, and the verdict becomes
CONDITIONAL (`p = 0.660`, real gaps in 12 scopes, corrected `y_u = 0.700`). The report states the
figures (`:583`, `:597`) and the findings register attributes the netty records to deterministic
minion SIGSEGVs on `Unsafe`/direct-buffer code and calls the gate failure a harness artefact
(`vetting-findings.md` soundness/timeout-gate entry), but the verdict row does not carry that
qualification while the same section notes a single project never justifies DROP. The evidence
is in the committed data; the row should say the REWORK rests on crash attribution, or viability
should be computed on the non-crash denominator.

### F4 — MEDIUM: guide and prose numbers that do not reconcile with the rows

1. `mutator-vetting.md:651`: "Only `FIELD_WRITES(_STRICT)` (u 0.877/0.894), `CLOCK_EPOCH`
   (0.559), `SWAP_PARAMS` (0.407; …) and small-N rows clear `u ≥ 0.50`." `SWAP_PARAMS` has
   u = 0.407 and does **not** clear 0.50 (it passes the novelty gate via `y_u > 0`, corrected
   0.700). The same parenthesis says "its surviving real gaps are at sites PIT flags", which
   contradicts the row's own `y_u > 0`: recomputation puts 29 of 66 sampled real-gap rows at
   sites with no PIT mutant.
2. `mutator-vetting.md:682` (conditions guide, "Equivalence-prone family" row):
   "already-empty-or-zero 47 of 87 non-real screening survivors". Committed classification
   rows give: 5 screening mutators, 260 rows, 54 EQUIVALENT, 56 non-real (incl. 2
   `ENV_CONDITIONED`), of which **45** are `already-empty-or-zero` (45/54 = 83.3% of
   EQUIVALENT, 45/56 = 80.4% of non-real). 47 is the corpus-wide `already-empty-or-zero` count
   (45 screening + `REMOVE_LAST_VARARG` 1 + `CLOCK_EPOCH` 1), not the screening numerator, and
   no denominator in the committed data equal 87 (the §7-decisive row is the one the guide
   quotes).
3. `mutator-vetting.md:681`: "11 E2 (N 1–93; …)". The 11 E2 Bradley rows run N = **3–93**
   (`REMOVE_STREAM_DISTINCT` N 3 is the minimum); the N = 1 rows (`REMOVE_STREAM_LIMIT`,
   `_STRICT`, `REMOVE_STREAM_SKIP`, `_STRICT`) are E0 and already listed separately in the
   same cell.
4. `mutator-vetting.md:672`: "excluding `CLOCK_EPOCH`'s explicit-argument sites 11/11 = 1.000
   (0.741–1.000)". 11/11 (Wilson 0.741–1.000) is the **non-CLOCK** env subset
   (`CHARSET_ASCII` 3 + `CHARSET_ISO_8859_1` 3 + `ENV_MISSING` 2 + `LOCALE_TURKISH` 3). If
   only the 8 explicit-argument `REAL_GAP` rows are dropped from the 51, the share is
   41/43 = 0.953 (0.845–0.987). Both statements are defensible readings; as written the
   sentence quotes the number for a subset it does not name, and a reader removing the 8
   rows gets 0.953.

### F5 — LOW/MEDIUM: the stability metric mixes an env-changed run into every flip rate

`vetting-stability.json` / `vetting-results.json.stability` build each mutator's `(n, flips)`
over every tagged run, including `spring-framework-...-bradley-all-envalt` (minion JVM args
`-Dfile.encoding=ISO-8859-1 -Duser.language=tr -Duser.country=TR`). §3/§4 define stability on
"two identical re-runs of one scope"; §14.8 (`mutator-vetting.md:695`) lists only
`commons-math3` repeat1 and `vertx` repeat1/2. For `FIELD_WRITES` the reported n = 1,753 is
472 (math3) + 563 (spring, envalt) + 359 + 359 (vertx), and every mutator that only occurs in
spring has stability data solely from the env-changed run (`ENV_MISSING` n 1, `CHARSET_*` n 2,
`SWAP_ALL_MATCH` n 2). Recomputed excluding `envalt`: no stability gate outcome changes
(`FIELD_WRITES` 0.0269 and `_STRICT` 0.0278 still FAIL, `CLOCK_EPOCH` 0.0833 over 12 still
FAIL, all others PASS); but for `ADD_LAST_VARARG` and `REMOVE_LAST_VARARG` (E3 rows) 64 of
the 85 stability mutants come from `envalt` and only 21 from a true repeat. The input list
should be disclosed and the env-changed comparison kept out of the stability gate.

### F6 — LOW: §6 "no positive verdict from E2" vs CONDITIONAL (provisional) at E2

`SCREENING_BOOLEAN` is E2 (precision CI 0.553–0.736 straddles the E3 boundary 0.60) with
verdict `CONDITIONAL (provisional)` (`:576`, scorecard `:706`). §6 (`:296`) says
"usefulness (KEEP / CONDITIONAL) | E3 | no positive verdict from E2", while §4's evidence-grade
row (`:277`) allows an E2 "provisional verdict only". The report follows §4 and marks it
provisional consistently; the plan text should be reconciled (or the row reworded "no firm
positive verdict from E2").

## Tried and could not break it (recomputed, exact agreement)

Recomputed from raw `.jsonl.gz` / `.jsonl` with an independent script; no work-cache checkout was
read.

- **Per-mutant counts.** 28 main runs (14 scopes × bradley-all/pit-defaults) parsed; each
  run's `status_counts` and `total` equals the raw JSONL and the `vetting-runs/*.json` summary.
  All 368 cells and 40 pooled rows recomputed (N, per-status counts, viability, timeout rate,
  kill rate, survivor load, reach, site novelty) — **0 mismatches** against
  `vetting-results.json` (the only differences are PIT rows where the author correctly leaves
  site novelty `null` and my script computed 0.0).
- **Totals.** bradley-all 53,831 (K 31,205 / S 9,286 / NC 12,504 / TO 743 / other 93 =
  NON_VIABLE 4 + RUN_ERROR 81 + MEMORY_ERROR 8); pit-defaults 65,752 (K 37,231 / S 11,834 /
  NC 15,805 / TO 816 / other 66 = RUN_ERROR 50 + MEMORY_ERROR 16) — matches §14.1. kSLOC
  462.672 over 14 scopes (registry 15 entries incl. `junit-framework` 13.062, excluded).
- **Report tables §14.2 and §14.3.** Parsed the markdown and compared every cell and pooled
  count to the raw data: 28 rows × 14 scopes and 28 pooled rows, **0 mismatches**.
- **Classifications.** 1,477 rows, all `pass: first`, 1,165 REAL_GAP / 269 EQUIVALENT / 43
  ENV_CONDITIONED / 0 UNCLASSIFIABLE; precision and Wilson CI recomputed for all 36 groups —
  exact match to `vetting-results.json` (e.g. `REMOVE_CHAINED_CALL` 37/40 = 0.925, CI
  0.801–0.974; `REMOVE_LAST_VARARG` 182/236 = 0.771, 0.714–0.820; `SCREENING_NULL` 33/40 =
  0.825, 0.681–0.913); cause counts and non-real share denominators agree; `ENV_CONDITIONED`
  is never counted as equivalent (precision denominator includes it as non-real, correctly).
- **Sample protocol.** All 1,477 `vetting-sample.jsonl` rows: `sample_id` reproduces the
  documented hash of `(project, scope, set, identity, occurrence)` for 100% of rows; every row
  resolves to a record in the committed JSONL for its scope and that record is `SURVIVED`
  (0 exceptions); line/description match the record; no duplicate ids; all rows carry seed
  20261216. Every survivor pool ≤ 40 is fully sampled; every larger pool starts at 40
  (CLOCK_EPOCH 42→40); expansions: `FIELD_WRITES` 100, `_STRICT` 100, `SCREENING_BOOLEAN` 100,
  `SWAP_PARAMS` 100, `REMOVE_LAST_VARARG` 236 = its whole 236-survivor pool; 1,477 rows =
  1,041 pre-existing + 436 added in VET 10 (git `--numstat` of 779457f shows +436 in both
  sample and classifications). Stopping reasons in `vetting-results.json.sampling` are
  consistent with the Wilson-CI-straddle rule; `REMOVE_LAST_VARARG` is declared unresolved
  (CI still straddles the 0.80 KEEP floor at the exhausted pool).
- **Double-coding kappa.** Recomputed from `vetting-classifications-double.jsonl` joined on
  `sample_id`: n 104, agreement 97/104 = 0.9327, expected 0.6217, **Cohen's κ = 0.8221**,
  confusion matrix and the 7 disagreement ids match `vetting-agreement.json` exactly; ≥ 0.6
  gate passes.
- **Verdict and gate rules.** Reimplemented §4 + the 2026-12-18 amendment independently
  (evidence → REWORK (soundness/timeout/stability) → novelty FAIL → TUNE/DROP/CONDITIONAL/KEEP
  with `p_keep` 0.80, boundary 0.60, cause share 0.40): all 40 verdicts, 40 evidence grades
  and 40 failed-gate lists match `vetting-results.json`. Counts: KEEP 14 (5 Bradley + 9 PIT),
  CONDITIONAL 2, TUNE 1, REWORK 7 (4 Bradley + 3 PIT), INSUFFICIENT 16; grades E3 19, E2 16,
  E0 5 — as stated in §13.
- **Threshold calibration.** PIT DEFAULTS 12-mutator precision distribution recomputed: min
  0.800, Q1 0.925 (linear), median 0.975, max 1.000; yield (precision × survivor load)
  0.046–7.289, Q1 0.622, median 1.286, Q3 2.211 — matches Amendment 1 and §14.4. The old-rule
  counterfactual (only `SCREENING_EMPTY` KEEP at 0.975) is right. Calibration inputs are the
  pilot scope and the PIT distribution, not the Bradley verdict data; both threshold sets are
  reported.
- **PIT like-for-like.** For each of the 14 scopes the `command` lists of bradley-all and
  pit-defaults are identical after removing `--mutator-set/--jsonl/--report/--name` (same
  `--target`, `--target-tests`, `--classes`, `--tests`, `--classpath`, `--threads`, and for
  spring `--jvm-args=-Xmx1536m`); the PIT baseline covers the same 14 scopes and the site
  novelty uses per-scope PIT locations.
- **Strict vs non-strict pairs.** Recomputed survivor site sets over the committed JSONLs and
  sibling-unique sampled REAL_GAP rows: `REMOVE_CHAINED_CALL` 552/558 sites, 547 shared,
  5 base-only, 11 strict-only, sampled 37/36, unique 0 vs 1
  (`DefaultConfigurationKey.differenceKey:584`); `FIELD_WRITES` 901/873, 855/46/18, sampled
  69/80, unique 3 (`DefaultFutureListeners.add:53`, `FinalizableReferenceQueue.<init>:230`,
  `Centroid.addPoint:253`) vs 0; `REMOVE_STREAM_FILTER` 19/19 sites identical; `SORTED` 3/3
  identical; `LIMIT`/`SKIP` 0 survivor sites each — §14.5 matches exactly.
- **Screening family disjointness.** Survivor-site sets of `SCREENING_NULL/ZERO/EMPTY/BOOLEAN/VOID`
  share 0 sites (the five mutators' per-scope counts are in §14.2); the family's pairwise
  disjointness and the per-mutator precision numbers hold.
- **Env family and changed-default control.** 51 env-family rows → 41/51 ENV_CONDITIONED =
  0.804, Wilson 0.675–0.890; non-CLOCK subset 11/11 = 1.000 (0.741–1.000); `CLOCK_EPOCH`
  30 ENV / 8 REAL_GAP / 2 EQUIVALENT. `envalt` run: 4,967 mutants, identical identity
  multisets, 16/4,967 status changes, all 16 TIMED_OUT-related (11 K→TO, 4 TO→K, 1 S→TO), none
  in the env family, baseline env survivors 5, 0 flipped — matches §14.6.
- **Stability.** Recomputed all 37 per-mutator `(n, flips)` rows from the repeated JSONLs by
  canonical identity join (duplicate identities disambiguated by canonical record text):
  exact match to `vetting-stability.json` and `vetting-results.json.stability`. Repeat totals
  73/5,430 (19 K↔S, 54 TIMED_OUT-related), vertx repeat2 46/2,051 (9 K/S, 37 TO), PIT repeat1
  61/9,722 (36 K/S, 23 TO, 2 other) match §14.8.
- **Composition facts.** Quote check against `vetting-composition.json`: `REMOVE_CHAINED_CALL`
  294/387 lines moved, 387/387 blocks, 44 changes (38 S→K, 5 S→NC, 1 NC→K);
  `FIELD_WRITES` 4 changes (398/472 lines, 290/472 blocks); `_STRICT` 4; `RC_STRICT` 8;
  `REMOVE_LAST_VARARG` 3; `REMOVE_STREAM_FILTER` 1; `SCREENING_ZERO`/`BOOLEAN` identical;
  `SWAP_PARAMS` block-stable (3 timing flips) — all as stated in §14.8.
- **Evidence discipline.** No DROP issued (correctly, per the §6 "one project never justifies
  DROP" rule, since no novelty failure exists after the corrected `y_u` check either);
  INSUFFICIENT rows are never treated as drops in §14.9/the guide; every KEEP is E3; all E3
  rows have classification CIs that clear the 0.60 E3 boundary; the only E2 positive verdict
  (`SCREENING_BOOLEAN`) is marked provisional (F6).
- **Revision history cross-checks.** `git show --numstat 779457f` confirms 436 sample rows and
  436 classification rows added at VET 10; 1,477 − 436 = 1,041 as the report states.

## Falsification of the top-line verdicts

There is **no DROP verdict** among the 40 rows (the nearest are `ADD_LAST_VARARG` TUNE and
`SWAP_PARAMS` REWORK); I falsified those instead of a nonexistent DROP.

1. **Most consequential KEEP — `REMOVE_CHAINED_CALL` (KEEP, E3, p 0.925, N 5,599, 14 scopes).**
   *What would change it:* precision < 0.60, real gaps in < 2 scopes, or a gate failure.
   *Does the data carry it?* No. The only contaminated scope (pilot) holds 3 of 40 sample rows;
   removing it gives 34/37 = 0.919 (CI 0.787–0.972, still above the 0.60 floor and the 0.80
   KEEP floor); removing the 2 known false survivors gives 35/38 = 0.921; real gaps remain in
   11–12 scopes; corrected `y_u = 0.461 > 0`; `u = 0.264` and the stability/timeout/soundness
   gates pass. The KEEP label survives; what fails is E3's "integrity checks clean" and the
   absence of a provisional flag (F2), plus the quoted `y_u` (F1).
2. **Second KEEP closest to a boundary — `SCREENING_NULL` (KEEP, E3, p 0.825, N 9,713, n 40).**
   *What would change it:* 2 more `EQUIVALENT` in a 40-row draw (31/40 = 0.775 < 0.80 →
   CONDITIONAL); its 95% CI 0.681–0.913 straddles the KEEP floor and the lower bound is below
   0.80. *Does the data carry it?* Yes — 381 survivors exist and only 40 were classified; the
   sampling rule stopped because the CI clears the 0.60 E3 boundary, not the 0.80 KEEP floor.
   The 7 equivalents are `already-empty-or-zero` 6 + `unobservable-state` 1, so the point
   estimate is plausible, but KEEP at 0.825 on n = 40 is one classified label away from
   CONDITIONAL and the CI straddle is not declared on the row. The same CI-straddle note
   applies to `SCREENING_ZERO` (0.850, CI 0.709–0.929) and, below the floor, to `_STRICT`
   (0.900, CI 0.769–0.960 — lower bound below 0.80).
3. **Near-DROP replacement — `ADD_LAST_VARARG` (TUNE, E3, p 0.100).** *What would change
   TUNE to REDUNDANT/DROP:* the rule needs `p < 0.60` with **no** equivalence cause ≥ 40% of
   non-real survivors. Its dominant cause is `unobservable-state` at 35/36 = 0.972
   (CI 0.858–0.995, lower bound > 0.40, firm), so the data does not flip TUNE→DROP — unless
   the cause is judged not "tunable", which is exactly what the report's own taxonomy finding
   says (§5 has no `ignored-extra-argument` bucket; findings:80; 35 of 40 survivors are
   format/log calls whose callee discards the extra trailing argument). If a skip for ignored
   trailing arguments is not implementable, TUNE becomes DROP; the data carry the cause
   distribution and the reasons, not the feasibility verdict. Separately, `ADD_LAST_VARARG`'s
   E3 has **no** composition check at all (F2) and its corrected `y_u` is 0 (the novelty gate
   passes only on `u = 0.539`).
4. **`SWAP_PARAMS` (REWORK, E2, p 0.660).** *What would change it:* removing the single
   `netty/buffer-util` crash episode (52 `RUN_ERROR`, the only bad records for this mutator)
   raises pooled viability from 0.9895 to 1.000 → all gates pass → CONDITIONAL (p 0.660 in
   [0.60, 0.80); 12 real-gap scopes; corrected `y_u = 0.700`). The committed data carry the
   attribution (all 52 errors in one scope; findings' netty SIGSEGV probe); the verdict row
   does not (F3).

## Recomputation summary (value vs author's value)

| Quantity | Author | Recomputed | Match |
|---|---|---|---|
| Scopes / kSLOC | 14 / 462.672 | 14 / 462.672 | yes |
| bradley-all N (K/S/NC/TO/other) | 53,831 (31,205/9,286/12,504/743/93) | same | yes |
| pit-defaults N (K/S/NC/TO/other) | 65,752 (37,231/11,834/15,805/816/66) | same | yes |
| cells / pooled rows | 368 / 40 | 368 / 40 | yes |
| §14.2 cell matrix, §14.3 pooled sums | — | 28×14 + 28 rows | yes (0 diffs) |
| precision + Wilson CI, 36 groups | e.g. `.925 (.801–.974)` | same | yes |
| env-conditioned share | 41/51 = .804 (.675–.890) | same | yes |
| non-CLOCK env share | 11/11 = 1.000 (.741–1.000) | same (as the non-CLOCK subset) | yes; wording F4.4 |
| Cohen's κ (n=104) | 0.8221 | 0.8221 | yes |
| classified sample rows / seed | 1,477 / 20261216 | same | yes |
| sample rows added in VET 10 | 436 | 436 (git numstat) | yes |
| REMOVE_LAST_VARARG sample | 236 (pool exhausted) | 236 = pool | yes |
| verdicts (KEEP/ CONDITIONAL/ TUNE/ REWORK/ INSUFFICIENT) | 14/2/1/7/16 | same | yes |
| grades (E3/E2/E0) | 19/16/5 | same | yes |
| stability per-mutator rows (37) | e.g. FIELD_WRITES .0211 (37/1753) | same | yes |
| repeat totals | 73/5430, 46/2051, 61/9722 | same | yes |
| strict pairs (sites, sampled, unique) | RC 552/558, 37/36, 0/1; FW 901/873, 69/80, 3/0 | same | yes |
| envalt control | 16/4967 changed, 0/5 env survivors flipped | same | yes |
| PIT baseline commands | like-for-like | identical args 14/14 | yes |
| **unique yield `y_u`** | e.g. RC 2.241, SCREENING_NULL 0.679, SWAP_PARAMS 1.593 | 0.461, 0.226, 0.700 | **no (F1)** |
| **unique_real_gap_survivors** | RC 34/40, SCREENING_NULL 33/40, PIT 31/40 | 7/40, 11/40, 0/40 | **no (F1)** |
| **ADD_LAST_VARARG novelty `y_u`** | 0.050 | 0.000 (gate still passes on u .539) | **no (F1)** |
| guide: already-empty-or-zero screening | 47 of 87 | 45 of 54 EQUIVALENT (45/56 non-real) | **no (F4.2)** |
| guide: E2 Bradley N range | 1–93 | 3–93 | **no (F4.3)** |

## What would make this sound as stated

- Fix the per-row PIT-location lookup (`scripts/vet_score.py:847-858`), regenerate
  `vetting-results.json` / `vetting-scorecard.md`, and rewrite every `y_u` figure in §13, §14.4
  and §14.7 with the corrected values (or drop the column's PIT rows to N/A).
- Either re-score the affected rows from the alone runs, or mark the E3/firm rows that come
  from the contaminated wide runs as provisional and fail the integrity check in their row;
  run the pilot alone check for `ADD_LAST_VARARG`.
- Qualify the `SWAP_PARAMS` REWORK row with the netty crash attribution (or compute viability
  on the non-crash denominator).
- Correct the four prose/guide numbers in F4 and document `envalt` in the stability inputs
  (or exclude it from the stability gate, which changes no outcome).
- Reconcile §6's "no positive verdict from E2" with the §4 provisional-verdict allowance.
