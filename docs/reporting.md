# Reporting surface — requirements working draft

**Status:** pre-contract. This is the starting point for working out requirements and an
implementation plan, not a contract. The open questions in §4 are the decisions to settle before
any contract (FULL pipeline) is written.
**Author:** Project maintainer
**Last updated:** 2026-12-11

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

### The gap

A survivor tells the operator *where* (file:line) and *what* (operator) but never *what to do*.
`DESIGN.md §5` already sketches the richer model that is not implemented: a status taxonomy where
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

---

## 2. Observability of a mutation scenario (logging / explain)

### Current state

`java.util.logging` (JUL) under `bradley.pit.*` loggers, plus a few `System.err` writes.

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
   deferred; this write-up is the place to re-litigate that if wanted.)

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

## 5. Tentative decomposition

For the implementation plan, once §4 is settled. Each is small enough to contract separately; none
is ordered until D1–D5 are decided.

- **R1 — wire the SARIF writer** (or delete it). If D2 keeps SARIF, connect `CollectorListenerFactory`
  to `SarifWriter` and emit a real `.sarif` file; preserve the status (not just error/warning) in the
  result. If D2 drops SARIF, remove the writer and `check_sarif.py` rather than leave them test-only.
  *Done:* the wiring and identity (`partialFingerprints`, Amendment 1). *Open:* preserving the full
  status (not just `error`/`warning`).
- **R2 — per-status remediation.** Extend the finding with a reviewer action (canned or derived per
  D3) and surface it in whatever R1 emits.
- **R3 — minimal `--explain`/provenance.** Per D4.
- **R4 — aggregate event series (P6.6).** As written in `PLAN.md`, or merged with R5 per D5.
- **R5 — human-facing render.** A first report that surfaces the delta, the status taxonomy, and the
  metric set chosen in §3 — the actual "better than PIT's HTML" deliverable.

---

*Related:* `DESIGN.md §5` (reporting taxonomy), `§C13` (SARIF decision), `PLAN.md §5` (P6.6),
contracts `P4.3`, `P4.4`, `P5.2`, `P6.5`, `P6.6`.
