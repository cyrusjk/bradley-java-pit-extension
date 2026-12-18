# Mutator vetting — usefulness on a large Java corpus (plan)

Status: pre-registered plan, 2026-12-16; results, scorecard and verdicts complete 2026-12-18
(VET 11). Metric definitions, gates and the classification rubric below are fixed before
corpus data is collected. Thresholds marked *provisional* are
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

## 14. Results detail (2026-12-18)

Pre-registered plan unchanged above; what follows records the measurement, verdicts and caveats. All counts are in `docs/research/vetting-scorecard.md` (generated by `scripts/vet_score.py` from `docs/research/vetting-results.json`), the per-mutant raw evidence is `docs/research/vetting-mutants/*.jsonl.gz`, run summaries are `docs/research/vetting-runs/*.json`, survivor labels are `docs/research/vetting-classifications.jsonl` (double-coded 10% subset `docs/research/vetting-classifications-double.jsonl`, agreement in `docs/research/vetting-agreement.json`), stability in `docs/research/vetting-stability.json`, composition in `docs/research/vetting-composition.json`, and the env control in `docs/research/vetting-env.json`. Shortcomings and feature opportunities are in [`vetting-findings.md`](vetting-findings.md).

### 14.1 Corpus and runs

14 scopes across 14 projects, 462.672 kSLOC of scoped main sources; `bradley-all` 53,831 mutants (KILLED 31,205 / SURVIVED 9,286 / NO_COVERAGE 12,504 / TIMED_OUT 743 / other 93), `pit-defaults` 65,752 mutants (KILLED 37,231 / SURVIVED 11,834 / NO_COVERAGE 15,805 / TIMED_OUT 816 / other 66). One registry entry (`junit-framework/jupiter-engine`, acquired as the §6 predicate reserve, green suite) was never scheduled for a mutation run and is not in the 14 scored scopes.

| Scope | kSLOC | `bradley-all` N | `pit-defaults` N |
|---|---|---|---|
| commons-configuration/core-config | 35.279 | 2055 | 1615 |
| commons-math3/numeric-core | 38.405 | 3379 | 7629 |
| conductor/core-engine | 29.443 | 4390 | 3721 |
| eclipse-collections/core-collections | 38.257 | 4740 | 4714 |
| guava/base-escape | 15.235 | 1035 | 1026 |
| hibernate-validator/engine-core | 37.445 | 4343 | 5133 |
| jackson-databind/databind-core | 56.515 | 7096 | 7355 |
| jgit/util | 15.047 | 1324 | 2443 |
| jts/core-geometry | 57.852 | 7909 | 11541 |
| mutiny/operators-core | 9.323 | 438 | 315 |
| netty/buffer-util | 57.082 | 9007 | 11626 |
| reactor-core/util | 8.080 | 1097 | 655 |
| spring-framework/core-util-env-io-convert | 50.814 | 4967 | 5886 |
| vertx/impl-streams | 13.895 | 2051 | 2093 |

### 14.2 Primary table — mutator × scope counts (`bradley-all`)

Cell = `N/KILLED/SURVIVED/NO_COVERAGE/TIMED_OUT` (OTHER only in the pooled sums table). No rate is read from a cell with N < 20. Pooled rows are sums, never substitutes for the cells.

Scope codes: CC = commons-configuration/core-config, M3 = commons-math3/numeric-core, CD = conductor/core-engine, EC = eclipse-collections/core-collections, GU = guava/base-escape, HV = hibernate-validator/engine-core, JD = jackson-databind/databind-core, JG = jgit/util, JT = jts/core-geometry, MU = mutiny/operators-core, NE = netty/buffer-util, RC = reactor-core/util, SF = spring-framework/core-util-env-io-convert, VX = vertx/impl-streams.

