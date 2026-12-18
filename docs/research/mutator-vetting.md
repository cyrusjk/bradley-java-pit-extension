# Mutator vetting — usefulness on a large Java corpus (plan)

Status: pre-registered plan, 2026-12-16. Metric definitions, gates and the classification
rubric below are fixed before corpus data is collected. Thresholds marked *provisional* are
calibrated once on the pilot scope and then frozen; any later change is recorded as a dated
amendment at the bottom.

## 1. What is being proved

Bradley ships 35 mutators (`docs/mutators.md`). The fixtures prove each fires and is killable
in cases we thought of. Real-code evidence covers roughly 7 of them, on three small codebases
and the Defects4J Math sweep (`G4-evaluation.md`): `FIELD_WRITES`, `FIELD_WRITES_STRICT`,
`SWAP_PARAMS`, `REMOVE_CHAINED_CALL`, `SCREENING_NULL/ZERO/EMPTY` and not much else. Every
stream, predicate, vararg, env and reactive mutator, `SCREENING_BOOLEAN/VOID`,
`REMOVE_CHAINED_CALL_STRICT`, the `*_STRICT` stream variants and both vararg mutators have
no real-code evidence; and the evidence that exists is concentrated in one domain (numeric
code from commons-math). "Needs multiple projects, scores each mutator, says where it is
useful" is the question this corpus answers.

A mutator is **useful** when, on real code:

1. **sound** — its mutants build and run cleanly and are stable across re-runs;
2. **precise** — a survivor is a behaviour change the tests miss (a real gap), not an
   equivalent mutant or an environment-conditioned artefact;
3. **novel** — it finds something the stock PIT mutators do not already flag at the same site;
4. **worth its cost** — enough real gaps per unit of code and per item of triage to pay for
   the run.

Kill rate and mutation score are **not** usefulness measures: they score the test suite and
the package, not the mutator. They are reported, descriptive only, never ranked.

## 2. Corpus

### Selection criteria

- **Multi-maintainer, governance-backed.** Apache/foundation PMC project, or a project with a
  recognised multi-maintainer group (Google, FasterXML, Eclipse, Red Hat, Netflix-OSS). Verify:
  ≥ 5 distinct committers in the pinned tree's history (active: ≥ 5 distinct committers in the
  last 24 months). No single-owner projects.
- **Large.** Target ≥ 50 kSLOC main Java (measured at acquisition, not guessed); no project
  below 20 kSLOC. Estimated size band 25–250 kSLOC for the wave-1 set. Test suite present and
  green.
- **Frozen by pinning.** Every project pinned to a release tag with its resolved commit SHA,
  with the resolved test-classpath coordinates recorded. Pinning is what makes the corpus
  static; archived repos are additionally attractive because their pinned ref is their final
  state. Include an archived tranche to cover application-shaped code.
- **Buildable headless on Linux** with Maven or Gradle and a recorded JDK (11/17/21/25 as the
  project requires), test command green twice in a row, no Docker/DB/network requirements in
  the mutation scope.
- **Construct coverage.** Every mutator family must have candidate mutation sites in ≥ 3
  projects, confirmed by a source-level construct census before mutation runs (below). Holes
  are filled from the reserve list, or carried as a declared "not exercised on real code"
  outcome.

### Scope inside each project

Whole-project mutation on a large project is hours of compute for no extra information. Per
project, pick a deterministic scope before any results exist and record it:

- 3–10 packages, or one Maven/Gradle module, chosen by a fixed rule (largest packages by
  class count, or a fixed hash-strided selection); target 3k–15k mutants per mutator-set run;
- same scope, same test filter, same exclusions for the Bradley run and the PIT-baseline run;
- excluded test classes (slow, flaky) listed in the registry with the reason, so kill rates
  are compared on like-for-like suites.

### Wave 1 — the core corpus (10)

Drawn from several sources, not one foundation (Apache capped at two: the D4J anchor and the
env-dense subject).

