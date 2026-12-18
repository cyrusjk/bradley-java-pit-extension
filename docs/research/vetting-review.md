# Multi-model review synthesis — mutator vetting results and guide

Synthesis of the independent review passes over the VET 11 report (`mutator-vetting.md`,
`vetting-results.json`, `vetting-scorecard.md`, the classification/sample files and the
committed run JSONL) at commit `b195f08` (VET 11 report `7bc426e`). I did not write the
code, the report or any pass review. Every accepted finding below was re-derived from the
committed data or source with a fresh script; a finding is accepted only where that check
reproduced it.

## Passes in scope

| Pass | Model | Artefact | Present |
|---|---|---|---|
| D | deepseek-flash | `vetting-review-deepseek-flash.md` (commit `3b88b3b`) | yes |
| Q | qwen4-35b / basalt | `vetting-review-qwen-basalt.md` (commit `dd846e8`) | yes |
| G | glm-5.3:free (OmniRoute) | `vetting-review-glm53-free.md` | **no file, not in git** |
| N | nemotron-3-ultra:free (OmniRoute) | `vetting-review-nemotron-free.md` (commit `b195f08`) | yes, but **not independent** |

Two scope facts change how the panel's agreement should be read:

1. **Pass G produced no artefact.** Task `t_892f3ad3` reported success with the path
   `docs/research/vetting-review-glm53-free.md`, but no such file exists on disk or in git
   history (`git log --all -- docs/research/` has no entry; filesystem search finds only the
   other three). Pass G's findings are therefore unavailable, and the G column below is
   "not tested", not "absent". No claim in this review rests on pass G.
2. **Pass N is a near-verbatim copy of pass Q, not an independent pass.** Diffing the two
   files after stripping the bracket tags leaves almost every paragraph identical
   (same line numbers, same quoted numbers, same wording, including Q's three
   "new" findings re-labelled `[P2-confirmed]`). N's own text claims "I did not read
   pass 1/2/3 review files before forming my own results", and N's "Agreement" section
   lists Q's findings (`Q-N1`/`Q-N2`/`Q-C1`, and the `evidence_grade` root cause) as
   "my additions over pass 2". The copy is mechanical (labels `P2`→`P1–3`, commit line
   `dd846e8` added, one section rewritten). N's independence claim is **rejected**; N adds
   no finding Q did not raise. Effectively the panel has two independent passes (D, Q).

## Findings merge table

Severity in the first column is my own, after verification. Provenance: D = deepseek-flash,
Q = qwen4-35b, G = glm-5.3:free (no artefact), N = nemotron-3-ultra:free. "not tested" means
the pass did not raise it; it does not mean the pass disproved it.

| # | Finding | D | Q | G | N | Verified |
|---|---|---|---|---|---|---|
| S1 | `unique_yield` / `unique_real_gap_survivors` are computed against the PIT locations of the first sample row's scope for every scope (`vet_score.py:847-858`); every `y_u` in the report/scorecard/guide is wrong (2×–16×) and PIT rows show non-zero uniqueness | F1 | F1 | not tested | F1 (=Q) | **verified** |
| S2 | Firm E3/KEEP on rows whose own integrity (composition) check failed; `evidence_grade` never reads the integrity outcome, so §6's E3 "integrity checks clean" is structurally unenforced | F2 | F2 (+ code root cause) | not tested | F2 (=Q) | **verified** |
| S3 | `SWAP_PARAMS` REWORK rests on 52 `RUN_ERROR` records, all in `netty/buffer-util`; without them all gates pass and the verdict is CONDITIONAL. The verdict row does not carry the attribution | F3 | F3 | not tested | F3 (=Q) | **verified** |
| S4 | Four guide/prose numbers do not reconcile with the committed rows (SWAP_PARAMS `u` 0.407 listed as clearing `u ≥ 0.50` and as "real gaps at sites PIT flags"; "already-empty-or-zero 47 of 87" screening survivors; "11 E2 N 1–93"; "excluding CLOCK_EPOCH explicit-argument sites 11/11") | F4 (4 sub-items) | F4 (same 4) | not tested | F4 (=Q) | **verified** |
| S5 | Stability flip rates include the env-changed `spring-framework … envalt` run in the denominators; §14.8 lists only the true repeats | F5 | F5 | not tested | F5 (=Q) | **verified** |
| S6 | §6 "no positive verdict from E2" contradicts §4's "E2 provisional verdict only" for `SCREENING_BOOLEAN` CONDITIONAL (provisional) at E2 | F6 | F6 | not tested | F6 (=Q) | **verified** |
| S7 | `SCREENING_BOOLEAN` cause-share denominator differs between guide (28/33, EQUIVALENT only) and scorer (28/35, `classified − REAL_GAP`, which includes the 2 `ENV_CONDITIONED` rows) | not tested | Q-N1 | not tested | Q-N1 (=Q) | **verified** |
| S8 | Double-coding κ (n = 104) was drawn on the pre-expansion 1,041-row sample; it covers 104/1,477 = 7.0% of the final sample and none of the 436 VET 10 expansion rows was double-coded; §14.8 does not disclose this | not tested | Q-N2 | not tested | Q-N2 (=Q) | **verified** |
| S9 | Three of the five "reaches PIT's weakest-precision floor" KEEP mutators have Wilson CIs whose lower bound is below the 0.80 KEEP floor (`_STRICT` 0.769, `SCREENING_NULL` 0.681, `SCREENING_ZERO` 0.709); verdict rows flag only the 0.60 straddle | noted in falsification §2 (`SCREENING_NULL` straddle) | Q-C1 | not tested | Q-C1 (=Q) | **verified** |
| P1 | Pass G produced no deliverable; pass N is a copy of pass Q and its independence claim is false (process finding, not an app finding) | — | — | — | — | **verified** |

