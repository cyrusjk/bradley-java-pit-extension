# Reporting surface — requirements working draft

**Status:** pre-contract. This is the starting point for working out requirements and an
implementation plan, not a contract. The open questions in §4 are the decisions to settle before
any contract (FULL pipeline) is written.
**Author:** Project maintainer
**Last updated:** 2026-12-15

Three cross-cutting gaps, found by reading the code rather than the design. They share one theme:
**the data model is richer than anything a human can see.** Each section states the current state
(grounded in the source), the gap, and the questions to settle.

---

## 1. What a survivor tells the operator (remediation)

### Current state

The only thing a run emits end to end is `baseline.jsonl` — one JSON line per mutant:
`{h, op, d, s, t}` = content hash, operator id, delta signature, status, killing test
(`CollectorListenerFactory` → `Baseline.write`).

- Status is **9-valued and first-class** (`MutantStatus`): `KILLED`, `SURVIVED`, `EQUIVALENT`,
  `NO_COVERAGE`, `TIMED_OUT`, `MEMORY_ERROR`, `NON_VIABLE`, `RUN_ERROR`, `UNSTABLE_KILL`.
  `EQUIVALENT` is deliberately not folded into `SURVIVED` so it does not deflate the score.
- The SARIF writer is now **wired** (P5.2 Amendment 1): `CollectorListenerFactory.runEnd` writes
  `bradley.sarif` alongside `baseline.jsonl`, and each non-killed result carries the mutant's stable
  identity as `partialFingerprints` (`methodContentHash`, `operator`, `deltaSignature`) for cross-run
  correlation. Status is **still flattened** to a two-level `error`/`warning` distinction (see R1).
- **No remediation anywhere.** `MutationFinding.description` is the *mutation's* description (what
  the operator did), not guidance. There is no "reviewer action", no access-path role, no suggested
  fix.

### `findings.jsonl` schema (P5.4 Amendment 1)

One JSON line per mutant in `<reportDir>/findings.jsonl`:

| key | value |
|---|---|
| `h`, `op`, `d` | the stable key triple (method content hash, operator id, delta signature) |
| `file`, `line` | source location |
| `desc` | the mutation's own description |
| `domains` | `string[]`, union of the owning tests' `@Domain` labels, `[]` when ungrouped |
| `acknowledgement.element` | the `@Survivable` declaring test element (`Class` or `Class#method`), or `null` |
| `acknowledgement.text` | the annotation's `text`, `""` when absent |
| `acknowledgement.domains` | `string[]`, the declaring element's `@Domain` labels, `[]` when none |

### The gap

A survivor tells the operator *where* (file:line) and *what* (operator) but never *what to do*.
`docs/agent/DESIGN.md §5` already sketches the richer model that is not implemented: a status taxonomy where
each row carries a reviewer action —

| Status | Meaning | Reviewer action |
|---|---|---|
| SURVIVED | test gap | write a test |
| UNFALSIFIABLE | reflectively accessed state; not assertable in a unit test | none — not a failure |
| INEFFECTIVE | equivalent by construction | none, or mark equivalent |
| DEAD | nothing reads this state | delete the code |

— plus the "default to mutate on uncertainty, record a reason for every suppression, count
suppressions in the report" rule (§5). None of this reaches the code: the 9-value enum is bare, and
even the (now wired) SARIF writer flattens status to a two-level `error`/`warning` distinction, losing
the `EQUIVALENT`/`NO_COVERAGE`/`DEAD`/etc. signal.

### Open questions

1. Do we adopt the four-role access-path taxonomy from §5 over the current 9-value enum, or extend
   the 9 values with a per-status remediation hint? The two are not the same axis: one is *why the
   mutant is not killed* (9 statuses), the other is *what the operator should do* (4 actions).
2. Is remediation **canned per operator** (each operator ships a one-line "a survivor here means …")
   or **derived** (access-path role + status → action)? Canned is cheap and always available;
   derived is honest but needs the access-path model (§5) built first.
3. Is SARIF still the sole output (the `C13` decision), or does "better than PIT's HTML" mean a
   first-class human-facing render? These are not mutually exclusive — see §4.

