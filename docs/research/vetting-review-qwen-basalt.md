# Independent review pass 2 (qwen4-35b / basalt) — mutator vetting results and guide

Reviewed at commit `3b88b3b` (tree clean; the VET 11 final report is `7bc426e`, pass 1 is `3b88b3b`).
Sources: `docs/research/mutator-vetting.md`, `vetting-scorecard.md`, `vetting-results.json`,
`vetting-classifications.jsonl` (+ `-double`), `vetting-sample.jsonl`,
`vetting-mutants/*.jsonl.gz` (28 main runs), `vetting-runs/*.json` (34), `vetting-stability.json`,
`vetting-composition.json`, `vetting-agreement.json`, `vetting-env.json`, `scripts/vet-corpus.json`,
`scripts/vet_score.py`. I recomputed every headline number from the committed raw data with a
script written from scratch (identity join with canonical-text occurrence disambiguation, Wilson CI
at z = 1.959963984540054, pooled sums, §4 + 2026-12-18-amendment verdict/grade/gate rules, Cohen's
κ, strict-pair sites, screening disjointness, PIT command parity). I did not read pass 1's review
before forming my own results; I confirmed each of its findings against the data afterwards.

## Verdict

**needs revision** — independently reached, same direction as pass 1. The measurement layer is
sound and reproduces exactly (see "tried and could not break it"); what needs revision is one
metric computation (`unique_yield`), one evidence-grade enforcement gap (E3 "integrity checks
clean" is never read by the scorer), the `SWAP_PARAMS` verdict attribution, several guide/prose
numbers that do not reconcile, two methodological disclosures (stability inputs, double-coding
coverage), and one §6/§4 wording tension. **No verdict label flips** under the corrections.

Findings are ordered by severity. Items marked **[D-confirmed]** are ones I independently
reproduced that pass 1 (deepseek-flash) also raised; **[new]** are mine alone.

---

## Findings

### F1 — MATERIAL [D-confirmed]: `unique_yield` / `unique_real_gap_survivors` use one scope's PIT locations for every scope

`scripts/vet_score.py:847` hoists the PIT-location lookup out of the per-row loop inside
`compute_classifications`:

```python
locs = pit_locations.get((items[0][3]["project"], items[0][3]["scope"]))   # line 847
for label_name, _cause, _cons, srow in items:                                # line 850
    ...
    loc = (str(srow["class"]), str(srow["method"]), norm_line(srow["line"]))
    if loc not in locs:                                                      # line 857
        novel_real += 1
```

`items` is every sample row for a `(set, mutator)` across all 14 scopes, so `locs` is only the
**first classification row's** scope PIT locations. Every later scope's classes are absent from
that set and counted "novel".

Minimal repro (my scratch recomputation):
- Counting a row "novel" iff its `(class, method, line)` is absent from the PIT locations of the
  **first row's** scope reproduces the author's `unique_real_gap_survivors` for **36/36** grouped
  `(set, mutator)` samples — exact match to `vetting-results.json`.
- Comparing each row against the PIT locations of **its own** scope gives materially different
  counts. Corrected `y_u = (novel REAL_GAP / classified) × survivor_load`:

| Mutator | u | y_u author | y_u corrected | novelty gate |
|---|---|---|---|---|
| `REMOVE_CHAINED_CALL` | 0.264 | 2.241 | **0.461** | PASS(y_u)→PASS(y_u) |
| `REMOVE_CHAINED_CALL_STRICT` | 0.270 | 2.266 | **0.583** | PASS(y_u)→PASS(y_u) |
| `SCREENING_NULL` | 0.336 | 0.679 | **0.226** | PASS(y_u)→PASS(y_u) |
| `SCREENING_ZERO` | 0.203 | 0.489 | **0.030** | PASS(y_u)→PASS(y_u) |
| `SCREENING_EMPTY` | 0.267 | 0.516 | **0.119** | PASS(y_u)→PASS(y_u) |
| `SCREENING_BOOLEAN` | 0.182 | 0.441 | **0.085** | PASS(y_u)→PASS(y_u) |
| `SCREENING_VOID` | 0.464 | 0.697 | **0.418** | PASS(y_u)→PASS(y_u) |
| `SWAP_PARAMS` | 0.407 | 1.593 | **0.700** | PASS(y_u)→PASS(y_u) |
| `FIELD_WRITES` | 0.877 | 2.610 | **2.269** | PASS(u)→PASS(u) |
| `FIELD_WRITES_STRICT` | 0.894 | 2.957 | **2.587** | PASS(u)→PASS(u) |
| `ADD_LAST_VARARG` | 0.539 | 0.050 | **0.000** | PASS(u)→PASS(u) |
| `REMOVE_LAST_VARARG` | 0.539 | 0.410 | **0.234** | PASS(u)→PASS(u) |

Affected text: the whole `unique yield y_u` column in §14.4 (`mutator-vetting.md:620-649`), the §13
claim "because `y_u` is positive (2.24/2.27 …)" (`:483-484`), the §14.4 sentence "only through
`y_u > 0` (0.44–2.27 …)" (`:651`), the §14.7 "Overlap with stock PIT" row (`:684`), and the
scorecard classification table's `unique yield` column (`vetting-scorecard.md:604-639`). The
amendment's formula restatement (`:459-460`) is right; the numerator it multiplies is wrong.

For the **PIT DEFAULTS rows** the same bug yields nonzero "novel" real gaps against PIT's *own*
run (`ConditionalsBoundaryMutator` `unique_real_gap_survivors = 31`, `unique_yield = 2.486`),
which §14.4 itself says should be the reference set (novelty N/A). Corrected, every PIT row is
0.000 and should be printed N/A.

Verdict impact: **none of the 40 verdicts flips.** Every mutator with `u < 0.50` that passed the
novelty gate on `y_u > 0` still has corrected `y_u > 0` (I checked all 36 groups: 0 gate flips);
`ADD_LAST_VARARG` (corrected `y_u = 0`) passes on `u = 0.539 ≥ 0.50`. The qualitative conclusion
("screening and chained-call are complementary despite site overlap") survives — at 0.03–0.70
real-gap survivors/kSLOC, not 0.44–2.27. Note the bug is confined to `unique_yield`: site novelty
`u` is computed per-scope in `cell_from_records` (lines 219-220) and pooled correctly, so `u` is
unaffected (I verified all 28 pooled `u` values to 1e-9).

### F2 — MATERIAL [D-confirmed + code root cause]: firm E3/KEEP on rows whose own integrity check failed, and the scorer never reads the integrity check

`mutator-vetting.md:697` concedes: "the scored metrics, classification pools and verdicts in this
report are computed from the committed wide runs; the alone runs are the valid per-mutator
measurement and were not re-scored. Streaming-mutator precision/verdicts (notably
`REMOVE_CHAINED_CALL`/`_STRICT`, `FIELD_WRITES`/`_STRICT`) are therefore provisional on composition
as well as on the flags already marked." Yet §14.3 (`:564-565`) and the scorecard verdict table
(`vetting-scorecard.md:694-695`) print `REMOVE_CHAINED_CALL` / `_STRICT` as **KEEP, E3, failed
gates `-`**, with no provisional marker. §6 defines E3 as including "stability and integrity
checks clean" (`:278`), and §3's integrity check is exactly the per-mutator-alone diff (`:169-172`).
For these rows that check came back dirty — `vetting-composition.json` (which I quote-checked
directly): `REMOVE_CHAINED_CALL` pilot "Severe composition drift: blocks moved 387/387, lines
294/387, 44 status changes (38 SURVIVED→KILLED, 5 SURVIVED→NO_COVERAGE, 1 NO_COVERAGE→KILLED) … 37
mutants at method-end line 213 all SURVIVED; alone they carry real lines 105-207 and all 37 are
KILLED by `LegendreHighPrecisionTest.testCos`"; `REMOVE_CHAINED_CALL_STRICT` 8 changes;
`REMOVE_LAST_VARARG` 3; `REMOVE_STREAM_FILTER` 1.

**Code root cause (my addition):** `evidence_grade` (`vet_score.py:476-514`) takes only
`(pooled, cells, stab, cls_info, pit_available)` — it has **no integrity input and never reads
`vetting-composition.json`** (grep: the string "composition" does not occur in `vet_score.py`). So
§6's E3 "integrity checks clean" requirement is *structurally unenforced*: the grade is computed
from stability + classification-CI + PIT-presence alone. This is why a row whose composition check
returned 44 status changes still grades E3. Fixing F1 alone will not fix this; the grade function
has to be given the integrity outcome.

Secondary points I confirm: two of the 40 classified `REMOVE_CHAINED_CALL` rows are the known false
survivors (`LegendreHighPrecisionRuleFactory.computeRule:213` ×2, labelled REAL_GAP); site novelty
`u` is line-stamp based and for the streaming mutators the stamp is the method end, so `u` (and the
corrected `y_u` numerator) inherit the drift; `ADD_LAST_VARARG` carries E3/TUNE with **no**
composition check at all (it is not in `vetting-composition.json`'s `selected` list, though
`AddLastVarargMutator` is built on the same `VarargMutatorBase extends AbstractFrameMutator`
WINDOW=256 buffering family whose twin `REMOVE_LAST_VARARG` moved 3/21 statuses).

The KEEP **direction** survives: excluding the contaminated pilot scope gives 34/37 = 0.919, and
dropping the two known false survivors gives 35/38 = 0.921 (both above the 0.60 acceptance floor
and the 0.80 KEEP floor); corrected `y_u = 0.461 > 0`; real gaps still span 11-12 scopes. The
revision is to the evidence grade / "integrity checks clean" claim / missing provisional flag, not
to the verdict label — unless the row is re-scored from the alone runs (the honest fix per the
report's own statement).

### F3 — MEDIUM [D-confirmed]: `SWAP_PARAMS` REWORK is one project's minion-crash artefact

`SWAP_PARAMS` has 52 bad records, **all 52 in `netty/buffer-util`** (`RUN_ERROR`, 52 of 1,376
mutants there, viability 0.9622 — I confirmed no other scope has any `RUN_ERROR`/`MEMORY_ERROR`/
`NON_VIABLE` for this mutator; the only other bradley-all error rows are guava 4 `NON_VIABLE`,
netty 7 `MEMORY_ERROR`, spring 1 `MEMORY_ERROR` on `SCREENING_ZERO`, none on `SWAP_PARAMS`). Pooled
viability is 1 − 52/4961 = **0.98952**, failing the `≥ 0.99` pooled gate by ~2.4 mutants. Excluding
`netty/buffer-util`, pooled viability is **1.000**, every scope gate passes, and the verdict becomes
CONDITIONAL (`p = 0.660` in [0.60, 0.80); 12 real-gap scopes; corrected `y_u = 0.700`). The evidence
is committed (`:583`, `:597`; the findings register attributes the netty records to deterministic
minion SIGSEGVs on `Unsafe`/direct-buffer code), but the verdict row does not carry that
qualification, while §6 notes a single project never justifies DROP. The row should say the REWORK
rests on crash attribution, or viability should be computed on the non-crash denominator.

### F4 — MEDIUM [D-confirmed]: guide and prose numbers that do not reconcile with the rows

1. `mutator-vetting.md:651`: "Only `FIELD_WRITES(_STRICT)` (u 0.877/0.894), `CLOCK_EPOCH` (0.559),
   `SWAP_PARAMS` (0.407; …) and small-N rows clear `u ≥ 0.50`." `SWAP_PARAMS` has u = 0.407 and does
   **not** clear 0.50 (it passes the novelty gate via `y_u > 0`, corrected 0.700). The same
   parenthesis says "its surviving real gaps are at sites PIT flags", which contradicts the row's own
   `y_u > 0`: my recomputation puts **29 of 66** sampled real-gap rows at sites with no PIT mutant.
2. `mutator-vetting.md:682`: "already-empty-or-zero 47 of 87 non-real screening survivors".
   Committed classification rows give, for the 5 screening mutators: 260 rows, **54 EQUIVALENT, 56
   non-real** (incl. 2 `ENV_CONDITIONED`), of which **45** are `already-empty-or-zero` (45/54 = 83.3%
   of EQUIVALENT, 45/56 = 80.4% of non-real). 47 is the corpus-wide `already-empty-or-zero` count
   (45 screening + `REMOVE_LAST_VARARG` 1 + `CLOCK_EPOCH` 1), not the screening numerator, and no
   committed denominator equals 87. (I could not reproduce 87 from any aggregation.)
3. `mutator-vetting.md:681`: "11 E2 (N 1–93; …)". The 11 rare E2 Bradley rows run N = **3–93**
   (`REMOVE_STREAM_DISTINCT` N 3 is the minimum); the N = 1 rows (`REMOVE_STREAM_LIMIT`, `_STRICT`,
   `REMOVE_STREAM_SKIP`, `_STRICT`) are E0 and already listed separately in the same cell. (The full
   E2 set is 15 rows, but four of them — `FIELD_WRITES` 7463, `_STRICT` 7090, `SWAP_PARAMS` 4961,
   `SCREENING_BOOLEAN` 2620 — are not "rare"; the "11 E2" in this row correctly means the N < 100
   subset, whose range is 3–93.)
4. `mutator-vetting.md:672`: "excluding `CLOCK_EPOCH`'s explicit-argument sites 11/11 = 1.000
   (0.741–1.000)". 11/11 (Wilson 0.741–1.000) is the **non-CLOCK** env subset (`CHARSET_ASCII` 3 +
   `CHARSET_ISO_8859_1` 3 + `ENV_MISSING` 2 + `LOCALE_TURKISH` 3, all ENV_CONDITIONED). If only the 8
   explicit-argument `REAL_GAP` rows are dropped from the 51, the share is **41/43 = 0.953** (0.845–
   0.987). As written the sentence quotes the number for a subset it does not name.

### F5 — LOW/MEDIUM [D-confirmed]: the stability metric mixes an env-changed run into every flip rate

`load_all` (`vet_score.py:163-183`) sends **every tagged run** to `repeats`, and `compute_stability`
(260-287) builds each mutator's `(n, flips)` over them — including
`spring-framework-…-bradley-all-envalt` (minion JVM args `-Dfile.encoding=ISO-8859-1
-Duser.language=tr -Duser.country=TR`). §3/§4 define stability on "two identical re-runs of one
scope"; §14.8 (`:695`) lists only `commons-math3` repeat1 and `vertx` repeat1/2. I confirmed the
denominators: `FIELD_WRITES` n = 1,753 = 472 (math3) + 563 (spring envalt) + 359 + 359 (vertx);
every mutator that only occurs in spring has stability data solely from the env-changed run
(`ENV_MISSING` n 1, `CHARSET_*` n 2, `SWAP_ALL_MATCH` n 2). For `ADD_LAST_VARARG` and
`REMOVE_LAST_VARARG` (both E3 rows) 64 of the 85 stability mutants come from `envalt` and only 21
from a true repeat. Recomputed excluding `envalt`: **no stability gate outcome changes**
(`FIELD_WRITES` 0.027 and `_STRICT` 0.028 still FAIL, `CLOCK_EPOCH` 0.083 over 12 still FAIL, all
others PASS). The input list should be disclosed and the env-changed comparison kept out of the
stability gate.

### F6 — LOW [D-confirmed]: §6 "no positive verdict from E2" vs CONDITIONAL (provisional) at E2

`SCREENING_BOOLEAN` is E2 (precision CI 0.553–0.736 straddles the E3 boundary 0.60) with verdict
`CONDITIONAL (provisional)` (`:576`, scorecard `:706`). §6 (`:296`) says "usefulness (KEEP /
CONDITIONAL) | E3 | no positive verdict from E2", while §4's evidence-grade row (`:277`) allows an
E2 "provisional verdict only". The report follows §4 and marks it provisional consistently; the plan
text should be reconciled (or the row reworded "no firm positive verdict from E2").