| Mutator | CC | M3 | CD | EC | GU | HV | JD | JG | JT | MU | NE | RC | SF | VX |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| `bradley.ADD_LAST_VARARG` | 24/0/17/7/0 | 21/5/14/2/0 | 200/1/109/90/0 | 13/10/3/0/0 | 98/66/5/27/0 | 20/7/10/3/0 | 107/1/36/70/0 | 71/0/41/30/0 | 22/8/6/8/0 | - | 28/11/12/5/0 | 6/6/0/0/0 | 64/12/38/14/0 | - |
| `bradley.CHARSET_ASCII` | - | - | - | - | - | - | - | 1/1/0/0/0 | - | - | 2/0/2/0/0 | - | 2/0/1/1/0 | - |
| `bradley.CHARSET_ISO_8859_1` | - | - | - | - | - | - | - | 1/1/0/0/0 | - | - | 2/0/2/0/0 | - | 2/0/1/1/0 | - |
| `bradley.CLOCK_EPOCH` | - | - | 69/13/36/20/0 | - | - | 1/0/0/1/0 | 5/1/2/2/0 | 4/1/1/2/0 | - | - | 6/1/0/4/1 | - | 2/0/2/0/0 | 6/0/1/5/0 |
| `bradley.ENV_MISSING` | 1/0/0/1/0 | - | 2/0/2/0/0 | - | - | - | - | 1/0/0/1/0 | - | - | - | - | 1/1/0/0/0 | - |
| `bradley.FIELD_WRITES` | 242/197/28/16/1 | 472/374/72/25/1 | 894/340/309/240/5 | 482/434/25/21/2 | 51/38/10/0/2 | 759/621/105/30/3 | 1150/501/460/184/5 | 139/87/46/5/1 | 1487/755/380/349/3 | 132/112/12/3/5 | 650/419/113/87/23 | 83/75/5/3/0 | 563/329/113/111/10 | 359/170/72/58/59 |
| `bradley.FIELD_WRITES_STRICT` | 234/190/28/16/0 | 478/373/77/27/1 | 892/336/312/239/5 | 457/413/23/18/3 | 49/37/8/0/2 | 743/609/108/26/0 | 1066/453/448/161/4 | 117/71/41/4/1 | 1430/736/362/331/1 | 129/110/12/3/4 | 540/343/101/60/23 | 80/74/3/3/0 | 539/308/118/104/9 | 336/156/69/58/53 |
| `bradley.LOCALE_TURKISH` | - | 6/0/0/6/0 | - | - | - | 12/4/1/7/0 | - | 2/0/1/1/0 | - | - | - | - | 1/0/1/0/0 | - |
| `bradley.REMOVE_CHAINED_CALL` | 345/222/86/35/2 | 387/275/75/26/11 | 94/29/35/30/0 | 270/192/9/69/0 | 115/66/44/5/0 | 384/105/21/254/4 | 841/230/257/350/4 | 168/64/49/54/1 | 807/235/164/381/27 | 4/2/2/0/0 | 1207/533/253/414/7 | 184/154/16/14/0 | 564/276/170/92/26 | 229/112/39/57/21 |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | 333/209/88/33/3 | 328/225/68/26/9 | 94/29/35/30/0 | 269/191/9/69/0 | 111/61/44/5/1 | 383/105/21/254/3 | 773/190/247/332/4 | 162/63/48/50/1 | 769/221/164/357/27 | 4/2/2/0/0 | 1202/531/253/409/8 | 182/152/16/14/0 | 548/266/164/90/28 | 228/111/39/56/22 |
| `bradley.REMOVE_LAST_VARARG` | 24/5/12/7/0 | 21/6/13/2/0 | 200/21/89/90/0 | 13/13/0/0/0 | 98/67/4/27/0 | 20/8/9/3/0 | 107/9/28/70/0 | 71/6/35/30/0 | 22/11/3/8/0 | - | 28/13/10/5/0 | 6/4/2/0/0 | 64/19/31/14/0 | - |
| `bradley.REMOVE_STREAM_DISTINCT` | - | - | 2/0/2/0/0 | - | - | - | - | - | - | - | - | - | 1/1/0/0/0 | - |
| `bradley.REMOVE_STREAM_FILTER` | 3/3/0/0/0 | - | 51/16/20/15/0 | - | - | 10/9/1/0/0 | - | - | - | - | - | - | 4/1/1/2/0 | - |
| `bradley.REMOVE_STREAM_FILTER_STRICT` | 3/3/0/0/0 | - | 51/16/20/15/0 | - | - | 10/9/1/0/0 | - | - | - | - | - | - | 5/1/1/3/0 | - |
| `bradley.REMOVE_STREAM_LIMIT` | - | - | 1/0/0/1/0 | - | - | - | - | - | - | - | - | - | - | - |
| `bradley.REMOVE_STREAM_LIMIT_STRICT` | - | - | 1/0/0/1/0 | - | - | - | - | - | - | - | - | - | - | - |
| `bradley.REMOVE_STREAM_SKIP` | - | - | - | - | - | - | - | - | - | - | - | - | 1/0/0/1/0 | - |
| `bradley.REMOVE_STREAM_SKIP_STRICT` | - | - | - | - | - | - | - | - | - | - | - | - | 1/0/0/1/0 | - |
| `bradley.REMOVE_STREAM_SORTED` | - | - | 3/0/2/1/0 | - | - | - | - | - | - | - | - | - | 1/0/1/0/0 | - |
| `bradley.REMOVE_STREAM_SORTED_STRICT` | - | - | 3/0/2/1/0 | - | - | - | - | - | - | - | - | - | 1/0/1/0/0 | - |
| `bradley.SCREENING_BOOLEAN` | 62/52/4/4/2 | 88/36/31/20/1 | 116/53/9/53/1 | 282/264/9/9/0 | 38/30/6/2/0 | 273/204/24/45/0 | 399/160/106/133/0 | 58/33/6/19/0 | 445/259/50/134/2 | 8/8/0/0/0 | 385/206/47/117/10 | 36/26/4/6/0 | 348/241/19/87/1 | 82/34/14/32/2 |
| `bradley.SCREENING_EMPTY` | 139/120/6/13/0 | 11/8/0/3/0 | 421/173/121/127/0 | 144/126/6/12/0 | 78/65/5/8/0 | 335/236/19/80/0 | 207/89/33/85/0 | 67/39/3/25/0 | 188/88/13/87/0 | - | 103/54/7/40/2 | 22/18/1/2/1 | 375/267/20/78/10 | 53/21/6/22/4 |
| `bradley.SCREENING_NULL` | 296/263/5/28/0 | 460/376/3/81/0 | 226/104/17/104/1 | 1852/1745/13/92/2 | 208/192/1/15/0 | 741/566/21/154/0 | 1764/961/213/588/2 | 158/99/12/47/0 | 902/623/8/270/1 | 64/53/0/11/0 | 1643/1224/43/366/7 | 209/186/4/19/0 | 732/499/17/201/15 | 458/238/24/138/58 |
| `bradley.SCREENING_VOID` | 186/158/17/11/0 | 82/77/3/1/1 | 643/202/170/269/2 | 391/351/20/19/1 | 90/58/1/30/0 | 263/182/17/63/1 | 236/108/45/83/0 | 78/55/5/18/0 | 587/384/52/146/5 | 84/71/2/2/9 | 551/347/26/154/22 | 35/27/5/3/0 | 448/243/53/140/12 | 146/58/14/48/26 |
| `bradley.SCREENING_ZERO` | 35/24/6/4/1 | 579/466/43/68/2 | 119/33/43/43/0 | 221/195/14/11/1 | 32/22/8/0/2 | 83/57/16/10/0 | 98/33/26/39/0 | 95/67/5/20/3 | 562/326/43/178/15 | 2/1/0/0/1 | 1284/903/34/335/8 | 29/19/10/0/0 | 195/113/19/56/6 | 61/36/7/12/6 |
| `bradley.SWAP_ALL_MATCH` | - | - | 4/1/3/0/0 | - | - | - | - | - | - | - | - | - | 2/2/0/0/0 | - |
| `bradley.SWAP_MAP` | - | - | - | - | - | - | - | - | - | - | - | 6/3/2/0/1 | - | - |
| `bradley.SWAP_PARAMS` | 128/81/31/7/9 | 446/206/177/61/2 | 304/88/85/131/0 | 346/264/61/21/0 | 67/52/10/5/0 | 306/202/40/64/0 | 343/109/105/126/3 | 131/81/18/32/0 | 688/259/229/195/5 | 11/6/0/1/4 | 1376/730/225/349/20 | 219/199/14/6/0 | 503/321/98/69/15 | 93/43/24/24/2 |