**Shipped in P8.6 (2026-12-15): the access-path model and the taxonomy** (contract `P8.6.md`).
Every finding now carries its access-path facts — the mutated type's inferred **typeRole** (plain
service, framework bean, config holder, entity / DTO / serialised record, generated, test double /
wiring, or unclassified), the operator's matrix column (`fieldWrite`, `screening`, plus the
`contractRemoval` / `declarative` columns no shipped operator emits yet), the matrix's **policy**
(mutate / suppress / relocate) with a recorded reason, the relocation target when one exists, and
whether the mutated state is read directly in analysed code. Inference is heuristic over class
bytes (annotation simple names, superclass, synthetic members), defaults to mutate on uncertainty,
and never suppresses without a reason. The report grows a `<section id="taxonomy">` — the four §5
classifications derived downstream (SURVIVED test gap, UNFALSIFIABLE reflectively accessed or
generated, INEFFECTIVE by C5 delta equality, DEAD nothing reads the state) plus the suppression
and relocation counts per type role; the explain trace's mutant record gains `accessPath` and
`classification`. No `MutantStatus` value is added. R2 can now consume `Taxonomy.reviewerAction()`
and the facts; rendering the remediation text stays R2's work.

**Shipped in R2 (2026-12-16): per-status remediation** (contract `R2.md`). Every finding now
carries a derived **remediation** — the reviewer `action` and the `reason` that selected it —
computed from its status and the P8.6 taxonomy classification (typeRole × operatorRole/policy ×
stateRead × duplicate delta signatures): SURVIVED → `write a test`, UNFALSIFIABLE → `none — not
assertable in a unit test` (suppressed or relocated), INEFFECTIVE → `none, or mark equivalent`
(duplicate delta signature), DEAD → `delete the code`. Any finding the taxonomy does not classify —
every non-survivor status — defaults to the safe `write a test` action with a reason naming the
status that defaulted; no `MutantStatus` value is added and no finding is filtered. The
remediation appears as `remediation:{action,reason}` on every `findings.jsonl` line (killed
included), as `bradley/reviewerAction` and `bradley/remediationReason` on each non-killed SARIF
result's `properties`, as an `<span class="action" data-reviewer-action data-reason>` on every
mutant annotation in the report's Coverage tab, and (follow-on, 2026-12-16) as
`remediation:{action,reason}` on every mutant record in the `--explain` trace, all from the same
derivation over the full finding set. The taxonomy section's classification rows now
line up with the §5 wording (`SURVIVED — write a test`).

**Shipped in C5 (2026-12-16): semantic delta signatures** (contract `C5.md`). The delta signature
in the key triple is no longer the positional instruction indexes where the operator's mutation
description names its target: `sem:<effect>:<target>@L<line>` (for the field-write operators,
`field-write-removed:<field>` and `field-default-written:<field>`), so `bradley.FIELD_WRITES` and
`bradley.FIELD_WRITES_STRICT` on the same field and line share a delta and surviving pairs classify
INEFFECTIVE (0 → 19 findings on the dogfood corpus, 18 of them the semantic field-write pairs).
Where no target can be read (generic descriptions, missing description or source line), the
signature falls back to the previous positional indexes with a recorded reason:
`pos:<indexes>#no-target` / `#no-description` / `#no-source-line`. The `d` field in
`baseline.jsonl`, `findings.jsonl`, SARIF and the explain trace carries the new string; no
`MutantStatus` value or finding is added or removed.