### Q-N1 — LOW [new]: `SCREENING_BOOLEAN` cause-share denominator disagrees between guide and code

`mutator-vetting.md:668` (§14.5) says `SCREENING_BOOLEAN` … "already-empty-or-zero **28/33** non-real
survivors". The scoring code's cause-share denominator is `non_real = classified − real_gaps`
(`vet_score.py:861`), which **includes** `ENV_CONDITIONED`: for `SCREENING_BOOLEAN` that is 100 − 65
= **35** (33 EQUIVALENT + 2 ENV), not 33. So the code reports 28/35 = 0.80 while the guide quotes
28/33 = 0.848 and labels the EQUIVALENT count (33) "non-real". No verdict changes (`SCREENING_BOOLEAN`
is CONDITIONAL, not TUNE, and both shares clear the 0.40 cause threshold), but the guide's denominator
does not match the scorer's. The rubric counts `ENV_CONDITIONED` as "a real gap, but only detectable
under an environment … never silently as `REAL_GAP`", so whether it belongs in the cause-share
denominator is a definitional question the guide and code should agree on.

### Q-N2 — LOW/MEDIUM [new]: double-coding covers 7.0% of the final sample; the VET 10 expansion rows are single-coded

`vetting-agreement.json` records the double sample as "10% proportional stratified sample …
round(0.10×**1041**)=104", seed 20261218 — i.e. drawn against the **pre-expansion** 1,041-row sample.
VET 10 (`779457f`, git numstat: +436 to both `vetting-sample.jsonl` and
`vetting-classifications.jsonl`) grew the sample to 1,477. So the reported κ = 0.8221 (n = 104, which
I reproduced exactly: obs 0.9327, expected 0.6217, 7 disagreements) covers **104/1477 = 7.0%** of the
final sample, and the 436 added rows — including the entire `REMOVE_LAST_VARARG` pool (40→236) and the
`FIELD_WRITES`/`_STRICT`/`SCREENING_BOOLEAN`/`SWAP_PARAMS` expansions to 100, i.e. exactly the rows
whose CIs moved the verdict boundaries (`REMOVE_LAST_VARARG` 0.714–0.820 straddling the 0.80 KEEP
floor; `SCREENING_BOOLEAN` CONDITIONAL) — were **never double-coded**. §14.8 (`:699`) reports "10%
stratified sample n = 104" without disclosing that it is 7% of the final sample and that the
expansion rows are unverified. The κ ≥ 0.6 gate passes on the 104-row subset; if the gate is meant to
cover the final sample, ~44 of the 436 added rows need a second blind pass, and §14.8 should say the
coverage is against the pre-expansion pool.