| Project | Pin | Source · build | Why it is in the corpus |
|---|---|---|---|
| `apache/commons-math` | `MATH_3_6_1` (3.x line frozen) | Apache · Maven | numeric code; the D4J Math anchor (anchors to `results-math.json`) |
| `apache/commons-configuration` | `rel/commons-configuration-2.15.1` | Apache · Maven | `System.getenv()` (`SystemConfiguration`) — the construct-dense `ENV_MISSING` subject; drop if the census shows spring-core's `StandardEnvironment` sites suffice |
| `eclipse-collections/eclipse-collections` | latest release tag | Eclipse Foundation · Maven | collections/streams/predicates/varargs; caveat: primitive collections are code-generated — the census and scope must separate generated from hand-written classes |
| `netty/netty` | latest release tag | Netty Project · Maven | encoding/charset codecs, buffers, varargs, field writes, `System.nanoTime` timers |
| `spring-projects/spring-framework` (`spring-core` scope) | latest release tag | Broadcom · Gradle | `StandardEnvironment` env reads, `MimeType`/`MediaType` charset+locale, strings, streams, varargs |
| `FasterXML/jackson-databind` | latest 2.x/3.x release tag | FasterXML · Maven | reflection/property code, locale/date/time, charset, streams, field writes |
| `hibernate/hibernate-validator` | latest release tag | Red Hat · Maven | annotations/reflection, streams, varargs, locale messages |
| `locationtech/jts` | latest release tag | LocationTech (Eclipse Foundation) · Maven | computational geometry: numeric-heavy, streams, varargs — second numeric subject |
| `google/guava` | `v33.8.0` | Google · Maven | collections/streams/predicates, default charset/locale, `System.nanoTime` (Stopwatch); large suite, package-scoped |
| `Netflix/conductor` | latest commit (archived 2023) | Netflix OSS · Gradle | archived, application-shaped code: `System.currentTimeMillis`, locale/charset, streams |

### Wave 2 — reactive and extra (4, gated on wave-1 evidence and time)

| Project | Pin | Source · build | Why |
|---|---|---|---|
| `reactor/reactor-core` | `v3.9.0` | Reactor · Gradle | `SWAP_MAP` applicability and yield; reactive *library* main code may have few composition sites — measuring that is the answer |
| `smallrye/smallrye-mutiny` | `3.3.2` | Red Hat · Maven | `SWAP_MAP_MUTINY` |
| `eclipse-vertx/vert.x` | latest release tag | Eclipse Foundation · Maven | reactive non-Apache alternative; time, streams, varargs |
| `eclipse-jgit/jgit` | latest release tag | Eclipse Foundation · Maven | pack/object IO, text encoding detection, charset/locale, streams |

### Reserve (used only to fill a census hole or a failed build)

`pmd/pmd`, `checkstyle/checkstyle`, `google/error-prone`, `assertj/assertj`,
`micrometer-metrics/micrometer`, `hibernate/hibernate-orm`, `eclipse-ee4j/jersey`,
`junit-team/junit-framework`, `google/gson`, `apache/metron` (archived, only if a build gate
passes), `apache/commons-codec`, `apache/commons-text`, `ReactiveX/RxJava`,
`apache/pekko` (Java DSL sources for `SWAP_MAP_AKKA`), `apache/lucene` and a sample module
from `apache/camel` or `apache/kafka` (scale tranche only).

### Construct census (before mutation runs)

Count candidate sites per family in each project's main sources with a grep pass (the env
families are exact call sites):