Explicit disagreements between passes: none on the substance of S1–S9 — Q reproduced every
D finding and D raised nothing Q rejected; N's only differences are provenance claims that
the evidence contradicts (P1). Sub-item disagreements are clarifications, not conflicts:
Q sharpened S2 with the code root cause (`evidence_grade` has no integrity input) and
sharpened S4.3 by noting the full E2 set is 15 rows of which the 11 rare ones run N 3–93;
both sharpenings verified below. No finding from D, Q or N was rejected as false.

## Verified findings — evidence

**S1 — `unique_yield` wrong for every scope-marked group.** `scripts/vet_score.py:847`
hoists `locs = pit_locations.get((items[0][3]["project"], items[0][3]["scope"]))` out of the
per-row loop, so only the first classification row's scope is consulted for all 14 scopes.
My independent script reproduced the author's `unique_real_gap_survivors` **exactly
(36/36 groups)** by using the first row's scope, and got different counts using each row's
own scope:

| Mutator | n | sampled REAL_GAP | novel (own scope) | novel (author/1st scope) | y_u correct | y_u author |
|---|---|---|---|---|---|---|
| `REMOVE_CHAINED_CALL` | 40 | 37 | 7 | 34 | 0.461 | 2.241 |
| `REMOVE_CHAINED_CALL_STRICT` | 40 | 36 | 9 | 35 | 0.583 | 2.266 |
| `SCREENING_BOOLEAN` | 100 | 65 | 12 | 62 | 0.085 | 0.441 |
| `SCREENING_EMPTY` | 40 | 40 | 9 | 39 | 0.119 | 0.516 |
| `SCREENING_NULL` | 40 | 33 | 11 | 33 | 0.226 | 0.679 |
| `SCREENING_VOID` | 40 | 32 | 18 | 30 | 0.418 | 0.697 |
| `SCREENING_ZERO` | 40 | 34 | 2 | 33 | 0.030 | 0.489 |
| `ADD_LAST_VARARG` | 40 | 4 | 0 | 3 | 0.000 | 0.050 |
| `REMOVE_LAST_VARARG` | 236 | 182 | 103 | 180 | 0.234 | 0.410 |
| `FIELD_WRITES` | 100 | 69 | 60 | 69 | 2.269 | 2.610 |
| `FIELD_WRITES_STRICT` | 100 | 80 | 70 | 80 | 2.587 | 2.957 |
| `SWAP_PARAMS` | 100 | 66 | 29 | 66 | 0.700 | 1.593 |
| `CLOCK_EPOCH` | 40 | 8 | 7 | 8 | 0.028 | 0.032 |
| `REMOVE_STREAM_FILTER` / `_STRICT` | 22 | 21 | 3 | 5 | 0.020 | 0.033 |
| `REMOVE_STREAM_SORTED` / `_STRICT` | 3 | 3 | 1 | 2 | 0.012 | 0.025 |
| every PIT DEFAULTS group | — | — | 0 | >0 | N/A | e.g. 2.486 |