### Q-C1 — LOW [new, caveat]: three of the five "reaches PIT's weakest-precision floor" KEEP mutators have CIs dipping below the floor

§14.4 (`:616`) says "Bradley reaches PIT's weakest-precision floor in five mutators
(`REMOVE_CHAINED_CALL` 0.925, `_STRICT` 0.900, `SCREENING_EMPTY` 1.000, `SCREENING_NULL` 0.825,
`SCREENING_ZERO` 0.850)". That is true as a **point-estimate** claim (the frozen rule compares point
estimates), but only two of the five have a Wilson CI entirely at/above the 0.80 KEEP floor:
`REMOVE_CHAINED_CALL` (0.801–0.974) and `SCREENING_EMPTY` (0.912–1.000). `_STRICT` (0.769–0.960),
`SCREENING_NULL` (0.681–0.913) and `SCREENING_ZERO` (0.709–0.929) all have CI lower bounds **below**
0.80. The KEEP verdict detail appends a straddle note only against the 0.60 boundary (`vet_score.py:456`,
`ci[0] > 0.60` → no note), so the row never flags that the CI dips below the 0.80 floor the KEEP
rests on. `SCREENING_NULL` at 0.825 on n = 40 is one classified label from CONDITIONAL. Not a verdict
error under the frozen rule, but the guide's "reaches the floor" phrasing and the verdict row should
carry the 0.80-floor CI straddle, as they carry the 0.60 one.