Seven mutators register **zero mutants in all 14 scopes**: `REMOVE_PREDICATE_AND`, `REMOVE_PREDICATE_OR`, `REMOVE_PREDICATE_NEGATION`, `SWAP_PREDICATE_AND`, `SWAP_PREDICATE_OR` (predicate family — the corpus census has one executable site, in `conductor` `WorkflowExecutor`'s static initialiser, and `<clinit>` is never mutated; the `junit-framework` reserve was acquired but not run), `SWAP_MAP_AKKA` and `SWAP_MAP_MUTINY`. These carry no verdict (declared gap, §14.9).

### 14.3 Pooled sums and verdicts per mutator (`bradley-all`)

Pooled rows are sums over the scopes in which the mutator registered. Verdict rules and evidence grades are those of §4–§6 as amended in the 2026-12-18 threshold-calibration amendment; a `(provisional)` verdict is E2 and has no firm usefulness claim. Evidence-package pointers: **S** `vetting-scorecard.md` (this row, its per-scope cells and classification row), **R** `vetting-results.json` (`pooled` + matching `cells`), **C** `vetting-classifications.jsonl` (sample rows), **M** `vetting-mutants/` (all 14 per-scope JSONLs), **U** `vetting-runs/` (34 run summaries), **X** `vetting-stability.json`, **K** `vetting-composition.json`, **E** `vetting-env.json`, **A** `vetting-agreement.json`.

| Mutator | Scopes | N | K | S | NC | TO | other | grade | verdict | precision (95% CI) | sample n | failed gates | package |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| `bradley.ADD_LAST_VARARG` | 12 | 674 | 127 | 291 | 256 | 0 | 0 | E3 | TUNE | 0.100 (0.040–0.231) | 40 | - | S,R,C,M,U |
| `bradley.CHARSET_ASCII` | 3 | 5 | 1 | 3 | 1 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.000 (0.000–0.561) | 3 | evidence, novelty | S,R,C,M,U |
| `bradley.CHARSET_ISO_8859_1` | 3 | 5 | 1 | 3 | 1 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.000 (0.000–0.561) | 3 | evidence, novelty | S,R,C,M,U |
| `bradley.CLOCK_EPOCH` | 7 | 93 | 16 | 42 | 34 | 1 | 0 | E2 | INSUFFICIENT (provisional) | 0.200 (0.105–0.348) | 40 | stability, evidence | S,R,C,M,U |
| `bradley.ENV_MISSING` | 4 | 5 | 1 | 2 | 2 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.000 (0.000–0.658) | 2 | evidence, novelty | S,R,C,M,U |
| `bradley.FIELD_WRITES` | 14 | 7463 | 4452 | 1750 | 1132 | 120 | 9 | E2 | REWORK (provisional) | 0.690 (0.594–0.772) | 100 | stability | S,R,C,M,U |
| `bradley.FIELD_WRITES_STRICT` | 14 | 7090 | 4209 | 1710 | 1050 | 106 | 15 | E2 | REWORK (provisional) | 0.800 (0.711–0.867) | 100 | soundness, stability | S,R,C,M,U |
| `bradley.LOCALE_TURKISH` | 4 | 21 | 4 | 3 | 14 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.000 (0.000–0.561) | 3 | evidence | S,R,C,M,U |
| `bradley.REMOVE_CHAINED_CALL` | 14 | 5599 | 2495 | 1220 | 1781 | 103 | 0 | E3 | KEEP | 0.925 (0.801–0.974) | 40 | - | S,R,C,M,U |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | 14 | 5386 | 2356 | 1198 | 1725 | 106 | 1 | E3 | KEEP | 0.900 (0.769–0.960) | 40 | - | S,R,C,M,U |
| `bradley.REMOVE_LAST_VARARG` | 12 | 674 | 182 | 236 | 256 | 0 | 0 | E3 | CONDITIONAL | 0.771 (0.714–0.820) | 236 | - | S,R,C,M,U |
| `bradley.REMOVE_STREAM_DISTINCT` | 2 | 3 | 1 | 2 | 0 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 1.000 (0.342–1.000) | 2 | evidence, novelty | S,R,C,M,U |
| `bradley.REMOVE_STREAM_FILTER` | 4 | 68 | 29 | 22 | 17 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.955 (0.782–0.992) | 22 | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_FILTER_STRICT` | 4 | 69 | 29 | 22 | 18 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 0.955 (0.782–0.992) | 22 | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_LIMIT` | 1 | 1 | 0 | 0 | 1 | 0 | 0 | E0 | INSUFFICIENT (provisional) | - | - | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_LIMIT_STRICT` | 1 | 1 | 0 | 0 | 1 | 0 | 0 | E0 | INSUFFICIENT (provisional) | - | - | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_SKIP` | 1 | 1 | 0 | 0 | 1 | 0 | 0 | E0 | INSUFFICIENT (provisional) | - | - | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_SKIP_STRICT` | 1 | 1 | 0 | 0 | 1 | 0 | 0 | E0 | INSUFFICIENT (provisional) | - | - | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_SORTED` | 2 | 4 | 0 | 3 | 1 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 1.000 (0.439–1.000) | 3 | evidence | S,R,C,M,U |
| `bradley.REMOVE_STREAM_SORTED_STRICT` | 2 | 4 | 0 | 3 | 1 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 1.000 (0.439–1.000) | 3 | evidence | S,R,C,M,U |
| `bradley.SCREENING_BOOLEAN` | 14 | 2620 | 1606 | 329 | 661 | 19 | 5 | E2 | CONDITIONAL (provisional) | 0.650 (0.553–0.736) | 100 | - | S,R,C,M,U |
| `bradley.SCREENING_EMPTY` | 13 | 2143 | 1304 | 240 | 582 | 17 | 0 | E3 | KEEP | 1.000 (0.912–1.000) | 40 | - | S,R,C,M,U |
| `bradley.SCREENING_NULL` | 14 | 9713 | 7129 | 381 | 2114 | 86 | 3 | E3 | KEEP | 0.825 (0.681–0.913) | 40 | - | S,R,C,M,U |
| `bradley.SCREENING_VOID` | 14 | 3820 | 2321 | 430 | 987 | 79 | 3 | E3 | REWORK | 0.800 (0.652–0.895) | 40 | timeout | S,R,C,M,U |
| `bradley.SCREENING_ZERO` | 14 | 3395 | 2295 | 274 | 776 | 45 | 5 | E3 | KEEP | 0.850 (0.709–0.929) | 40 | - | S,R,C,M,U |
| `bradley.SWAP_ALL_MATCH` | 2 | 6 | 3 | 3 | 0 | 0 | 0 | E2 | INSUFFICIENT (provisional) | 1.000 (0.439–1.000) | 3 | evidence | S,R,C,M,U |
| `bradley.SWAP_MAP` | 1 | 6 | 3 | 2 | 0 | 1 | 0 | E0 | INSUFFICIENT (provisional) | 0.000 (0.000–0.658) | 2 | timeout, evidence, novelty | S,R,C,M,U |
| `bradley.SWAP_PARAMS` | 14 | 4961 | 2641 | 1117 | 1091 | 60 | 52 | E2 | REWORK (provisional) | 0.660 (0.563–0.745) | 100 | soundness | S,R,C,M,U |

Verdict detail (from the scorecard): 
- `bradley.ADD_LAST_VARARG` — TUNE: precision 0.100 < 0.6; cause unobservable-state 35/36 = 0.972 (CI 0.858-0.995).
- `bradley.FIELD_WRITES` — REWORK (provisional): stability: status flip rate 0.021 over 1753 joined mutants vs <= 0.02.
- `bradley.FIELD_WRITES_STRICT` — REWORK (provisional): soundness: netty/buffer-util N=540 viability 0.976 < 0.98; stability: status flip rate 0.020 over 1689 joined mutants vs <= 0.02.
- `bradley.REMOVE_CHAINED_CALL` — KEEP: gates pass; precision 0.925 (CI 0.801-0.974) >= 0.8; real gaps in 12 scopes; novelty gate PASS.
- `bradley.REMOVE_CHAINED_CALL_STRICT` — KEEP: gates pass; precision 0.900 (CI 0.769-0.960) >= 0.8; real gaps in 12 scopes; novelty gate PASS.
- `bradley.REMOVE_LAST_VARARG` — CONDITIONAL: precision 0.771 (CI 0.714-0.820) below KEEP floor 0.8.
- `bradley.SCREENING_BOOLEAN` — CONDITIONAL (provisional): precision 0.650 (CI 0.553-0.736) below KEEP floor 0.8.
- `bradley.SCREENING_EMPTY` — KEEP: gates pass; precision 1.000 (CI 0.912-1.000) >= 0.8; real gaps in 11 scopes; novelty gate PASS.
- `bradley.SCREENING_NULL` — KEEP: gates pass; precision 0.825 (CI 0.681-0.913) >= 0.8; real gaps in 8 scopes; novelty gate PASS.
- `bradley.SCREENING_VOID` — REWORK: timeout: timeout rate 0.021 vs <= 0.02.
- `bradley.SCREENING_ZERO` — KEEP: gates pass; precision 0.850 (CI 0.709-0.929) >= 0.8; real gaps in 13 scopes; novelty gate PASS.
- `bradley.SWAP_PARAMS` — REWORK (provisional): soundness: pooled viability 0.990 < 0.99; netty/buffer-util N=1376 viability 0.962 < 0.98.

### 14.4 Verdicts per mutator — `pit-defaults` (comparison baseline)

| Mutator | Scopes | N | grade | verdict | precision (95% CI) | sample n | yield | failed gates |
|---|---|---|---|---|---|---|---|---|
| `ConditionalsBoundaryMutator` | 14 | 4539 | E3 | KEEP | 0.800 (0.652–0.895) | 40 | 2.566 | - |
| `IncrementsMutator` | 13 | 563 | E3 | REWORK | 1.000 (0.845–1.000) | 21 | 0.046 | timeout |
| `InvertNegsMutator` | 10 | 267 | E3 | KEEP | 0.969 (0.843–0.994) | 32 | 0.088 | - |
| `MathMutator` | 14 | 9484 | E3 | KEEP | 0.950 (0.835–0.986) | 40 | 2.057 | - |
| `RemoveConditionalMutator_EQUAL_ELSE` | 14 | 15219 | E3 | KEEP | 0.825 (0.681–0.913) | 40 | 7.289 | - |
| `RemoveConditionalMutator_ORDER_ELSE` | 14 | 4539 | E3 | KEEP | 0.850 (0.709–0.929) | 40 | 1.547 | - |
| `VoidMethodCallMutator` | 14 | 8605 | E3 | REWORK | 0.975 (0.871–0.996) | 40 | 4.263 | timeout |
| `BooleanFalseReturnValsMutator` | 14 | 2269 | E3 | KEEP | 1.000 (0.912–1.000) | 40 | 0.545 | - |
| `BooleanTrueReturnValsMutator` | 14 | 3433 | E3 | KEEP | 1.000 (0.912–1.000) | 40 | 1.024 | - |
| `EmptyObjectReturnValsMutator` | 14 | 2689 | E2 | REWORK (provisional) | 1.000 (0.912–1.000) | 40 | 0.648 | stability |
| `NullReturnValsMutator` | 14 | 10070 | E3 | KEEP | 0.975 (0.871–0.996) | 40 | 2.093 | - |
| `PrimitiveReturnsMutator` | 14 | 4075 | E3 | KEEP | 0.975 (0.871–0.996) | 40 | 0.681 | - |

PIT DEFAULTS precision across its 12 mutators: min 0.800 (`ConditionalsBoundaryMutator`, CI 0.652–0.895), Q1 0.925, median 0.975, max 1.000; yield range 0.046–7.289 (median 1.29). Nine PIT mutators earn KEEP, all E3 (`ConditionalsBoundary`, `InvertNegs`, `Math`, `RemoveConditionalMutator_EQUAL_ELSE`, `ORDER_ELSE`, `BooleanFalse`, `BooleanTrue`, `NullReturn`, `PrimitiveReturns`); `EmptyObjectReturnValsMutator` REWORK (provisional, stability flip 0.021 over 94 joined); `IncrementsMutator` and `VoidMethodCallMutator` REWORK (timeout 0.032 and 0.020). Bradley reaches PIT's weakest-precision floor in five mutators (`REMOVE_CHAINED_CALL` 0.925, `_STRICT` 0.900, `SCREENING_EMPTY` 1.000, `SCREENING_NULL` 0.825, `SCREENING_ZERO` 0.850) — the frozen KEEP floor of 0.800 is the PIT DEFAULTS minimum, not its median (0.975).

**Site novelty and unique yield (measured against the PIT run on the same scopes).** `u` = share of mutants at a (class, method, line) with no PIT mutant; `y_u` = sample-share estimate of real-gap survivors at non-PIT sites per kSLOC. PIT baseline rows have novelty N/A (they are the reference set).

| Mutator | N | site novelty u | survivor_load l | yield y | unique yield y_u |
|---|---|---|---|---|---|
| `bradley.ADD_LAST_VARARG` | 674 | 0.539 | 0.662 | 0.066 | 0.050 |
| `bradley.CHARSET_ASCII` | 5 | 0.400 | 0.024 | 0.000 | 0.000 |
| `bradley.CHARSET_ISO_8859_1` | 5 | 0.400 | 0.024 | 0.000 | 0.000 |
| `bradley.CLOCK_EPOCH` | 93 | 0.559 | 0.161 | 0.032 | 0.032 |
| `bradley.ENV_MISSING` | 5 | 0.000 | 0.015 | 0.000 | 0.000 |
| `bradley.FIELD_WRITES` | 7463 | 0.877 | 3.782 | 2.610 | 2.610 |
| `bradley.FIELD_WRITES_STRICT` | 7090 | 0.894 | 3.696 | 2.957 | 2.957 |
| `bradley.LOCALE_TURKISH` | 21 | 0.619 | 0.021 | 0.000 | 0.000 |
| `bradley.REMOVE_CHAINED_CALL` | 5599 | 0.264 | 2.637 | 2.439 | 2.241 |
| `bradley.REMOVE_CHAINED_CALL_STRICT` | 5386 | 0.270 | 2.589 | 2.330 | 2.266 |
| `bradley.REMOVE_LAST_VARARG` | 674 | 0.539 | 0.537 | 0.414 | 0.410 |
| `bradley.REMOVE_STREAM_DISTINCT` | 3 | 0.000 | 0.025 | 0.025 | 0.000 |
| `bradley.REMOVE_STREAM_FILTER` | 68 | 0.250 | 0.144 | 0.137 | 0.033 |
| `bradley.REMOVE_STREAM_FILTER_STRICT` | 69 | 0.261 | 0.144 | 0.137 | 0.033 |
| `bradley.REMOVE_STREAM_LIMIT` | 1 | 1.000 | 0.000 | - | - |
| `bradley.REMOVE_STREAM_LIMIT_STRICT` | 1 | 1.000 | 0.000 | - | - |
| `bradley.REMOVE_STREAM_SKIP` | 1 | 1.000 | 0.000 | - | - |
| `bradley.REMOVE_STREAM_SKIP_STRICT` | 1 | 1.000 | 0.000 | - | - |
| `bradley.REMOVE_STREAM_SORTED` | 4 | 0.250 | 0.037 | 0.037 | 0.025 |
| `bradley.REMOVE_STREAM_SORTED_STRICT` | 4 | 0.250 | 0.037 | 0.037 | 0.025 |
| `bradley.SCREENING_BOOLEAN` | 2620 | 0.182 | 0.711 | 0.462 | 0.441 |
| `bradley.SCREENING_EMPTY` | 2143 | 0.267 | 0.529 | 0.529 | 0.516 |
| `bradley.SCREENING_NULL` | 9713 | 0.336 | 0.823 | 0.679 | 0.679 |
| `bradley.SCREENING_VOID` | 3820 | 0.464 | 0.929 | 0.744 | 0.697 |
| `bradley.SCREENING_ZERO` | 3395 | 0.203 | 0.592 | 0.503 | 0.489 |
| `bradley.SWAP_ALL_MATCH` | 6 | 0.167 | 0.037 | 0.037 | 0.012 |
| `bradley.SWAP_MAP` | 6 | 0.000 | 0.248 | 0.000 | 0.000 |
| `bradley.SWAP_PARAMS` | 4961 | 0.407 | 2.414 | 1.593 | 1.593 |

Only `FIELD_WRITES(_STRICT)` (u 0.877/0.894), `CLOCK_EPOCH` (0.559), `SWAP_PARAMS` (0.407; u is the fraction of mutants at sites PIT also mutates, and its surviving real gaps are at sites PIT flags) and small-N rows clear `u ≥ 0.50`. Every screening mutator and both chained-call mutators fail `u ≥ 0.50` (u 0.182–0.464) because their sites are heavily shared with PIT's conditional/void-call/return mutators — and pass the novelty gate only through `y_u > 0` (0.44–2.27 real-gap survivors/kSLOC at sites with no PIT mutant): they are complementary despite the overlap in site population.

### 14.5 Strict vs non-strict variant pairs

Sites are `(scope, class, method, line)` over the committed survivor sets; unique real-gap survivors are sampled `REAL_GAP` rows whose site has no survivor in the sibling. Base and STRICT carry the same site population almost everywhere; what the STRICT sibling changes is the set of surviving sites and the verdict mix, not the site list.

| Pair | N base / STRICT | survivor sites base / STRICT | shared / base-only / STRICT-only | sampled REAL_GAP base / STRICT | unique REAL_GAP base / STRICT |
|---|---|---|---|---|---|
| `REMOVE_CHAINED_CALL` / `_STRICT` | 5599 / 5386 | 552 / 558 | 547 / 5 / 11 | 37 / 36 | 0 / 1 (`DefaultConfigurationKey.differenceKey:584`) |
| `FIELD_WRITES` / `_STRICT` | 7463 / 7090 | 901 / 873 | 855 / 46 / 18 | 69 / 80 | 3 / 0 (`DefaultFutureListeners.add:53`, `FinalizableReferenceQueue.<init>:230`, `Centroid.addPoint:253`) |
| `REMOVE_STREAM_FILTER` / `_STRICT` | 68 / 69 | 19 / 19 | 19 / 0 / 0 | 21 / 21 | 0 / 0 |
| `REMOVE_STREAM_LIMIT` / `_STRICT` | 1 / 1 | 0 / 0 | 0 / 0 / 0 | 0 / 0 | 0 / 0 |
| `REMOVE_STREAM_SKIP` / `_STRICT` | 1 / 1 | 0 / 0 | 0 / 0 / 0 | 0 / 0 | 0 / 0 |
| `REMOVE_STREAM_SORTED` / `_STRICT` | 4 / 4 | 3 / 3 | 3 / 0 / 0 | 3 / 3 | 0 / 0 |

Reading: the STRICT twin is not an add-on that finds additional novel sites — it re-registers a subset/sibling of the same sites (a `_STRICT` mutant reduces the redundant-write/mutation coverage, hence the smaller N) and contributes at most one to three unique sampled real-gap survivors over its base across 100–10,000 mutants. The three `FIELD_WRITES` base-only real gaps are on the non-strict path; the one STRICT-only real gap is a chained-call difference (`DefaultConfigurationKey.differenceKey`). `REMOVE_CHAINED_CALL` and its STRICT twin pass KEEP on the same evidence; the STRICT sibling costs an extra mutator set for no incremental yield in this sample. Within the stream family the STRICT variants add nothing (identical survivor sites; `REMOVE_STREAM_DISTINCT` has no STRICT twin in the catalogue). `REMOVE_STREAM_LIMIT/_STRICT` and `_SKIP/_STRICT` have one mutant each, all NO_COVERAGE.

**Screening family** (`SCREENING_NULL`, `SCREENING_ZERO`, `SCREENING_EMPTY`, `SCREENING_BOOLEAN`, `SCREENING_VOID`): their survivor-site sets are pairwise **disjoint** (0 shared sites out of 240–430 each) — each mutator replaces a different return/construct value (null, zero, empty, boolean, void), so every sibling adds its own real-gap survivors: `NULL` 33/40 sampled real gaps, `ZERO` 34/40, `EMPTY` 40/40, `BOOLEAN` 65/100, `VOID` 32/40; unique real-gap survivors against the rest of the family equal the full count for each. The family is a yield-by-precision trade: `EMPTY`/`NULL`/`ZERO` KEEP (0.825–1.000), `BOOLEAN` CONDITIONAL (0.650, CI 0.553–0.736, already-empty-or-zero 28/33 non-real survivors), `VOID` REWORK (timeout 0.021, its only failed gate).

### 14.6 Env family and the changed-default re-run

Env-family classification (51 sampled survivors): `CHARSET_ASCII` 3/3 `ENV_CONDITIONED`, `CHARSET_ISO_8859_1` 3/3, `CLOCK_EPOCH` 30 ENV / 8 `REAL_GAP` / 2 `EQUIVALENT` (40 sampled), `ENV_MISSING` 2/2, `LOCALE_TURKISH` 3/3. Pooled env-conditioned share **41/51 = 0.804 (Wilson 95% 0.675–0.890)**; excluding `CLOCK_EPOCH`'s explicit-argument sites 11/11 = 1.000 (0.741–1.000). The 8 `CLOCK_EPOCH` `REAL_GAP` rows are explicit timestamp-argument sites (`new Date(long)`), not ambient reads. Every env mutator is INSUFFICIENT on the evidence gate (N 5–93; none reaches 100), so no usefulness verdict is issued; the env-conditioned share is the §7-decisive number, and it is high.

**Changed-default re-run** (`spring-framework/core-util-env-io-convert`, same scope, `-Xmx1536m -Dfile.encoding=ISO-8859-1 -Duser.language=tr -Duser.country=TR` on the minion, `vetting-env.json`): baseline 4,967 mutants vs `envalt` 4,967, identical identity sets; **16/4,967 statuses changed, all 16 `TIMED_OUT`-related and none in the env family**; of the 5 baseline env-family survivors **0 flipped to KILLED**. Two of the three chosen defaults are the mutants' own targets (`LOCALE_TURKISH` → tr_TR, `CHARSET_ISO_8859_1` → ISO-8859-1), so under this environment those mutants return the unmutated value and cannot be killed — the control cannot show environment-conditioned detectability for them. The 16 timeout flips are run-to-run timeout-window noise (also seen in the stability repeats), not an environment effect. This is the declared result: the meaningful changed-default experiment (a default neither mutant target nor project norm) was not run.

### 14.7 §7 conditions guide with observed numbers

| Condition | Decisive metric | Observed in this corpus | Outcome |
|---|---|---|---|
| Enough data, default-on candidate | gates, then `y`, `p` | 14 pooled rows clear all gates: Bradley `REMOVE_CHAINED_CALL` p 0.925 (0.801–0.974) n 40 y 2.44, `_STRICT` p 0.900 (0.769–0.960) y 2.33, `SCREENING_EMPTY` p 1.000 (0.912–1.000) y 0.53, `SCREENING_NULL` p 0.825 (0.681–0.913) y 0.68, `SCREENING_ZERO` p 0.850 (0.709–0.929) y 0.50; 9 PIT mutators | KEEP 14; 2 Bradley CONDITIONAL (`REMOVE_LAST_VARARG` p 0.771, `SCREENING_BOOLEAN` p 0.650) |
| Rare mutator (N < 100 or < 3 scopes) | reach; verdict INSUFFICIENT | 16 Bradley mutators: 5 E0 (`REMOVE_STREAM_LIMIT/_STRICT`, `_SKIP/_STRICT` N 1 each; `SWAP_MAP` N 6 one scope), 11 E2 (N 1–93; `REMOVE_STREAM_FILTER` 68/69 over 4 scopes; `CLOCK_EPOCH` 93 over 7) | INSUFFICIENT; no usefulness claim |
| Equivalence-prone family (`SWAP_*`, screening) | precision + cause distribution | `SWAP_PARAMS` p 0.660 (0.563–0.745), commutative-args 32/34 equivalences (94.1%), soundness gate fails (netty viability 0.962, 52 crash rows); `ADD_LAST_VARARG` p 0.100, unobservable-state 35/36 = 0.972 (0.858–0.995); screening p 0.650–1.000 with already-empty-or-zero 47 of 87 non-real screening survivors; `SWAP_MAP` p 0 (0/2), `EQUIVALENT` other=2 | REWORK (SWAP_PARAMS soundness), TUNE (ADD_LAST_VARARG), KEEP/CONDITIONAL/REWORK as per mutator |
| Env / charset / locale / clock | env-conditioned share; kill rate under changed default | env-conditioned 41/51 = 0.804 (0.675–0.890); changed-default re-run: 0/5 env survivors flipped, 16/4,967 statuses changed all `TIMED_OUT`-related; N 5–93 | INSUFFICIENT (evidence gate); env share reported, not a precision rate |
| Overlap with stock PIT (screening, chained-call, strict variants) | site novelty `u`, unique yield `y_u` | `REMOVE_CHAINED_CALL` u 0.264, y_u 2.24; `_STRICT` u 0.270, y_u 2.27; screening u 0.182–0.464 with y_u 0.44–0.70; `FIELD_WRITES` u 0.877, y_u 2.61; PIT rows N/A | novelty gate passes via `y_u > 0` for all KEEP screening/chain mutators; no REDUNDANT verdict |
| Stream / predicate / chain / vararg | `y` conditioned on construct density | stream reach tiny: `REMOVE_STREAM_FILTER` N 68 / 4 scopes, p 0.955 (0.782–0.992), y 0.137; `DISTINCT` N 3 / 2 scopes; `SORTED` N 4 / 2 scopes; `LIMIT`/`SKIP` N 1 each, all NO_COVERAGE; predicate 0 mutants in 14 scopes; vararg `ADD` y 0.066, `REMOVE` y 0.414 (12 scopes each) | stream/predicate INSUFFICIENT; vararg TUNE/CONDITIONAL |
| Reactive (framework-gated) | reach in framework-using scopes | `SWAP_MAP` 6 mutants / 3 sites / 1 scope (`reactor-core/util`), p 0 (0/2), 1 TIMED_OUT; `SWAP_MAP_MUTINY` 0 across mutiny's 336 main files; `SWAP_MAP_AKKA` 0; the three reactive scopes reach 9–13 of 35 mutators | applicability finding (no verdict); E0 for `SWAP_MAP` |
| Strict vs non-strict pair | unique real-gap survivors each adds | `REMOVE_CHAINED_CALL` / STRICT: 0 / 1; `FIELD_WRITES` / STRICT: 3 / 0; stream filter/sorted: 0 / 0 (identical survivor sites) | STRICT siblings add ≤ 1 sampled unique real gap; base and STRICT both KEEP for chained call |
| Noisy/legacy suite | stability `f`, timeout rate `t`, survivor load `l` first | stability: bradley-all repeat1 73/5,430 = 1.34% (54 timeout-related), vertx repeat2 46/2,051 = 2.24% (37 timeout-related), PIT repeat1 61/9,722 = 0.63%; timeout gate fails: `SCREENING_VOID` 0.021, `SWAP_MAP` 0.167, PIT `Increments` 0.032, `VoidMethodCall` 0.020; scope timeout rates up to vertx 12.3% bradley / 10.4% PIT | REWORK for `SCREENING_VOID` (timeout), `FIELD_WRITES(_STRICT)` (stability/soundness), `SWAP_PARAMS` (soundness), two PIT timeout mutators; scope-hazard timeout rates documented |
| "Will this help my codebase?" | expected findings = `y` × kSLOC vs triage cost = `l` × kSLOC | corpus 462.672 kSLOC; per-mutator `y` and `l` in §14.3/§14.4 (e.g. chained call y 2.44, l 2.64; screening-null y 0.68, l 0.82; vararg-remove y 0.41, l 0.54; field-writes y 2.61, l 3.78); no corpus-wide ranking | use per-scope cells; scope reach differs widely (e.g. `conductor`/`jackson` vs `guava`) |

### 14.8 Integrity and validity checks

- **Identity join.** Joined on mutant identity with duplicate keys disambiguated by canonical record text (occurrence ordinal); both files cover the same key set per scope and counts match the run summaries. The identity key cannot include PIT's per-mutation index because the committed JSONL drops `indexes`/`blocks` (see findings); duplicate identities occur in every scope (e.g. 156 keys / 498 excess in the pilot bradley-all, 430 / 1,220 in netty, 99 / 287 in jgit). Sample `sample_id`s and the classification rows therefore key on the occurrence ordinal, not PIT's index.

- **Stability repeats** (`vetting-stability.json`): `commons-math3` repeat1 (threads 4→4) and `vertx` repeat1/2; bradley-all repeat1 73/5,430 flips = 1.34% (19 KILLED↔SURVIVED, 54 TIMED_OUT-related), vertx repeat2 (threads 2→2) 46/2,051 = 2.24% (9 K/S, 37 TIMED_OUT-related), PIT repeat1 61/9,722 = 0.63% (36 K/S, 23 TIMED_OUT-related, 2 other). The timeout-prone scopes are intrinsically above the 2% stability gate; `FIELD_WRITES` (0.021), `FIELD_WRITES_STRICT` (0.020), `CLOCK_EPOCH` (0.071 over 14), `EmptyObjectReturnValsMutator` (0.021 over 94) fail it. Stability is measured on two scopes, not all 14.

- **Per-mutator-alone composition check** (`vetting-composition.json`, 12 mutators): the wide `bradley-all` set is composition-contaminated for every mutator sorted before a buffering mutator — a buffering outer mutator replays at `visitEnd` after the shared line/block trackers ran to method end, so blocks/lines move and block-driven verdicts flip. Alone runs show `REMOVE_CHAINED_CALL` 294/387 lines moved, 44 status changes (38 false survivors in the wide run), `FIELD_WRITES` 4 verdict changes, `_STRICT` 4, `REMOVE_CHAINED_CALL_STRICT` 8, `REMOVE_LAST_VARARG` 3, `REMOVE_STREAM_FILTER` 1, `SWAP_MAP` statuses unchanged; `SCREENING_ZERO`/`SCREENING_BOOLEAN` (entry-stamp fix) identical; `SWAP_PARAMS` block-stable (3 timing-noise flips). Presence/counts are identical wide vs alone (0 missing/extra sites). **Caveat:** the scored metrics, classification pools and verdicts in this report are computed from the committed wide runs; the alone runs are the valid per-mutator measurement and were not re-scored. Streaming-mutator precision/verdicts (notably `REMOVE_CHAINED_CALL`/`_STRICT`, `FIELD_WRITES`/`_STRICT`) are therefore provisional on composition as well as on the flags already marked. Wide runs remain valid for presence, reach counts and non-block-driven sites.

- **Double-coding agreement** (`vetting-agreement.json`): 10% stratified sample n = 104 (seed 20261218), overall agreement 0.933, Cohen's κ = 0.822 (passes the κ ≥ 0.6 gate); per-label binary κ `REAL_GAP` 0.813, `EQUIVALENT` 0.842, `ENV_CONDITIONED` 0.790; 7 disagreements — 2 from same-method occurrence ambiguity, 2 from the `ENV_CONDITIONED` clause for unasserted ambient-clock reads, the rest boundary calls on equivalent shortcuts. Labels across all 1,477 rows: `REAL_GAP` 1,165, `EQUIVALENT` 269, `ENV_CONDITIONED` 43.

- **Sample rule.** Start 40 proportional stratified sample over scopes, seed 20261216, extended by +30 where a verdict-relevant Wilson CI straddled a threshold; 1,477 rows drawn (1,041 pre-existing + 436 added in VET 10). Expanded mutators: `FIELD_WRITES`, `FIELD_WRITES_STRICT`, `SCREENING_BOOLEAN`, `SWAP_PARAMS` to 100; `REMOVE_LAST_VARARG` to the exhausted pool of 236 (precision CI 0.714–0.820 still straddles the 0.800 KEEP floor, so its CONDITIONAL is an unresolved boundary). PIT DEFAULTS sample n = 453 across 12 mutators. All drawn rows are classified; no `UNCLASSIFIABLE` label was used, so the 10% cap is not approached.

### 14.9 Evidence grades, what was not exercised, declared gaps

Evidence grades across the 40 pooled rows: **E3 19** (firm verdicts: 8 Bradley — `ADD_LAST_VARARG`, `REMOVE_CHAINED_CALL`, `REMOVE_CHAINED_CALL_STRICT`, `REMOVE_LAST_VARARG`, `SCREENING_EMPTY`, `SCREENING_NULL`, `SCREENING_VOID`, `SCREENING_ZERO` — and 11 PIT), **E2 16** (15 Bradley: `FIELD_WRITES`, `FIELD_WRITES_STRICT`, `SWAP_PARAMS`, `SCREENING_BOOLEAN`, the four count>3 stream pairs and the small-N charset/locale/env/swap-all-match rows; 1 PIT: `EmptyObjectReturnValsMutator`), **E0 5** (`REMOVE_STREAM_LIMIT`, `_STRICT`, `REMOVE_STREAM_SKIP`, `_STRICT`, `SWAP_MAP`). Per-mutator grade is in §14.3/§14.4.

Not exercised on real code, and why:

- **Predicate family (5 mutators; zero mutants in 14 scopes).** Owner-exact bytecode match on `java/util/function/Predicate` combinators; census found 1 executable site in the 14 scopes (`conductor` `WorkflowExecutor`'s static initialiser, and `<clinit>` is never mutated). The one permitted §6 reserve subject (`junit-framework/jupiter-engine`, 11 executable predicate sites, green suite, registered in `scripts/vet-corpus.json`) was acquired but never included in the mutation runs — it has no `vetting-runs/` or `vetting-mutants/` artefact and is outside the 14 scored scopes. Declared gap; next reserve `assertj/assertj`. No verdict above INSUFFICIENT is possible.

- **Reactive `SWAP_MAP_MUTINY` / `SWAP_MAP_AKKA` (zero).** `SWAP_MAP_MUTINY` has 0 candidate sites across mutiny's 336 main sources; `SWAP_MAP_AKKA` had no Java-DSL subject acquired (pekko not in wave 2). `SWAP_MAP` reaches 3 sites (6 mutants) in one scope (`reactor-core/util`) — an applicability result for reactive libraries, which implement operators rather than compose them.

- **`REMOVE_STREAM_LIMIT` / `_SKIP` (and STRICT twins):** 1 mutant each across 14 scopes, all NO_COVERAGE; the only corpus `limit`/`skip` stage is uncovered by its suite. `REMOVE_STREAM_DISTINCT` (3 mutants, 2 scopes) and `REMOVE_STREAM_SORTED(_STRICT)` (4 mutants, 2 scopes) also have E2 samples at n ≤ 3. No stream-limit/skip usefulness verdict is possible on this corpus.

- **Env family (N 5–93 each):** `CHARSET_ASCII`/`CHARSET_ISO_8859_1` 5 mutants over 3 scopes (2 candidate-site scopes plus one), `ENV_MISSING` 5 over 4, `LOCALE_TURKISH` 21 over 4, `CLOCK_EPOCH` 93 over 7 — all below the N ≥ 100 evidence gate; `CHARSET_*` and `ENV_MISSING` also fail the novelty gate (0 unique yield on 2–3 sampled rows).

- **Small-reach swap mutators:** `SWAP_ALL_MATCH` 6 mutants / 2 scopes; `SWAP_MAP` 6 / 1. `SWAP_PARAMS` has the large sample (n 100) and is REWORK on soundness (netty viability 0.962, 52 crash records).

- **Not measured (unchanged from §11):** bug detection on real bugs, mutation-score improvement, performance beyond the per-run elapsed recorded in `vetting-runs/`. The 14 scopes are all from 14 distinct projects (no scope repetition of a project); corpus-growth triggers beyond the registered subjects were not applied (no contradiction/reversal triggers fired — no DROP was proposed).

### 14.10 Scope hazards and run notes

Timeout rates and runtime per scope are recorded in `vetting-runs/`; the scorecard per-scope tables carry `timeout`, `viability`, `kill`, `survivor_load`, `reach`, `site_novelty` per cell. Notable: `vertx` `bradley-all` timeout 0.123 and `mutiny` 0.052 exceed the 2% timeout gate at scope level (`spring-framework` 0.027); `netty` has 81 RUN_ERROR + 7 MEMORY_ERROR records in `bradley-all` and 49 RUN_ERROR + 11 MEMORY_ERROR in `pit-defaults` from deterministic minion SIGSEGV crash episodes on Unsafe/direct-buffer code (VET 5n), with `SWAP_PARAMS` netty viability 0.962; `guava` has 4 NON_VIABLE and a `FinalizableReferenceQueue` class-initialiser hazard; `jts` has one `MEMORY_ERROR` in `pit-defaults` only. Per-mutator timeout gate failures: `SCREENING_VOID` 0.021 and `SWAP_MAP` 0.167 (small N), PIT `IncrementsMutator` 0.032 and `VoidMethodCallMutator` 0.020. Repeats and alone runs moved statuses mainly through `TIMED_OUT` (see §14.8). These are documented, not re-run away; findings are in `vetting-findings.md`.

### 14.11 Cleanup (2026-12-18)

**Validation before deletion** (on the committed results; no cache needed):

- `python3 scripts/vet_score.py --no-write` — exit 0 (9.0 s), printing all scope, pooled and classification tables.
- A scratch check gzip-parsed all 49 `docs/research/vetting-mutants/*.jsonl.gz` (49/49 parsed, 0 errors) and ran `vet_score.verify_counts` against the matching `docs/research/vetting-runs/*.json` for the 34 paired runs (total and status distribution equal for all 34; 0 mismatches). The remaining 15 JSONLs are the per-mutator-alone/diagnostic runs cited by `vetting-composition.json`; they have no run summary JSON (recorded as a finding) and were parse-checked only.
- Every `sample_id` in `vetting-classifications.jsonl` (1,477 rows) and `vetting-classifications-double.jsonl` (104 rows) resolved in `docs/research/vetting-sample.jsonl`: 0 unresolved in both.
- Recomputing `vet_score.score(...)` from the committed JSONLs, run summaries, registry and classifications produced a dictionary identical to the committed `docs/research/vetting-results.json` (`results identical to recomputation: True`).

**Deleted.**

- `$BRADLEY_VET_HOME` (`~/.cache/bradley-vet`) in full: `src/` 1.5G checkouts, `runs/` 185M, `context/` 6.8M, `context-preVET8/` 3.1M, per-project `classes/`/`tests/`/`cp.txt` build outputs, build/run logs and probe outputs (2.1G total). Per §3 nothing is retained in the cache; results under `docs/research/` untouched.
- Host `/tmp` leftovers from this tranche: 18,537 empty `/tmp/vertx-cache-*` directories from the vertx runs (~74 MB) and 6 scratch files (`vet9a_score.txt`, `vet9b_score.out`, `vet9b_score2.out`, `vet_cls_a`, `vet_src_a`, `vet_tables.md`). Older `/tmp/bradley*` files predate the tranche and were left.

**Disk.** `df -h /` before: 460G size, 198G used, 239G available (46%). After: 460G size, 196G used, 241G available (45%). `du -sh ~/.cache/bradley-vet` before: 2.1G; after: path absent (`$BRADLEY_VET_HOME` contains no corpus checkout).