No verdict or gate flips: every group that passed the novelty gate on `y_u > 0` still has
corrected `y_u > 0`, and `ADD_LAST_VARARG` (corrected `y_u = 0`) passes on `u = 0.539`.
Affected text is the `y_u` column in `mutator-vetting.md:620-649`, `:483-484`, `:651`, `:684`
and `vetting-scorecard.md:602-639`. The site-novelty `u` column is computed per scope
(`cell_from_records`) and is unaffected.

**S2 — E3/KEEP on a dirty integrity check.** `evidence_grade(pooled, cells, stab, cls_info,
pit_available)` (`vet_score.py:476-514`) has no integrity input; `grep composition
vet_score.py` = 0 matches. In `vetting-results.json`,
`bradley.REMOVE_CHAINED_CALL` and `_STRICT` are `{grade: E3, verdict: KEEP, failed_gates: [],
provisional: False}` while `vetting-composition.json` records for `REMOVE_CHAINED_CALL`
pilot: blocks moved 387/387, lines 294/387, 44 status changes (38 SURVIVED→KILLED, 5
SURVIVED→NO_COVERAGE, 1 NO_COVERAGE→KILLED) — the §3 per-mutator-alone integrity check that
§6 (`mutator-vetting.md:278`) requires to be clean for E3. `vetting-composition.json`'s
`selected` list has 12 mutators and does **not** include `ADD_LAST_VARARG`, whose
`AddLastVarargMutator` uses `VarargMutatorBase extends AbstractFrameMutator`
(`WINDOW = 256`) — the same buffering family as its twin `REMOVE_LAST_VARARG`, which the
composition check selected and found 3 status changes on. KEEP direction still holds
(34/37 = 0.919 excluding the pilot scope; corrected `y_u = 0.461 > 0`).