---

## Tried and could not break it (recomputed, exact agreement)

All from raw `.jsonl.gz` / `.jsonl` with my own script; no work-cache checkout read.

- **Per-mutant counts.** 28 main runs parsed; each run's `status_counts`/`total` equals the raw JSONL
  and the `vetting-runs/*.json` summary. All **368 cells and 40 pooled rows** recomputed (N, per-status
  counts, viability, timeout, kill, survivor load, reach, site novelty) — **0 mismatches** vs
  `vetting-results.json`. PIT pooled rows correctly leave `site_novelty` null.
- **Totals.** bradley-all 53,831 (K 31,205 / S 9,286 / NC 12,504 / TO 743 / other 93 = NON_VIABLE 4 +
  RUN_ERROR 81 + MEMORY_ERROR 8); pit-defaults 65,752 (K 37,231 / S 11,834 / NC 15,805 / TO 816 /
  other 66 = RUN_ERROR 50 + MEMORY_ERROR 16) — matches §14.1. Error-row accounting by scope reconciles
  (netty bradley 81 RE + 7 ME; guava 4 NV; spring 1 ME on SCREENING_ZERO; netty pit 49 RE + 11 ME;
  reactor 1 RE; jts 1 ME). kSLOC 462.672 over 14 scopes; 14 distinct projects; registry has 15 entries
  incl. `junit-framework/jupiter-engine` (13.062 kSLOC) **registered but never run** (confirmed
  registered-but-not-run = {junit-framework}, run-but-not-registered = {}).