**Amended in C5 Amendment 1 (2026-12-16): cross-class lambda/stream targets.** Stream-stage
removals and PIT's boolean-return-true mutants are now semantic too: `LambdaTargetIndex` resolves
the predicate/method-reference handle from the call site's constant pool, giving
`sem:stream-<stage>-removed:<target>@L<line>` (tagged with the method reference or a synthetic
lambda's canonical owner + body line, never the compiler ordinal), and a boolean-true mutant
consumed by a stage shares that stage's signature at the call-site line. The same stream stage
under two operators, or a stage removal and a lambda-returns-true mutant in its predicate, now
collapse to one delta; surviving pairs in one method classify INEFFECTIVE. No key, status or report
surface change — only the `d` string moves for those descriptions. Dogfood baseline: INEFFECTIVE
duplicate-signature findings 18 → 24 among survivors (three new SWAP/STRICT survivor pairs), 2114
mutants / 2037 killed (96.4%) with all new logic mutants killed except the six recorded in
`docs/history/dogfood-backlog.md`.

**Amended in C5 Amendment 2 (2026-12-16): non-boolean lambda effects.** PIT's arithmetic
(`Replaced <from> with <to>`) and return-value (`replaced ... for <owner>::<method>`) descriptions
are now semantic too, under their own effects (`arithmetic-replaced-<from>-to-<to>`,
`boolean-return-false`, `return-zero`, `return-empty-string`, `return-null`, `return-empty-*`), with
the target resolved from the mutant's own location or the description and canonicalised through
`LambdaTargetIndex` (synthetic lambdas become owner + body line, never the compiler ordinal).
Non-boolean effects keep their own signature and do not collapse with a stream-stage removal; only
boolean-true shares the stage delta. No key, status or report surface change — only the `d` string
moves for those descriptions. Dogfood: 25 INEFFECTIVE findings before and after, 2114 → 2127
mutants (the 13 added `DeltaSignature` mutants, all killed), key-identical across two runs;
`docs/claims.md` tests 843 → 847.

**Shipped in P8.1/P8.3 (2026-12-14): the survivable report section and history bars** (contracts
`P8.1.md`, `P8.3.md`). This is the "Phase 8" rendering P7.2 deferred: `bradley-report.html` carries
`<section id="survivable">` — every acknowledged mutant (any verdict, timed out included) grouped per
declaring test element and per `@Domain` label, each line item with the mutation's own description,
its status, the author's `text` where present, and a per-run history bar — alongside the
exclusion-aware totals (`data-killed`/`data-survived`/`data-acknowledged`/`data-score`). The bar is
one `<span>` cell per recorded run in the mutant key's own delta-log window (oldest first, never
crossing a rebaseline) plus one final cell for the current run from the finding; green = KILLED, red
= SURVIVED, gray = every result that indicates neither pass nor fail (TIMED_OUT, EQUIVALENT,
crashes, NO_COVERAGE, no-data); a missing/unreadable delta log renders no bar cells, not a fake bar.
Ordering is deterministic (a total sort key, `TreeMap` groups), no `MutantStatus` value is added, and
suppression stays a classification.

---

## 2. Observability of a mutation scenario (logging / explain)

### Current state