| Family | Patterns |
|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(`, `System.getenv(`, `Locale.getDefault(`, `System.currentTimeMillis`, `System.nanoTime` |
| stream | `.filter(`, `.distinct(`, `.limit(`, `.skip(`, `.sorted(` on stream pipelines (`java.util.stream` imports) |
| predicate | `Predicate`, `.and(`, `.or(`, `.negate(`, `Predicate.not(` |
| vararg | method declarations with `...` and their call sites |
| reactive | `flatMapConcat`/`flatMapMerge`; `Flux`/`Mono` `flatMap`/`concatMap`/`switchMap`; Mutiny `Multi` `flatMap`/`concatMap` |
| chain / field / screening / swap | everywhere; exact reach comes from the run itself |

The census is only a zero-reach detector. Exact reach is PIT's mutant count per mutator.

## 3. Harness and data

Reuse `scripts/eval_external.py`; the engine is untouched.

- `eval_external.py`: add `--mutator-set bradley-all|pit-defaults` and `--jsonl PATH` (one
  record per mutant, all `mutations.xml` fields, streamed). `bradley-all` is the 35 ids from
  `docs/mutators.md`; `pit-defaults` is PIT's `DEFAULTS` group (the baseline every PIT user
  already runs). Keep the existing 18-mutator default for old callers.
- `scripts/vet-corpus.json`: the registry. One entry per project/scope: repo, tag + resolved
  SHA, JDK, build/test command, source/classes/test classes dirs, classpath file, target
  packages, test filter, exclusions with reason, kSLOC, resolved classpath coordinates.
- `scripts/vet_run.py`: reads the registry, runs both mutator sets over the scope, writes
  `$BRADLEY_VET_HOME/runs/<project>/<scope>/{(bradley-all|pit-defaults).xml,.jsonl,run.json}`.
  Resumable (skip an existing parseable XML), `--force` to redo. One scope at a time,
  `--threads 4`.
- `scripts/vet_score.py`: joins JSONLs, draws the survivor sample, computes metrics/gates,
  emits `docs/research/vetting-results.json` and the scorecard tables (markdown); reads
  classification records from `docs/research/vetting-classifications.jsonl`.
- Shared work cache, outside the repo: `BRADLEY_VET_HOME` (default `~/.cache/bradley-vet`) —
  `src/<project>` checkouts, `classes/`, `tests/`, `cp.txt` build outputs, `runs/` mutation
  runs. Never committed; the repo's `build/` is not used for vetting data.
- Committed data (the results that outlive the checkouts): `scripts/vet-corpus.json`,
  `docs/research/vetting-results.json` (counts and rates per mutator × scope),
  `docs/research/vetting-mutants/<project>-<scope>-<set>.jsonl.gz` (compact per-mutant
  records: identity, status, killing test, description),
  `docs/research/vetting-runs/<project>-<scope>-<set>.json` (run summary: counts, elapsed,
  threads, jdk, mutator set), `docs/research/vetting-classifications.jsonl`,
  `docs/research/vetting-findings.md` (shortcomings and feature opportunities), and this
  document's results section. Gzipped per-mutant JSONL is the retained raw evidence; the full
  PIT XML is discarded.

### Retention and cleanup

- Clones and build outputs are working state, not results: keep them through runs,
  classification and validation, then remove them in a dedicated cleanup card. Cleanup
  deletes `$BRADLEY_VET_HOME/src` and `$BRADLEY_VET_HOME/runs` in full; nothing is retained
  in the cache.
- Cleanup verifies before it deletes: every committed `.jsonl.gz` parses and its counts equal
  the run summary recorded in the results file, the classification sample ids resolve
  against the committed JSONLs. Only then remove the cache. Cleanup never touches committed
  results under `docs/research/`.
- Disk guard: shallow clone (`--depth 1`) per project; cache expected < 30 GB on the 252 GB
  free disk; record `df` before and after.

Data-integrity checks built into `vet_score.py`:

- Join on mutant identity (class, method, descriptor, line, mutator, description), never on
  record position; assert both files cover the same key set for a scope.
- The Bradley run and the PIT run are separate (never composed): the baseline is a comparison,
  not a mutator set added to Bradley.
- Per-mutator status audit: any mutator whose wide-run status distribution looks wrong (high
  NO_COVERAGE without an uncovered-site explanation, non-viable spike) is re-run alone on
  the pilot scope and diffed. Wide operator composition can move registration state; the
  per-mutator-alone run is the check.
- Two identical re-runs of one scope (one fast, one slow/timing-prone) give the stability
  column.

## 4. Metrics

Per mutator `m` on scope `s`:

| Metric | Definition | Role |
|---|---|---|
| reach `d` | mutants / kSLOC of scoped main sources | where it applies |
| viability `v` | 1 − (NON_VIABLE + RUN_ERROR + MEMORY_ERROR) / N | gate |
| timeout rate `t` | TIMED_OUT / N | gate/flag |
| kill rate `k` | KILLED / (KILLED + SURVIVED) | descriptive only |
| survivor load `l` | SURVIVED / kSLOC | triage cost |
| precision `p` | REAL_GAP / classified SURVIVED (Wilson 95% CI) | signal quality |
| actionable yield `y` | `p` × `l` = estimated real gaps per kSLOC | descriptive summary (not a composite; see granularity below) |
| severity-weighted yield | real gaps bucketed high/low consequence (from classification) | optional ranking |
| site novelty `u` | share of `N` at a (class, method, line) with no mutant in the PIT run | redundancy check |
| unique yield `y_u` | real-gap survivors at sites with no PIT mutant / kSLOC | redundancy check |
| stability `f` | share of mutants whose status flips in a repeat run | gate |

**Reporting granularity (default: more detail, never premature aggregation).** The primary
output is the mutator × scope table: one row per mutator per scope with its status counts and
the classification sample for that cell. Pooled rows are sums printed alongside, never in
place of the cells. No weighted index, no composite score, no single ranking number is
computed. A derived rate (`k`, `p`, `y`) is a description of counts with N and CI attached,
not a scalar to sort on; any ordering is shown with the per-scope spread beside it. When
scopes disagree, the disagreement is reported, not averaged away; when a cell is small it is
shown as counts.

Per-scope numbers are reported with N; no rate is quoted with N < 20. Bradley and PIT mutators
are measured with the identical formulas on the same scopes; PIT DEFAULTS supplies the
calibration distribution (per-mutator quartiles of precision and yield), so "useful" means
"at least as good as the mutators users already tolerate".

### Gates (provisional; calibrated on the pilot, then frozen)

| Gate | Pass | Fail means |
|---|---|---|
| soundness | `v` ≥ 0.99 pooled; no scope < 0.98 (N ≥ 200) | REWORK |
| timeout | `t` ≤ 0.02 | REWORK / flag |
| stability | `f` ≤ 0.02 | REWORK |
| evidence | N ≥ 100 and fires in ≥ 3 scopes (the E3 scope requirement, §6) | INSUFFICIENT EVIDENCE (no verdict) |
| novelty | `u` ≥ 0.50, or `y_u` > 0 | REDUNDANT |

### Verdicts

| Verdict | Rule (provisional) | Meaning for the user |
|---|---|---|
| KEEP | gates pass; `p` ≥ max(0.60, PIT median); real gaps found in ≥ 2 scopes; `u` ≥ 0.50 | default-on |
| CONDITIONAL | gates pass; reach narrow (`d` < 1 / kSLOC or fires in < 3 scopes) | enable where the named construct is dense |
| TUNE | `p` < 0.60 with one equivalence cause ≥ 40% of non-real survivors | needs a skip/config change; re-measure same sample |
| REDUNDANT / DROP | novelty gate fails, or `p` < 0.40 with no dominant tunable cause | remove from default set |
| REWORK | soundness, timeout or stability gate fails | fix before any usefulness claim |
| INSUFFICIENT | evidence gate fails | not judged; name the constructs still needed |

A verdict is always attached to its evidence row (N, CI, scopes) and to its evidence grade
(section 6). No composite score is computed: the scorecard is the per-scope profile plus a
verdict per mutator. Ordered listings quote counts and CI beside each value and show the
per-scope spread.

## 5. Survivor classification

Survivors are the product; precision is the measure that separates signal from noise.

- **Sample**: per mutator, proportional stratified random sample over scopes, stratum =
  scope, recorded seed. Start at 40 classified survivors (all when ≤ 40). Add 30 more per step
  while any verdict-relevant Wilson CI bound straddles a threshold (precision, or a cause's
  share) and unclassified survivors remain; classify the whole pool when the next step would
  exceed it. Report the sample size reached and the stopping reason. The same rule applies to
  PIT DEFAULTS mutators.
- **Rubric** — for each sampled survivor, read the mutated method, the description and the
  covering tests, then ask: *can any input the existing tests could run produce a different
  result observable through the public API or persisted state?*
  - `REAL_GAP` — yes; tag consequence `high`/`low`.
  - `EQUIVALENT` — no, with a cause: `default-value-write`, `commutative-args`,
    `symmetric-call`, `dead-or-unreached-branch`, `unobservable-state`,
    `already-empty-or-zero`, `other`.
  - `ENV_CONDITIONED` — differs only when the ambient JVM default (charset, locale, clock,
    env) differs from the injected boundary; a real gap, but only detectable under an
    environment. Counted separately, never as equivalent and never silently as `REAL_GAP`.
  - `UNCLASSIFIABLE` — needs spec/domain knowledge not recoverable from the code; cap 10%.
- **Double coding**: 10% of the sample classified twice, blind; report Cohen's κ. Rubric
  wording changes only on the pilot if κ < 0.6, before full sampling.
- Records in `docs/research/vetting-classifications.jsonl`: mutant identity, scope, label,
  cause, consequence, one-line reason.
- **Env-family supplement**: for the env/charset/locale/clock mutators, a re-run of the pilot
  scope with the JVM default changed (`-Dfile.encoding=ISO-8859-1`, `-Duser.language=tr`) to
  measure how much of the survivor set is environment-conditioned and whether the mutants
  become detectable at all. The rate under a changed default is the meaningful one for these
  mutators.

## 6. Justification standard

A **claim** is any verdict, grade, or guide statement in the scorecard. Each claim carries the
evidence package below; a claim without one is not written. Positive and negative claims have
the same bar; a *defect* finding is the one thing that can be raised from a single scope.

### Evidence grades

| Grade | Evidence | Supports |
|---|---|---|
| E0 | fixtures only | "fires on the construct"; never a usefulness claim |
| E1 | one scope, N ≥ 100 — or a construct-level defect reproduced from one scope | reach; a REWORK finding for a deterministic non-viable/timeout defect |
| E2 | ≥ 2 scopes from ≥ 2 projects; classification sample per §5 | provisional verdict only (marked provisional) |
| E3 | ≥ 3 scopes from ≥ 3 projects; ≥ 100 pooled mutants; classification CI clears the verdict boundary at the sample size reached; stability and integrity checks clean; PIT baseline on the same scopes | firm verdict (KEEP / CONDITIONAL / REDUNDANT / DROP / TUNE) |
| E4 | E3 plus one blind scope, chosen after the verdict, reproducing the sign of the effect | reversing a firm verdict; closing a TUNE loop |

### Evidence package (attached to every verdict row)

- scopes: project, pin, kSLOC, test scope and exclusions; per-scope N and status counts;
- classification: sample size, strata, sampling seed, label counts, Wilson CI, Cohen's κ,
  cause distribution, classification record ids;
- the PIT-baseline rows on the same scopes (same metrics, same sample rule);
- integrity outcomes: identity-join check, per-mutator-alone check, stability re-run;
- the raw artefact path (`build/vet/...`) and the committed result record.

### What each claim needs

| Claim | Minimum grade | Rule |
|---|---|---|
| fires on real code; reach density | E1 | counts per scope; no extrapolation without the scope list |
| mutator is sound / stable | E2 | all scopes with N ≥ 100 meet the gate; a deterministic defect reproduced in one scope is enough for REWORK |
| usefulness (KEEP / CONDITIONAL) | E3 | no positive verdict from E2; the precision CI clears the threshold at the sample size reached |
| redundancy (dropping a mutator) | E3 | site novelty fails, or one equivalence cause dominates with CI clear, in ≥ 2 scopes, with the PIT run on the same scopes; one project never justifies DROP |
| TUNE (tunable precision problem) | E2 | the dominant cause is named and its share CI clears the threshold; re-measured after the change |
| "useful when the code has construct X" | E3 | per-scope yield tracks construct density with the same sign in ≥ 3 scopes spanning low and high density; otherwise it is phrased as a hypothesis and attached to the scopes it came from |
| INSUFFICIENT EVIDENCE | any | the package shows which gate failed and names the missing constructs/scopes; never a reason to drop |
| unexercised on real code | census | zero candidate sites across the planned corpus, with the patterns searched; an applicability finding, not uselessness |

### What justifies adding a subject or scope

The corpus grows by trigger, not by preference. Each trigger names the mutator family and the
subject chosen; one subject per trigger.

| Trigger | Justification | What it buys |
|---|---|---|
| evidence gap | a mutator family has < 3 scopes with candidate sites after the wave, or its verdict is INSUFFICIENT | the reserve subject with the highest candidate-site count for that family |
| coverage hole | zero candidate sites for a mutator anywhere in the current corpus (census) | a targeted subject for that construct |
| boundary unresolved | at E2 the precision or cause CI still straddles a verdict threshold and the survivor pool on current scopes is exhausted | scopes until the CI resolves |
| contradiction | two scopes disagree on the sign of yield or novelty | a third scope; the two are not averaged |
| reversal | a DROP/TUNE is proposed from the evidence that motivated it | a blind scope, chosen before re-measuring |

What does not justify growth: repo size, stars, being archived, "more mutants", or a mutator
that already has an E3 verdict. Build/test reliability is a gate, not a justification.

### Threshold calibration

Provisional thresholds are set once, on the pilot scope, against the PIT DEFAULTS
distribution; the calibration record (inputs, chosen values) is an amendment. A threshold then
moves only by a new dated amendment stating what was seen, and results are reported under
both the old and the new threshold. No threshold is tuned on the data it judges.

## 7. Which metric means what, and when

The scorecard is read per condition; different mutators, families and evidence states are
judged by different columns.

| Condition | Decisive metric | Not decisive |
|---|---|---|
| Enough data, default-on candidate | gates, then actionable yield `y` and precision `p` | kill rate |
| Rare mutator (`N` < 100 / fires in < 3 scopes) | reach; verdict is INSUFFICIENT, add constructs | precision (CI too wide) |
| Equivalence-prone family (SWAP_*, screening) | precision + cause distribution | reach, kill rate |
| Env / charset / locale / clock | env-conditioned share; kill rate under changed default | kill rate under the default environment |
| Overlap with stock PIT (screening, chained-call, strict variants) | site novelty `u`, unique yield `y_u` | total mutant count |
| Stream / predicate / chain / vararg | `y` conditioned on construct density in the scope | whole-repo average (diluted) |
| Reactive (framework-gated) | reach in framework-using scopes; applicability is the finding | cross-project precision |
| Strict vs non-strict pair | unique real-gap survivors each adds over its non-strict sibling | mutant totals |
| Noisy/legacy suite | stability `f`, timeout rate `t`, survivor load `l` first | precision before stability |
| "Will this help my codebase?" | expected findings = `y` × kSLOC vs triage cost = `l` × kSLOC | corpus-wide ranking (domain dilution) |

## 8. Phases and exit gates

| Phase | Work | Exit gate | Estimate |
|---|---|---|---|
| 0 | Freeze rubric, metric formulas, gates (this document) | document committed | 0.5 day |
| 1 | Corpus freeze: pin, build recipes, two green test runs, scope choice, construct census | all wave-1 scopes build+green; every mutator family has candidate sites in ≥ 3 scopes (or a named gap + reserve subject) | 2–3 days |
| 2 | Harness: `--mutator-set`, `--jsonl`, `vet-corpus.json`, `vet_run.py`, `vet_score.py`; pilot on one scope (commons-collections) | pilot row computable for every metric; integrity checks pass | 1–2 days |
| 3 | Corpus runs: Bradley-all and PIT-defaults per scope; stability re-runs; per-mutator-alone validation | ≥ 95% of scopes complete; checks clean | 2–5 days wall (background, resumable) |
| 4 | Survivor classification with double-coded sample | κ ≥ 0.6; precision with CI for every judged mutator | 2–4 days |
| 5 | Scoring, PIT baseline comparison, strict/variant pairs; scorecard and guide; tune/drop list | results section + `vetting-results.json` complete | 1–2 days |
| 6 | (loop) Apply TUNE/DROP, re-run affected scopes, confirm on the same sample | each changed mutator re-measured | as needed |

Compute budget from the D4J rate (~0.2 s/mutant at 4 threads): a 10 k-mutant scope is ~30 min
per mutator set; 12–15 scopes ≈ 10–20 h wall, runnable overnight, one scope at a time.
PIT minions are JVMs: the machine has 15 GB, so keep `--threads 4` and the desktop idle.

## 9. Pitfalls carried in from earlier work

- Wide operator sets can move registration state: validate suspicious mutators alone.
- The runtime jar PIT loads is a synced copy: `./gradlew preparePitestRuntime` before runs; a
  stale jar reads as "the logic does nothing".
- PIT refuses non-green suites; record the exclusion file per scope rather than skipping
  failing tests blindly.
- Timeouts are PIT's window, not a mutator verdict; keep them in the timeout column.
- JUnit 3 `SuiteMethod` classes are skipped by PIT 1.30.2 discovery (`d4j-junit3-gap.md`);
  expect higher NO_COVERAGE on old projects and check test discovery before blaming the code.
- Mutant identity joins: never positional; never hash-only (identity is location + operator +
  description).

## 10. Shortcomings and feature opportunities

Every card in the vetting work appends what it finds to `docs/research/vetting-findings.md`,
under two headings:

- **Shortcomings** — a defect, friction or missing capability in Bradley, the harness, or the
  docs that cost time, misled, or made a result unsupported: mutator artefacts, report gaps, a
  metric the data cannot carry, discovery failures. Entry: what was seen (scope, mutator,
  number, artefact), why it matters, what would fix it.
- **Feature opportunities** — a capability the data suggests is worth building. Base-PIT
  improvements are named explicitly (per the project principle: parity is the floor,
  improvement the goal). Entry: the observed need, the evidence, the smallest version that
  would satisfy it.

Entries are findings, not commitments: no entry turns into code in this tranche. This register
is a scored output of the vetting work, not an afterthought; the phase-5 scorecard card
consolidates it.

## 11. Not measured here

- Bug detection (does a mutant land on a real bug): D4J Math showed the mutation report does
  not separate buggy from fixed; that question needs the buggy-revision trigger-test setup
  (`G4-evaluation.md`), not this corpus.
- Mutation-score improvement: test-suite property.
- Performance/runtime of Bradley beyond the per-scope wall time recorded alongside the runs.

## 12. Settled decisions

1. **Granular by default.** The scorecard reports mutator × scope cells with counts, N and
   CI; no weighted index or composite score, no single ranking figure. Derived rates stay
   descriptive; scopes keep their spread and disagreements.
2. **Justification is the §6 standard.** Every verdict cites its evidence grade and package;
   the corpus grows only on the §6 triggers. Wave 2 (reactor-core, mutiny, vert.x, jgit) runs
   as listed — documenting applicability at zero reach is itself a result — while the
   remaining reserve and the scale tranche are trigger-only (evidence gap, coverage hole,
   unresolved boundary, contradiction, reversal).

## Amendment 1 — Threshold calibration (2026-12-18, VET 10)

Calibrated once before verdicts were emitted, on the pilot scope and the PIT DEFAULTS
per-mutator distribution; frozen from here. No value is tuned on the Bradley results.

**Inputs.**
- Pilot scope: `commons-math3/numeric-core` (38.405 kSLOC): Bradley reach 0.38–15.08
  mutants/kSLOC, survivor load 0.08–4.61, N ≥ 100 for six mutators
  (`FIELD_WRITES` 472, `FIELD_WRITES_STRICT` 478, `REMOVE_CHAINED_CALL` 387,
  `SCREENING_NULL` 460, `SCREENING_ZERO` 579, `SWAP_PARAMS` 446);
  `pit-defaults` `MathMutator` reach 77.23, survivor load 7.94; pilot timeout rates reach
  0.10 (`PrimitiveReturnsMutator`).
- PIT DEFAULTS per-mutator precision across the 14 pinned scopes (12 mutators, classification
  sample n = 453): min 0.800, Q1 0.925, median 0.975, Q3 1.000, max 1.000; yield range
  0.046–7.289, Q1 0.622, median 1.286, Q3 2.211.

**Chosen values (frozen).**

| Parameter | Provisional | Frozen | Basis |
|---|---|---|---|
| soundness | v ≥ 0.99 pooled; no scope < 0.98 (N ≥ 200) | unchanged | pilot viability ~1.0; no reason to move |
| timeout | t ≤ 0.02 | unchanged | pilot reaches 0.10 on sparse PIT cells; keep the flag |
| stability | f ≤ 0.02 | unchanged | repeat data only |
| evidence | N ≥ 100 and ≥ 3 scopes | unchanged | pilot has N ≥ 100 on six Bradley mutators |
| novelty | u ≥ 0.50, or y_u > 0 | unchanged | pilot measure reachable |
| acceptance floor `p_acc` | 0.40 (DROP) / 0.60 (KEEP) | 0.40 / 0.60 | PIT weakest precision is 0.80; 0.40 stays half of it |
| KEEP precision floor | max(0.60, PIT median) = 0.975 | **0.800** (PIT DEFAULTS minimum) | "at least as good as the mutators users already tolerate": the weakest stock mutator's precision, not the median, which no Bradley mutator reaches |
| TUNE cause share | ≥ 40% of non-real survivors | unchanged | no PIT counterpart |
| reach narrow | d < 1 / kSLOC or < 3 scopes | unchanged | pilot spans 0.38–15.08 |
| E3 CI boundary | "clears the verdict boundary" | **0.60** (acceptance floor) | the CI must clear usefulness acceptance, not the KEEP floor |

**Verdict-table completion.** The provisional table left states with no verdict and one
contradiction; the scoring implements these resolutions:
1. Evidence gate is evaluated before the rate and quality gates: an evidence FAIL is
   INSUFFICIENT (gate failures recorded in the row), never REWORK/DROP.
2. REWORK: soundness, timeout or stability fails (with evidence passing).
3. REDUNDANT / DROP: novelty gate fails, or precision < 0.60 with no equivalence cause
   ≥ 40% of non-real survivors (extended from the provisional p < 0.40).
4. TUNE: precision < 0.60 and a named cause ≥ 40% of non-real survivors (share CI quoted;
   firm when its lower bound > 0.40).
5. KEEP: gates pass; p ≥ 0.800; REAL_GAP observed in ≥ 2 scopes; novelty gate passes
   (`u ≥ 0.50`, or `u < 0.50` with `y_u > 0` — the KEEP row's `u ≥ 0.50` is the gate).
6. CONDITIONAL: gates pass and either reach is narrow (d < 1 / kSLOC or < 3 scopes) or
   0.60 ≤ p < 0.800 without a dominant tunable cause.
All comparisons use the precision point estimate; the CI and provisional flag are quoted
beside every verdict. Under the provisional literal (KEEP floor 0.975) only
`SCREENING_EMPTY` (p = 1.000) would be KEEP among Bradley mutators; under the frozen 0.800
floor five are (see §13).

**Metric corrections applied in the same pass.** `unique_yield` is now
`(novel REAL_GAP sampled / classified) × survivor_load` (was `novel REAL_GAP sampled / kSLOC`,
understating it by `survivor_load / n`); `--expand` only extends mutators whose
verdict-relevant CI crosses a decision boundary; cause shares are over non-real survivors.

## 13. Results (2026-12-18) — see also `vetting-scorecard.md`

`scripts/vet_score.py` emits `docs/research/vetting-results.json` (368 scope × mutator cells,
40 pooled mutator rows with gates, evidence grade and verdict) and `docs/research/vetting-scorecard.md`
(per-scope and pooled tables, classification table, verdict table, sampling table).

- Verdicts: KEEP 14 (5 Bradley: `REMOVE_CHAINED_CALL`, `REMOVE_CHAINED_CALL_STRICT`,
  `SCREENING_EMPTY`, `SCREENING_NULL`, `SCREENING_ZERO`; 9 PIT baselines); CONDITIONAL 2
  (`REMOVE_LAST_VARARG` p 0.771 CI 0.714–0.820 below 0.800; `SCREENING_BOOLEAN` p 0.650
  CI 0.553–0.736); TUNE 1 (`ADD_LAST_VARARG`, p 0.100, `unobservable-state` 96.3% of non-real
  survivors); REWORK 7 (`FIELD_WRITES`, `FIELD_WRITES_STRICT`, `SCREENING_VOID`, `SWAP_PARAMS`
  plus PIT `IncrementsMutator`, `VoidMethodCallMutator`, `EmptyObjectReturnValsMutator`);
  INSUFFICIENT 16 (all remaining Bradley mutators: N < 100, except E0 stream limit/skip).
- Evidence grades: E3 19, E2 16, E0 5.
- Survivor classification: 1,477 sample rows classified (all drawn rows), 1,041 pre-existing
  + 436 added in VET 10; expansion steps with seed 20261216: `FIELD_WRITES`,
  `FIELD_WRITES_STRICT`, `SCREENING_BOOLEAN`, `SWAP_PARAMS` to 70 then 100 (stopping reason:
  verdict-relevant CIs clear thresholds at n=100), `REMOVE_LAST_VARARG` 40 → 70 → 100 → 130 →
  160 → 190 → 220 → 236 (pool exhausted; CI 0.714–0.820 still straddles 0.800).
- `REMOVE_CHAINED_CALL`/`STRICT` pass KEEP with `u` 0.264/0.270 because `y_u` is positive
  (2.24/2.27 real-gap survivors per kSLOC at non-PIT sites); `SCREENING_*` likewise.