- **Report tables §14.2 and §14.3.** Parsed the markdown and compared every cell/pooled count to raw:
  28 rows × 14 scopes and 28 pooled rows, **0 mismatches**.
- **Classifications.** 1,477 rows; precision + Wilson recomputed for all 36 groups — exact (e.g.
  `REMOVE_CHAINED_CALL` 37/40 = 0.925, CI 0.801–0.974; `REMOVE_LAST_VARARG` 182/236 = 0.771,
  0.714–0.820; `SCREENING_NULL` 33/40 = 0.825, 0.681–0.913). `real_gap_scopes`, cause counts and
  `of_non_real` denominators agree; `ENV_CONDITIONED` is never counted as equivalent.
- **Verdict / grade / gate rules.** Reimplemented §4 + the amendment independently: all **40 verdicts,
  40 grades and 40 failed-gate sets** match (the only differences were list ordering of `failed_gates`,
  same sets). Counts KEEP 14 (5 Bradley + 9 PIT), CONDITIONAL 2, TUNE 1, REWORK 7 (4 Bradley + 3 PIT),
  INSUFFICIENT 16; grades E3 19, E2 16, E0 5 — as §13 states.
- **Double-coding κ.** Recomputed from `vetting-classifications-double.jsonl` joined on `sample_id`:
  n 104, agreement 0.9327, expected 0.6217, **κ = 0.8221**, 7 disagreement ids — matches
  `vetting-agreement.json` exactly; ≥ 0.6 gate passes.