SLF4J (`slf4j-api`; Lombok `@Slf4j` generates the field) under `bradley.pit.*` logger names,
plus a few `System.err` writes. Level convention, matching PIT's own pattern: INFO for
lifecycle, DEBUG/FINE for detailed flow, WARNING for recoverable issues. The critical
flow-point inventory is in `logging.md`. The plugin ships the facade only — the host JVM
supplies the binding (none found → SLF4J's documented NOP default),
so a run that wants the console warnings puts a binding on PIT's classpath; `slf4j-jdk14` is
test-scoped, bridging the facade to JUL so the warning-capturing tests keep working. Migrated
from JUL 2026-12-15.

- **Generation-time skip reasons** (why a mutant was *not* produced): `AbstractFrameMutator`
  `warnSkipped()` (stack shape not established); per-operator warnings in `RemoveCallBase`,
  `RemoveFieldWriteBase`, `SwapParamsBase`, `VarargMutatorBase`, `SwapMapAkkaMutator` (jump targets,
  arity, opaque receivers); `CommutativeMethods` (resource-list read failures).
- **Reuse verification** (P6.5) writes to `System.err`: `verdict changed for class.method:line` plus
  a summary count.

### The gap

There is **no per-mutation-scenario trace**. If a mutant *survives*, nothing logs why — it simply
lands in the report. If a mutant is skipped, there is a reason; if it survives, there is silence.
`--explain` (P3.2) is explicitly deferred ("provenance has nothing to resolve until
annotation-driven policy exists; will ship as a report option with the first such policy feature").

A user who wants "more info about this mutation scenario" today gets: a skip reason if it was
skipped, and nothing if it survived.

### Open questions

1. What is the smallest useful "explain" — the provenance a mutant would need to carry to answer
   "why is this here / why did it survive"? Candidates: the operator's applicability decision, the
   coverage of the mutated line, the killing-test absence, the suppression reason (if suppressed).
2. Is the enablement model a **verbosity flag** (JUL level, `-v`), a **structured per-mutant trace**
   written alongside the baseline, or both?
3. Does `--explain`'s deferral still hold, or does this gap reopen it? (Its stated trigger — "the
   first annotation-driven policy feature" — has not shipped, so by the existing decision it stays
   deferred; this write-up is the place to re-litigate that if wanted.) Re-litigated 2026-12-15
   and built — see the P3.2 note below.

**Shipped in P3.2 (2026-12-15): the explain surface.** `--explain` ships as a report option on the
`bradley` feature (contract `P3.2.md`), carrying the axis-4 ruling. Console logging is on by
default, disableable via the `explainConsole` parameter or the `report.explain.console` key; the
trace file is off unless a path is specified — the `explainPath` parameter or the
`report.explain.path` key — with a separate disable key (`explainDisabled` parameter /
`report.explain.disabled`) so a run can skip writing, leaving a previous trace file untouched,
without removing the path. Resolution is params > config > default. The console block prints the
effective policy — every explain switch and every P8.2 report key — with the origin of every rule
(shipped default / config key / feature parameter); the trace file (JSONL) leads with the same
policy record and then carries one provenance record per mutant: why it exists (operator,
description, location, status, killing test) and which rule decided its handling — the stake,
acknowledgement and domain rules with annotation origins, the acknowledgement naming its declaring
element. Generation-time skip reasons stay on the run-log channel: a skipped mutant produces no
result and carries no key, so the trace — keyed on results — does not recapture them. Each mutant
record also carries the R2 derived `remediation:{action,reason}` (follow-on, 2026-12-16),
computed over the full finding set from the same derivation as `findings.jsonl`, the HTML report
and SARIF.

---

## 3. Metrics collected and their consumers

### Current state

- **Collected per mutant:** status + killing test name (`ResultCollector` → `Map<MutantKey,
  MutantResult>`), persisted to `baseline.jsonl`.
- **Longitudinal (P4), built:** the append-only delta log (`DeltaLog`, P4.1), transition
  computation (`TransitionComputation`, P4.2), reconstruction (`HistoryStore`), and analyses
  (`HistoryAnalyses`, `StructuralAnalyses`, `OperatorYield`, `SurvivalRate`).
- **Aggregate event series (P6.6), not built:** one JSON line per run — mutation score, coverage %,
  per-status counts, mutant total, duration, timestamp, commit SHA — append-only, retention
  configurable.

### The gap

Two distinct gaps, often conflated:

1. **The aggregate layer is missing.** No run-level metrics (score, coverage, duration, commit) are
   collected or persisted. PIT computes the score natively but Bradley does not capture it.
2. **Nothing renders to a human.** The longitudinal analyses are queryable only via the Java API /
   JSONL; no report, table, or trend view surfaces any of it. The query surface answers "is my
   suite getting better, where, why?" but only to a program that calls `HistoryStore`, not to a
   person.

### Open questions

1. Does P6.6 subsume the "metrics" requirement, or is it a separate concern from surfacing the
   already-built P4 analyses? (P6.6 is *collection*; the P4 analyses are *computation*; neither is
   *presentation*.)
2. What is the minimal useful metric set for the first human-facing render — mutation score +
   per-status counts + trend, or does it start with the P4.3 "changed-code score per commit cohort"?
3. Which metrics are **gate inputs** (ratchet thresholds) versus **report content**? They have
   different correctness bars.

---

## 4. Cross-cutting decisions to settle first

These are entangled; answering one changes the others, so they are listed together rather than per
section. **D1 is deferred (2026-12-11):** the config surface is identified first (§4.1) — the
report may carry several switches and possibly a flag for a separate config.

| # | Decision | Options | Why it gates the rest |
|---|---|---|---|
| D1 | Primary human-facing lens | delta-first (what changed since last run) vs status-taxonomy (what action per survivor) vs score-first (the number) | decides the report shape and therefore the data each layer must surface |
| D2 | One format or layered | SARIF-only (C13) vs SARIF + a human render vs human render only | decides whether the SARIF writer gets wired, replaced, or supplemented |
| D3 | Remediation source | canned per operator vs access-path-derived (needs §5 model) | derived remediation requires building the access-path model, which is a whole work item |
| D4 | `--explain` reopen | keep deferred vs build a minimal provenance now | decides whether §2 is a work item or a note |
| D5 | Metrics: collect vs surface vs both | P6.6 collection, P4.3 surfacing, or a single merged item | decides whether P6.6 stays as written or absorbs the reporting work |

### 4.1 Config surface — scoping in flight (started 2026-12-11)

**Ruled by the maintainer (2026-12-11):**
- **Absent = default, not "off."** No params and no config → the tests run and Bradley emits
  no artifacts (or empty ones). The model is keys-with-defaults, not on/off switches.
  Consequence to settle at contract time: today's listener writes `baseline.jsonl` +
  `bradley.sarif` unconditionally under `reportDir`; under absent=default those become
  config-gated, default quiet.
- **Axis 2 (report sections): settled** — per-section toggles (delta / status taxonomy /
  metrics / remediation) are a switch axis; D1 decides which sections exist.
- **Axis 3 (remediation): settled, simplified** — one on/off for remediation messages;
  custom text overrides canned. "Canned is inferior to custom" is a post-1.0 check, not a
  design input.
- **Axis 6 (delivery): settled and confirmed** — params *and* a config file, plus a default
  config shipped in resources. Params support experimentation and dynamic generation; a
  config file persists them; config keys and param keys are identical where possible.
  Precedence (confirmed by the maintainer, 2026-12-11): params > config file > shipped
  default — consistent with `config > annotation > default` (decisions.md, 2026-12-10).
- **Axis 1 (output selection): ruled** — consider CSV and XML outputs alongside SARIF and the
  human render. PIT already ships them: `CSV`/`XML` listener factories (HTML is the CLI
  default), selected via `--outputFormats`, matched against the factory `name()`
  case-insensitively — an unknown name is a hard `PitError`. Bradley's `bradley` format
  already rides this mechanism (`CollectorListenerFactory.name() == "bradley"`). PIT's
  CSV/XML carry PIT's own data model (`mutations.csv`/`mutations.xml`); extending them for
  Bradley's fields (stake level, delta info) means Bradley-owned format factories — which
  fields land in which format is a contract-time design item.
- **Axis 4 (verbosity/explain): ruled** — two switches. Console logging: on by default,
  disableable via config or flags. Trace file: off unless explicitly specified.
  **Addendum (same day):** the trace file's output path is a specifiable key (established
  path-param shape) plus a *separate disable key* — so a run can skip writing, leaving a
  previous trace file untouched, without taking the path out of config/command line.
  Disable is typically a command-line override; present in config for parity. Resolution:
  the standard chain params > config > default.