**S3 — SWAP_PARAMS REWORK from one project's crash episode.** Counting the committed
`bradley.SWAP_PARAMS` records across all 14 scopes: K 2,641 / S 1,117 / NC 1,091 / TO 60 /
RUN_ERROR 52, and **all 52 RUN_ERROR are in `netty/buffer-util`** (0 bad records in the other
13 scopes). Pooled viability = 1 − 52/4,961 = 0.98952, just below the 0.99 gate. The netty
buffer/Unsafe crash episode is already attributed in `vetting-findings.md` ("Minion abnormal
exits … netty buffer-util"), but the scorecard verdict row (`vetting-scorecard.md:713`) shows
only the gate failure. Without netty, all gates pass and the verdict is CONDITIONAL
(p 0.660).

**S4 — four unreconciled guide numbers.**
- S4.1 `mutator-vetting.md:651`: `SWAP_PARAMS` has u = 0.407 and does not clear 0.50; the
  same sentence says its surviving real gaps are at sites PIT flags, but 29/66 sampled
  REAL_GAP rows sit at sites with no PIT mutant (my own-scope count = 29).
- S4.2 `mutator-vetting.md:682`: screening classification rows are 260 (204 REAL_GAP / 54
  EQUIVALENT / 2 ENV_CONDITIONED); `already-empty-or-zero` is 45 (45/54 = 83.3 % of
  EQUIVALENT, 45/56 = 80.4 % of non-real). 47 is the corpus-wide count (45 screening + 1
  `REMOVE_LAST_VARARG` + 1 `CLOCK_EPOCH`); no committed aggregation yields a denominator 87.
- S4.3 `mutator-vetting.md:681`: the 11 rare E2 Bradley rows run N 3–93 (minimum
  `REMOVE_STREAM_DISTINCT` N 3); the N = 1 rows are the four `REMOVE_STREAM_LIMIT/SKIP`
  E0 rows listed in the same cell.
- S4.4 `mutator-vetting.md:672`: 11/11 (0.741–1.000) is the non-`CLOCK_EPOCH` env subset
  (3+3+2+3 all ENV_CONDITIONED). Dropping only `CLOCK_EPOCH`'s 8 explicit-argument REAL_GAP
  rows from 51 gives 41/43 = 0.953 (0.845–0.987).

**S5 — stability denominators include `envalt`.** `load_all` sends every tagged run into
`repeats`, and the committed `spring-framework-core-util-env-io-convert-bradley-all-envalt`
run (tag `envalt`, minion `-Xmx1536m,-Dfile.encoding=ISO-8859-1,-Duser.language=tr,
-Duser.country=TR`) is in the comparison. `vetting-results.json` stability for
`bradley.FIELD_WRITES` has n = 1,753 = 472 (math3 repeat1) + 563 (spring envalt) + 359 +
359 (vertx); `ADD_LAST_VARARG` n = 85 = 21 (math3) + 64 (envalt). §3/§4 define stability on
identical re-runs; §14.8 lists only math3 repeat1 and vertx repeat1/2. Excluding envalt
changes no gate outcome (`FIELD_WRITES` 32/1,190 = 0.0269 and `_STRICT` still fail; all
others still pass).

**S6 — §6/§4 wording.** `mutator-vetting.md:296` ("no positive verdict from E2") vs `:277`
(E2: "provisional verdict only"). `SCREENING_BOOLEAN` is E2 (`evidence_grade: E2`,
`verdict: CONDITIONAL, provisional: true`, scorecard `:706`), so it follows §4 and violates
§6 as written.

**S7 — cause-share denominator.** `vet_score.py:861` sets
`non_real = classified − real_gaps` (includes `ENV_CONDITIONED`). For `SCREENING_BOOLEAN`:
100 − 65 = 35 (33 EQUIVALENT + 2 ENV), so the scorer's share is 28/35 = 0.80; the guide
(`mutator-vetting.md:668`) and the scorecard (`:620`, causes line) quote 28/33 over the
EQUIVALENT count only. No verdict changes (CONDITIONAL, and both shares clear 0.40), but
the two sources disagree on the denominator.

**S8 — double-coding coverage.** `vetting-agreement.json`: "round(0.10×1041)=104". 436 rows
were added to sample and classifications at `779457f` (VET 10). I parsed the added sample
ids from `git show 779457f -- docs/research/vetting-sample.jsonl`: 436 added rows, and
**0 of the 104 double-coded ids are among them**. Coverage of the final sample is
104/1,477 = 7.04 %. I recomputed κ from the double file joined on `sample_id`: n 104, po
0.9327, pe 0.6217, κ 0.8221 — matches `vetting-agreement.json`. The undouble-coded rows are
exactly the expansion rows (the whole 236-row `REMOVE_LAST_VARARG` pool, and the 100-row
`FIELD_WRITES`/`_STRICT`/`SCREENING_BOOLEAN`/`SWAP_PARAMS` samples).

**S9 — 0.80-floor CI straddle.** From `vetting-results.json`: `REMOVE_CHAINED_CALL`
0.801–0.974, `SCREENING_EMPTY` 0.912–1.000 (both fully above the 0.80 floor);
`REMOVE_CHAINED_CALL_STRICT` 0.769–0.960, `SCREENING_NULL` 0.681–0.913, `SCREENING_ZERO`
0.709–0.929 (lower bounds below 0.80). `verdict` detail adds a straddle note only for the
0.60 boundary (`vet_score.py:456`). The guide sentence (`:616`) is true as a point-estimate
claim only. Not a verdict error under the frozen rule.

## Tried and could not break it (my independent recomputation)

- **Totals and distribution.** bradley-all 53,831 (K 31,205 / S 9,286 / NC 12,504 / TO 743
  / RUN_ERROR 81 / MEMORY_ERROR 8 / NON_VIABLE 4); pit-defaults 65,752 (K 37,231 / S 11,834
  / NC 15,805 / TO 816 / RUN_ERROR 50 / MEMORY_ERROR 16); 40 pooled rows; verdicts KEEP 14,
  CONDITIONAL 2, TUNE 1, REWORK 7, INSUFFICIENT 16; grades E3 19, E2 16, E0 5 — all match
  `vetting-results.json` and §13.
- **Classification counts.** 1,477 rows; screening 260 rows (204/54/2) with 45
  already-empty-or-zero; env family 51 rows = 41 ENV / 8 REAL_GAP / 2 EQUIVALENT, non-CLOCK
  11/11 ENV; `SCREENING_BOOLEAN` 65/33/2. Matches the guide and scorecard tables.
- **Double-coding κ** 0.8221 (n 104, po 0.9327, pe 0.6217) — recomputed, matches.
- **SWAP_PARAMS readiness.** 4,961 mutants; 52 bad records all in netty; per-scope viability
  netty 0.9622.
- **Composition check quotes.** `selected` = 12 mutators, no `ADD_LAST_VARARG`; RC pilot
  blocks 387/387, lines 294/387, 44 status changes; `FIELD_WRITES` 290/472 blocks.
- **Sample protocol.** 1,477 sample ids resolve to classification rows; 436 rows added at
  VET 10; 0 of 104 double ids added at VET 10.
- **PIT location join.** 14 scopes have a `pit-defaults` untagged run; the first-scope-loc
  rule reproduces all 36 author `unique_real_gap_survivors` exactly (which is itself the
  proof of S1, not a pass).
- **Verdict rows for the contentious call.** RC and RC_STRICT are printed KEEP/E3/no failed
  gates/no provisional marker; `SCREENING_BOOLEAN` is CONDITIONAL (provisional)/E2;
  `SWAP_PARAMS` is REWORK (provisional)/E2/soundness.

## Consensus spot-checks (independent)

The passes all accepted the §6 verdict distribution, the κ number, and the "no verdict label
flips under the corrections" claim. I re-derived each from the committed JSON/JSONL: the
distribution (14/2/1/7/16; E3 19/E2 16/E0 5), κ 0.8221 and the 7 disagreement ids match; and
every corrected `y_u` is still > 0 where the author's was, or the row passes on
`u ≥ 0.50`, so no gate flips. I also checked one evidence grade none of the passes
challenged for a PIT KEEP row: `ConditionalsBoundaryMutator` is E3, precision 0.800
(0.652–0.895), 10 real-gap scopes, gates pass — consistent with the grade and the §6 E3
rule (3+ scopes/projects, N ≥ 100, CI clears 0.60, stability clean, PIT baseline). I also
re-derived one KEEP row's grade against its composition status: `REMOVE_CHAINED_CALL` draws
E3 despite the 44-change composition result (S2).

## Per-model reliability note

- **D (deepseek-flash)** — accurate and complete on the recomputation layer. Found S1–S6;
  every number I checked was right. It flagged the `SCREENING_NULL` 0.80-floor CI straddle
  in its falsification section but did not promote it to a finding (Q later did as Q-C1).
  Missed S7/S8/S9-as-finding. No error found.
- **Q (qwen4-35b)** — the strongest pass. Independently reproduced D's S1–S6 and added the
  code root cause to S2 (`evidence_grade` never reads the integrity check), S7, S8, and S9;
  every claim I checked was correct. Its sharpenings of D (S2 code gap, S4.3 E2 set) were
  right.
- **G (glm-5.3:free)** — no artefact produced (the claimed deliverable is absent from disk
  and git). Contributed nothing, and nothing in this synthesis relies on it.
- **N (nemotron-3-ultra:free)** — its review is pass Q's text re-wrapped with the labels
  renamed and one section rewritten; it adds no independent check and its "did not read the
  other passes" claim is false against the files. Its verdict direction is correct only
  because it is Q's; as a panel member it should be counted once with Q, not as a fourth
  confirmation.

## Verdict

**needs revision** — the vetting report and scorecard must be corrected before they are
sound as stated:

1. Recompute `unique_yield` / `unique_real_gap_survivors` per row's own scope
   (`vet_score.py:847-858`), regenerate `vetting-results.json`/`vetting-scorecard.md`, and
   rewrite every `y_u` figure in `mutator-vetting.md` §13/§14.4/§14.7 and the scorecard's
   `unique yield` column (PIT rows → N/A). No verdict flips expected (verified).
2. Give `evidence_grade` the integrity/composition outcome so §6's E3 "integrity checks
   clean" is enforced: either re-score the affected rows from the alone runs or mark the
   wide-run E3/KEEP rows provisional and fail the integrity check on their row; run the
   pilot alone check for `ADD_LAST_VARARG`.
3. Qualify the `SWAP_PARAMS` REWORK row with the netty crash attribution (52 RUN_ERROR in
   one scope; without it all gates pass → CONDITIONAL), or compute viability on the
   non-crash denominator.
4. Correct S4's four guide numbers and S7's cause-share denominator.
5. Disclose the stability inputs (or exclude `envalt` — no outcome changes) and the
   double-coding coverage (104/1,477 = 7.0 % of the final sample, 0/436 expansion rows
   double-coded) in §14.8.
6. Reconcile §6's "no positive verdict from E2" with §4's E2 provisional-verdict allowance,
   and carry the 0.80-floor CI straddle on the KEEP rows / "reaches the floor" sentence.

Pass-process note: pass G is missing and pass N is not independent — the panel currently
has two distinct independent reviews (D and Q), both in agreement on the above corrections.
No verdict label (KEEP/CONDITIONAL/TUNE/REWORK/INSUFFICIENT/DROP) changes under any of the
verified corrections.