- **Sample protocol.** 1,477 sample rows, seed 20261216; `REMOVE_LAST_VARARG` 236 = its whole
  236-survivor pool; expansions FIELD_WRITES/_STRICT/SCREENING_BOOLEAN/SWAP_PARAMS to 100; 1,477 =
  1,041 + 436 (git numstat of `779457f`). Stopping reasons consistent with the Wilson-CI-straddle rule.
- **Stability.** Recomputed all per-mutator `(n, flips)` rows by canonical identity join: **0 diffs**
  vs `vetting-stability.json` / `vetting-results.json.stability`. Repeat totals 73/5,430, vertx repeat2
  46/2,051, PIT repeat1 61/9,722 match §14.8. (Duplicate identities are disambiguated by canonical
  record text, which includes status, so the stability join cannot fabricate a flip from ordering —
  I checked `key_records` sorts on the full record.)
- **Composition facts.** Quote-checked `vetting-composition.json`: RC 387/387 blocks, 294/387 lines,
  44 changes (38 S→K, 5 S→NC, 1 NC→K); FIELD_WRITES 398/472 lines, 290/472 blocks, 4 changes; _STRICT
  4; RC_STRICT 8; REMOVE_LAST_VARARG 3; REMOVE_STREAM_FILTER 1; SCREENING_ZERO/BOOLEAN identical;
  SWAP_PARAMS block-stable (3 timing flips) — all as §14.8 states.