- **Axis 5 (gate inputs): ruled** — keep PIT's native flags (`--mutationThreshold`,
  `--maxSurviving`, `--coverageThreshold`, `--failWhenNoMutations`); add one new gate — a
  threshold on the deltas, active only when delta tracking (`historyPath`) is enabled.
  Fail-on-specific: `@Stake` (level + `mutators` + test-side placement) with CRITICAL already
  fails a run (wired, P7.1 O7). `@MustKill` shelved 2026-12-11 (collapsed into the wired
  `@Stake(CRITICAL, mutators=…)`); `@Survive` becomes `@Survivable(mutators, text?)` —
  designed, not built.

**Established precedents in the codebase:** path params on the `bradley` feature
(`historyPath`, `coveragePath`, `coverageRetention`); a numeric knob
(`bradley-reuse(verifyRate[…])`, P6.5). Deferred doctrine bounding the config file: P3.3
waits until it "carries policy PIT cannot express"; format decided (TOML + YAML, two
spellings of one IR — DESIGN open questions §7); P6.1's revisit trigger names a `[history]`
section.

**PIT config conventions (verified against the pitest 1.30.2 jars + CLI, 2026-12-11):**
- `--pluginConfiguration key=value,…` → `ReportOptions.freeFormProperties` → handed to every
  `MutationResultListenerFactory.getListener(props, args)` as its first argument. The native
  plugin-config channel already reaches Bradley's factory — today the factory ignores `props`
  and reads `args.settings()` only.
- `--configDir` — **dead plumbing, verified end to end:** added 2026-02-25 (upstream commit
  `61abe1e7`, "make config directory available to commandline and gradle" — +20 lines: the
  CLI flag and its `ConfigOption` entry, nothing else). Upstream source: nothing reads
  `ReportOptions.getConfigDir()` — the Maven plugin maps its own `configDirectory` parameter
  into it, and no file is ever loaded from the directory. The shipped core/entry/command-line
  jars have zero consumers. The commit message points at the gradle plugin (a separate
  artifact, not verifiable from this repo) as the intended consumer. Implication: PIT's
  config-file direction is nascent — a Bradley config file collides with nothing, and
  `--configDir` is a dormant hook.
- Other native channels: `--features` params (`settings()`), `--outputFormats` (see the
  axis-1 ruling for the resolution mechanism).
- PIT already gates builds natively: `--mutationThreshold` (score floor), `--maxSurviving`
  (survivor ceiling), `--coverageThreshold`, `--failWhenNoMutations` (default true).
- No native PIT config-file format exists in the CLI flow — a Bradley config file is a new
  artifact, not a collision with a PIT file convention.

**Open — design items for contract time (the axis rulings above settle the surface; these
are the remaining choices inside it):**
- Which Bradley fields land in which output format (SARIF / human render / CSV / XML
  extension).