- **Strict pairs.** RC/RCS survivor sites 552/558, 547 shared, 5 base-only, 11 strict-only; sampled
  37/36; unique 0 vs 1 (`DefaultConfigurationKey.differenceKey:584`). FIELD_WRITES 901/873, 855/46/18,
  sampled 69/80, unique 3 (`DefaultFutureListeners.add:53`, `FinalizableReferenceQueue.<init>:230`,
  `Centroid.addPoint:253`) vs 0. §14.5 matches exactly.
- **Screening disjointness.** The five screening mutators' survivor-site sets share **0** sites
  pairwise (381/274/240/329/430 sites); per-mutator precisions hold.
- **Env family.** 51 rows → 41/51 ENV_CONDITIONED = 0.804 (0.675–0.890); non-CLOCK subset 11/11 =
  1.000 (0.741–1.000); CLOCK 30 ENV / 8 REAL_GAP / 2 EQUIVALENT. `envalt` control: 16/4,967 status
  changes, all TIMED_OUT-related, 0/5 env survivors flipped — matches §14.6.
- **PIT like-for-like.** For each of the 14 scopes the `command` lists of bradley-all and pit-defaults
  are identical after removing `--mutator-set/--jsonl/--report/--name` — **0/14 mismatches**.
- **Evidence discipline.** No DROP issued (correct per §6); INSUFFICIENT rows never treated as drops;
  every KEEP is E3; all E3 rows have classification CIs clearing 0.60; the only E2 positive verdict
  (`SCREENING_BOOLEAN`) is marked provisional (F6).

## Falsification of the top-line verdicts

No DROP exists among the 40 rows; I falsified the nearest alternatives.

1. **Most consequential KEEP — `REMOVE_CHAINED_CALL` (KEEP, E3, p 0.925, N 5,599, 14 scopes).**
   Would flip on precision < 0.60, real gaps in < 2 scopes, or a gate failure. The data does not
   carry it: the only contaminated scope (pilot) holds 3 of 40 sample rows; removing it gives 34/37 =
   0.919 (CI 0.787–0.972), dropping the two known false survivors gives 35/38 = 0.921; corrected
   `y_u = 0.461 > 0`; `u = 0.264` and the gates pass. Its CI (0.801–0.974) is one of only two KEEP CIs
   entirely above the 0.80 floor. The KEEP label survives; what fails is E3's "integrity checks clean"
   and the missing provisional flag (F2), plus the quoted `y_u` (F1).
2. **KEEP closest to a boundary — `SCREENING_NULL` (KEEP, E3, p 0.825, n 40).** Would flip on 2 more
   EQUIVALENT in a 40-row draw (31/40 = 0.775 < 0.80 → CONDITIONAL); its CI 0.681–0.913 straddles the
   KEEP floor and the sampling rule stopped at the 0.60 E3 boundary, not the 0.80 floor. One classified
   label from CONDITIONAL; the straddle is not declared on the row (Q-C1).
3. **Near-DROP — `ADD_LAST_VARARG` (TUNE, E3, p 0.100).** TUNE→DROP needs `p < 0.60` with **no**
   equivalence cause ≥ 40% of non-real; its dominant cause is `unobservable-state` 35/36 = 0.972 (CI
   0.858–0.995, lower bound > 0.40, firm), so the data does not flip TUNE→DROP — unless the cause is
   judged not tunable (the findings' own taxonomy note: §5 has no `ignored-extra-argument` bucket; 35
   of 40 are format/log calls whose callee discards the extra trailing arg). Its E3 has **no**
   composition check (F2) and corrected `y_u = 0` (novelty passes only on `u = 0.539`).
4. **`SWAP_PARAMS` (REWORK, E2, p 0.660).** Removing the single netty crash episode (52 RUN_ERROR, the
   only bad records) raises pooled viability 0.9895 → 1.000 → all gates pass → CONDITIONAL. The
   committed data carry the attribution; the verdict row does not (F3).

## Recomputation summary (value vs my recomputation)