- The `--configDir` hook: use it for the Bradley config file, define our own location, or
  propose a consumer upstream (the worklog's existing upstream-follow-up item).

**Shipped in P8.2 (2026-12-15): the TOML config surface.** A run points the `bradley` feature at a
TOML file with `configPath` (`--features +bradley(configPath[/path/to/bradley.toml])`); absent
`configPath` and absent keys take the shipped defaults (a key-with-defaults model). The file
controls the report switches and output selection, with keys identical to their feature-parameter
spelling where one exists:

| key | type | default | effect |
|---|---|---|---|
| `report.sections.totals` | bool | `true` | render `<section id="totals">` in `bradley-report.html` |
| `report.sections.survivable` | bool | `true` | render `<section id="survivable">` in `bradley-report.html` |
| `report.sections.history_bars` | bool | `true` | render the P8.3 history-bar cells |
| `report.output.path` | string | the run's `reportDir` | directory for `baseline.jsonl`, `bradley.sarif`, `findings.jsonl`, `bradley-report.html` |
| `report.output.sarif` | bool | `true` | write `bradley.sarif` |
| `report.output.report_file` | string | `bradley-report.html` | HTML report file name (P8.5) |
| `report.output.baseline_file` | string | `baseline.jsonl` | baseline file name (P8.5) |
| `report.output.findings_file` | string | `findings.jsonl` | findings file name (P8.5) |
| `report.output.sarif_file` | string | `bradley.sarif` | SARIF file name (P8.5) |

Table headers (`[report.sections]`, `[report.output]`) and dotted keys are both accepted; `#`
comments, booleans and quoted strings are supported. The parser refuses unknown keys/tables,
duplicates, wrong types, negative integers and blank/unusable paths before any mutation work
(`IllegalArgumentException` naming the key or line), and a missing `configPath` file fails loudly.
Keys unnamed in the file merge with the defaults, so a one-key file changes only that key. The
directory named by `report.output.path` is created if absent. The shipped default config in
resources and the YAML spelling stay deferred — the 2026-12-15 ruling keeps both out of P3.3.

**Shipped in P3.3 (2026-12-15): the state and gating settings.** The same TOML file extends to the
four non-report `bradley` feature parameters, grouped by concern in human-readable tables and
resolved params > config > default, the chain P3.2 established for the explain switches:

| setting | feature parameter | config key | default when absent |
|---|---|---|---|
| delta log path | `historyPath` | `history.path` | no delta log |
| coverage series path | `coveragePath` | `coverage.path` | no coverage series |
| coverage retention | `coverageRetention` | `coverage.retention` | unbounded |
| domain survivor threshold | `domainFailThreshold` | `domain.fail_threshold` | no domain gating |
| exclusion globs | `excludeGlobs` | `exclusions.globs` | no exclusions |

A feature parameter wins over the config key; the config key wins over the shipped default. The key
set is closed: a key or table no shipped parameter backs is unknown and fails, naming it. The
explain policy block (P3.2) is unchanged — these are state and gating settings, not mutation
policy — and the keys stay nameable through the config surface's explicit-key tracking. An example
file:

```toml
# bradley.toml — a run's configuration; --features +bradley(configPath[/path/to/bradley.toml])

[report.sections]                    # the report's blocks (P8.2)
totals = true
survivable = true

[report.output]
sarif = true

[history]                            # the delta log (P3.3; the historyPath parameter)
path = "build/bradley/history.jsonl"

[coverage]                           # the coverage series (P3.3; coveragePath/coverageRetention)
path = "build/bradley/coverage.jsonl"
retention = "30"

[domain]                             # per-domain survivor gating (P3.3; domainFailThreshold)
fail_threshold = "payments=2"

[exclusions]                         # glob exclusions (P3.5; excludeGlobs)
globs = "com.foo.Legacy*,com.foo.Bar#toString"
```

**Shipped in P3.5 (2026-12-15): glob exclusions.** A comma-separated list of PIT `Glob` patterns
(the class-glob vocabulary PIT's `targetClasses`/`excludedClasses` use; `**.` package prefix,
literal `$`, leading `~` for raw regex) excludes matching mutation targets at Bradley's collection
seam: a pattern matches the mutant's dotted class name or its `ClassName#methodName` address. Every
excluded mutant leaves every derived record — findings, results, baseline, delta, SARIF, totals,
the domain threshold and the CRITICAL stake gate — and records the first configured pattern that
matched (the reason), the address, the operator and the status. The report gains
`<section id="exclusions" data-excluded="N">`: a `By pattern` list with every configured pattern's
match count in configured order — including zero-match patterns marked `matched nothing` — then the
excluded mutants grouped by pattern. The explain trace gains one `{"kind":"exclusion", …}` record
per excluded mutant, after the mutant records, carrying the pattern and the channel origin
(`parameter excludeGlobs` or `config exclusions.globs`). An invalid pattern fails at listener
creation naming the pattern and position. PIT's `excludedClasses`/`excludedMethods` remain the
engine-level selection flags (mutants never generated, bare method names, no per-mutant reason);
Bradley's surface fills the gap those leave with the class-qualified method lane, the recorded
reason and the visible counts. PIT's own totals stay unfiltered (the 2026-12-11 ruling).

**Enumeration of what can be configured.** Every configurable thing on the `bradley` surface, its
delivery channels, and its default. A feature parameter (the `--features +bradley(name[value])`
channel) wins over a config key, which wins over the shipped default. This is the whole surface —
a key or parameter beyond it is unknown:

| concern | feature parameter | config key | default |
|---|---|---|---|
| config file location | `configPath` | — (names the file) | no config file |
| report totals section | — | `report.sections.totals` | `true` |
| report survivable section | — | `report.sections.survivable` | `true` |
| report history bars | — | `report.sections.history_bars` | `true` |
| report output directory | — | `report.output.path` | the run's `reportDir` |
| report SARIF artifact | — | `report.output.sarif` | `true` |
| report HTML filename | — | `report.output.report_file` | `bradley-report.html` |
| baseline filename | — | `report.output.baseline_file` | `baseline.jsonl` |
| findings filename | — | `report.output.findings_file` | `findings.jsonl` |
| SARIF filename | — | `report.output.sarif_file` | `bradley.sarif` |
| explain console logging | `explainConsole` | `report.explain.console` | `true` |
| explain trace path | `explainPath` | `report.explain.path` | unset — trace off |
| explain trace disable | `explainDisabled` | `report.explain.disabled` | `false` |
| delta log path | `historyPath` | `history.path` | unset — no delta log |
| coverage series path | `coveragePath` | `coverage.path` | unset — no coverage series |
| coverage retention | `coverageRetention` | `coverage.retention` | unbounded |
| domain survivor threshold | `domainFailThreshold` | `domain.fail_threshold` | unset — no domain gating |
| exclusion globs | `excludeGlobs` | `exclusions.globs` | unset — no exclusions |

**Shipped in P8.4 (2026-12-15): canned mutation sets.** PIT resolves `--mutators` names against one
registry — every mutator service grouped by name, plus every `MutatorGroup` service's named groups
(`DEFAULTS`, `STRONGER`, `ALL`, and Bradley's family aliases). Those names are registered in code,
so a user could not define their own set without writing Java. P8.4 closes that gap with a user
sets file, loaded into the same registry through the same `MutatorGroup` mechanism — selection
stays PIT's own flag and PIT's own semantics (`-NAME` exclusion, `ALL`, dedup by globally unique
id, an unknown name failing with PIT's unknown-mutator error), from every launcher:

```toml
# bradley-mutator-sets.toml — named by -Dbradley.mutatorSets=<path>
[sets]
FAST = "MATH,INVERT_NEGS"                 # PIT's own mutators
VETTING = "bradley.SCREENING,DEFAULTS"    # a family alias and a PIT group compose
```

The file path is the `bradley.mutatorSets` **system property** — the only channel readable when
PIT resolves mutators (engine creation precedes listener creation, so neither the `configPath`
file nor a feature parameter exists yet). The sets file is deliberately not a `configPath` key:
the closed key set above stays closed. Absent the property, nothing is registered and behaviour is
exactly as before. A member is any name in the registry — a mutator id, a PIT group, a Bradley
family alias, or another set (composition resolves at first use, so ServiceLoader ordering does
not matter; cycles and unknown members fail loudly naming the set and the member). The grammar is
the P8.2 TOML subset: a `[sets]` table or dotted `sets.` keys, quoted comma-separated values,
strict validation naming the offending line. The annotation sweep (P7.2) validates against the
expanded universe — a set name, group alias or `ALL` stands for the operators it resolves to — so
`@Survivable(mutators = {...})` naming a set member passes under set selection.

**Shipped in P8.5 (2026-12-15): env-specific run profiles.** A profile is one named run for an
environment (developer, pre-merge, CI/CD, staging): a set of mutations — mutator ids, PIT groups,
Bradley family aliases, P8.4 set names or other profiles — plus the P8.2/P3.3 report
configuration (output directory, artifact filenames, section switches, explain/state/gating keys).
Maven's POM profiles specialise the build model rather than PIT's runtime mutators and report
keys; Gradle has no profile concept; neither supplies a PIT-runtime profile, so P8.5 builds on
PIT's mutator registry and Bradley's config layers instead:

```toml
# bradley-profiles.toml — named by -Dbradley.profiles=<path>
[profiles.dev]
mutators = "FAST"                       # a P8.4 set (or mutator ids / groups / other profiles)
report.sections.totals = false
history.path = "build/bradley/dev-history.jsonl"

[profiles.ci]
mutators = "FAST,bradley.SCREENING"
report.output.path = "build/bradley/ci"
report.output.report_file = "ci-report.html"
report.output.sarif_file = "ci.sarif"
report.output.sarif = true

[profiles.staging]
mutators = "bradley.SCREENING"
[profiles.staging.report.sections]
survivable = false
history_bars = false
```

A profile is selected through PIT's own `--mutators PROFILE` (e.g. `--mutators ci`): the profile
name joins the mutator registry through the same `MutatorGroup` mechanism as the P8.4 sets, so
PIT's exclusion, `ALL`, dedup and unknown-name error apply unchanged from CLI, Gradle and Maven.
The profiles file path is the `bradley.profiles` **system property** — the only channel readable
at engine creation, where `--mutators` resolves. At most one profile may be selected; two fail
loudly naming both before any mutation work. Precedence is **params > profile > `configPath` >
default**: the selected profile overlays only the config keys it names, unnamed keys fall through
to the `configPath` file and the shipped default, and a feature parameter still wins over both.
The grammar is the P8.2 TOML subset (`[profiles.<name>]`, optional `[profiles.<name>.<table>]`,
dotted keys inside a profile, `mutators` required and non-blank); unknown keys/tables, duplicate
keys, empty members, missing `mutators`, a missing/malformed file and a name colliding with a
registered mutator/set all fail loudly before mutation work.

## 5. Tentative decomposition

For the implementation plan, once §4 is settled. Each is small enough to contract separately; none
is ordered until D1–D5 are decided.

- **R1 — wire the SARIF writer** (or delete it). If D2 keeps SARIF, connect `CollectorListenerFactory`
  to `SarifWriter` and emit a real `.sarif` file; preserve the status (not just error/warning) in the
  result. If D2 drops SARIF, remove the writer and `check_sarif.py` rather than leave them test-only.
  *Done:* the wiring and identity (`partialFingerprints`, Amendment 1). *Open:* preserving the full
  status (not just `error`/`warning`).
- **R2 — per-status remediation.** Extend the finding with a reviewer action (canned or derived per
  D3) and surface it in whatever R1 emits. *Substrate shipped:* P8.6 (2026-12-15) — contract
  `P8.6.md` — the access-path facts, the applicability matrix and the derived taxonomy with its
  reviewer action. *Done:* shipped 2026-12-16 (contract `R2.md`) — the derived
  `remediation:{action,reason}` on every findings record, the Coverage tab's per-finding action
  span, the SARIF result's `bradley/reviewerAction`/`bradley/remediationReason`, and the
  `--explain` trace's mutant-record `remediation:{action,reason}` (follow-on, 2026-12-16);
  unknown or
  unclassified findings default to the safe `write a test` action with their status named, and
  `MutantStatus` stays 9-valued.
- **R3 — minimal `--explain`/provenance.** Per D4. *Done:* shipped as P3.2 (2026-12-15), at full
  scope per the 2026-12-15 ruling — contract `P3.2.md`.
- **R4 — aggregate event series (P6.6).** As written in `docs/agent/PLAN.md`, or merged with R5 per D5.
  *Done:* shipped as the P6.6 mutation series (contract `P6.6.md`, restored per D5): one aggregate
  line per run (`metricsPath`/`metrics.retention`, config keys `metrics.path`/`metrics.retention`)
  beside the coverage series; collection only, `:checkMetrics` proves it end-to-end.
- **R5 — human-facing render.** A first report that surfaces the delta, the status taxonomy, and the
  metric set chosen in §3 — the actual "better than PIT's HTML" deliverable.

---

*Related:* `docs/agent/DESIGN.md §5` (reporting taxonomy), `§C13` (SARIF decision), `docs/agent/PLAN.md §5` (P6.6),
contracts `P4.3`, `P4.4`, `P5.2`, `P6.5`, `P6.6`.