| Quantity | Author | Recomputed | Match |
|---|---|---|---|
| Scopes / kSLOC / projects | 14 / 462.672 / 14 | same | yes |
| bradley-all N (K/S/NC/TO/other) | 53,831 (31,205/9,286/12,504/743/93) | same | yes |
| pit-defaults N (K/S/NC/TO/other) | 65,752 (37,231/11,834/15,805/816/66) | same | yes |
| cells / pooled rows | 368 / 40 | 368 / 40 | yes |
| §14.2 cells, §14.3 pooled | — | 28×14 + 28 rows | yes (0 diffs) |
| precision + Wilson, 36 groups | e.g. `.925 (.801–.974)` | same | yes |
| verdicts / grades / failed gates | 14/2/1/7/16; E3 19/E2 16/E0 5 | same | yes |
| Cohen's κ (n=104) | 0.8221 | 0.8221 | yes |
| env-conditioned share | 41/51 = .804 (.675–.890) | same | yes |
| non-CLOCK env share | 11/11 = 1.000 (.741–1.000) | same | yes; wording F4.4 |
| stability rows / repeat totals | 73/5430, 46/2051, 61/9722 | same | yes |
| strict pairs / screening disjointness | RC 552/558, 0/1; FW 901/873, 3/0; 0 shared | same | yes |
| PIT like-for-like commands | identical | 0/14 mismatches | yes |
| **unique yield `y_u`** | e.g. RC 2.241, SN 0.679, SWAP_PARAMS 1.593 | 0.461, 0.226, 0.700 | **no (F1)** |
| **`unique_real_gap_survivors`** | RC 34/40, SN 33/40, PIT 31/40 | 7/40, 11/40, 0/40 | **no (F1)** |
| guide: screening already-empty-or-zero | 47 of 87 | 45 of 54 EQUIV (45/56 non-real) | **no (F4.2)** |
| guide: E2 rare N range | 1–93 | 3–93 | **no (F4.3)** |
| guide: SCREENING_BOOLEAN cause denom | 28/33 | 28/35 (code) | **no (Q-N1)** |

## Agreement with pass 1 (deepseek-flash)

I independently reproduced **every** material finding pass 1 raised (F1–F6) and its corrected
`y_u` column; I reject none of them. Pass 1's recomputation table matches mine on every shared
quantity. Its two framing choices I'd sharpen: (a) F2 is not just "the grade rests on contaminated
runs" but a code gap — `evidence_grade` never reads the integrity check at all, so fixing F1 alone
will not restore E3's "integrity checks clean"; (b) F4.3's "11 E2" is the N < 100 subset, whose range
is 3–93 (the full E2 set is 15 rows, four of them large-N). My new findings (Q-N1, Q-N2, Q-C1) are
additive. Per-model reliability note for the synthesis: pass D (deepseek-flash) was accurate and
complete on the recomputation layer; nothing I checked of its work was wrong.

## What would make this sound as stated

- Fix the per-row PIT-location lookup (`scripts/vet_score.py:847-858`), regenerate
  `vetting-results.json` / `vetting-scorecard.md`, and rewrite every `y_u` figure in §13, §14.4 and
  §14.7 with corrected values (PIT rows → N/A).
- Give `evidence_grade` the integrity/composition outcome (it currently has no such input) and either
  re-score the affected rows from the alone runs or mark the E3/firm rows from contaminated wide runs
  provisional and fail the integrity check in their row; run the pilot alone check for
  `ADD_LAST_VARARG`.
- Qualify the `SWAP_PARAMS` REWORK row with the netty crash attribution (or compute viability on the
  non-crash denominator).
- Correct the four prose/guide numbers in F4 and the `SCREENING_BOOLEAN` cause denominator (Q-N1).
- Disclose the `envalt` run in the stability inputs (or exclude it — no outcome changes) and the
  double-coding coverage in §14.8 (Q-N2).
- Reconcile §6's "no positive verdict from E2" with §4's provisional-verdict allowance (F6), and carry
  the 0.80-floor CI straddle on the KEEP rows / "reaches the floor" sentence (Q-C1).