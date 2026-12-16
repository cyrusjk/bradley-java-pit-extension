# Decisions

One-paragraph records for decisions that were not obvious, appended at the moment of the decision,
with the alternative that lost. No ADR ceremony. See `docs/agent/PLAN.md` §8.

---

## 2026-12-04 — Generic type resolution (C2) deferred

**Decision.** `SWAP_PARAMS` compares the last two arguments by *erased* type; the *generic*-type
check (`List<A>` vs `List<B>` → no mutant, contract P2.2 O4/I2) is **deferred**, not built. Recorded
as P2.2 Amendment A1.

**Why.** Enforcing generic-type equality needs C2's generic resolution — a source-level type shadow
including generic signatures — which P1.5 did not build (`RemoveStreamStageBase` tracks only erased
shape `I/J/F/D/R`). It cannot be added as a single-pass check: PIT's `registerMutation` fires during
`visitMethodInsn` and snapshots the instruction index, line *and* coverage block, while the
local-variable generic types arrive via ASM's `visitLocalVariable` after the instruction stream, and
`MethodInfo`/`MutationContext` expose no body or bytes for a pre-pass. The only clean mechanism is
single-pass type inference (read called methods' generic signatures, unify type variables) — a
type-inference subsystem, weeks of work. The reflection alternative (buffer, register at `visitEnd`
with an explicit index) was rejected because the coverage block is private and not reconstructible at
a call site, so every mutant would be mis-attributed in real runs.

**The alternative that lost.** Build the type-inference subsystem now, and enforce O4/I2.

**Cost of deferring.** A type-unsound swap (`List<String>` ⇄ `List<Integer>`) is still
bytecode-valid, still runs, still killed by a test that checks argument order — the generic check is
noise reduction, not correctness, and erased-type equality already matches PIT's own operators.

**Revisit when.** A second concrete operator genuinely needs generic types (a type-mutation family,
type-aware scoping) — the shared substrate is then justified by real use, not a prediction. Until
then the erased check stands.

---

## 2026-12-04 — `SWAP_ALL_MATCH` is symmetric, diverging from Arcmutate

**Decision.** `SWAP_ALL_MATCH` rewrites in both directions — `allMatch` → `anyMatch` *and*
`anyMatch` → `allMatch` — in one id. Arcmutate's operator is one-directional (`allMatch` →
`anyMatch` only; there is no `SWAP_ANY_MATCH` in their list).

**Why.** The fault model is "the wrong quantifier", which is symmetric: either direction is the same
class of bug, and a single id reads naturally in `mutators=` and the report. Arcmutate's own
convention is one operator per direction — evidenced by `SWAP_PREDICATE_OR`/`_AND` (the two
directions of the same pair) and the six `REACTIVE_*_TO_*` operators (all six directions of the
three-way map swap) — so faithful alignment would split this into two ids.

**The alternative that lost.** One-directional `allMatch` → `anyMatch`, matching Arcmutate exactly.

**Cost of diverging.** A user porting Arcmutate config that expects only `allMatch` → `anyMatch`
also gets `anyMatch` → `allMatch` — one extra mutant, same fault model, negligible noise.

**Revisit when.** Faithfulness to Arcmutate's exact mutant set becomes a requirement (parity testing
or drop-in migration) — then split into two ids.

---

## 2026-12-04 — Operator names are scope-honest, not Arcmutate-aligned

**Decision.** Operator ids carry a scope qualifier — `REMOVE_STREAM_FILTER`, not `REMOVE_FILTER` —
and the builder operator keeps an action prefix — `REMOVE_CHAINED_CALL`, not `CHAINED_CALLS`.

**Why.** The name states the current scope honestly. Arcmutate's `REMOVE_FILTER` covers `Stream`
*and* `Flux`/`Mono`/`Observable`/`Flowable`/`Maybe`; ours mutates only `Stream`, so naming it
`REMOVE_FILTER` would claim reactive coverage it does not have. `CHAINED_CALLS` names the pattern,
not the action, and the action verb is what our other removal ids share.

**The alternative that lost.** Align to Arcmutate's names now.

**Revisit when.** Reactive owners land — then `REMOVE_STREAM_*` → `REMOVE_*` is one mechanical
rename (the scope qualifier becomes false), and the `bradley.` namespace already prevents collision
with Arcmutate's ids.

---

## 2026-12-05 — Arcmutate is a catalogue, not a spec; the goal is better, not parity

**Decision.** This project is a new, independent rendering of a natural extension to PITest, not a
re-implementation of Arcmutate. Arcmutate's public operator list is used as a *catalogue* — the best
inventory of "what mutation operators exist for modern Java", so the coverage checklist — not a
specification to match. Operator names need only be semantically useful, never Arcmutate-aligned. The
bar is to be **better**: additional, useful, comprehensive mutations, and better outputs (reporting
and analyses, a later phase).

**Why.** Matching Arcmutate name-for-name and feature-for-feature caps the project at parity and
couples our ids to a vendor's naming, when the value is in being *more* comprehensive (mutation
domains Arcmutate doesn't touch — environment, resilience — plus richer operators in the domains it
does) and in outputs it doesn't produce.

**The alternative that lost.** Treat Arcmutate as the spec: match its operator set, names and
semantics as closely as the clean-room constraint allows, diverging only where forced.

**Consequence.** Earlier decisions framed divergence as a *cost with a revisit trigger* ("revisit
when faithfulness becomes a requirement") — those triggers are now moot, divergence is the default.
Environment mutants (P2.5) are a domain Arcmutate has no operators in: that is now a feature (the
"comprehensive" goal), not a grounding gap.

---

## 2026-12-08 — P6.1 reuse store: one store, conservative reuse, retention by run count

**Decision.** The reuse engine reads and writes the *same* delta log as P4/P5 — no second cache
file, no opaque blob. Reuse is conservative: only a stable verdict (`KILLED`/`SURVIVED`/`TIMED_OUT`)
on a matching `MutantKey` is reused; anything uncertain re-runs. Correctness is *empirically
verified* (P6.5 re-runs a sample and fails on mismatch), not *proven*. The log is retained by **run
count, default 10 runs**, not by bytes.

**Why.** PIT's history plugin used a separate, opaque Base64 cache and its own docs called the reuse
assumption "unproven"; a duplicated cache drifts from the record. The "unchanged ⇒ same verdict"
assumption is not provable in general — environment, cross-method, and test changes all break it —
so the honest posture is fail-safe plus measured, not guaranteed. Retention is *storage*, not
*compute*: reuse needs only the last run, so the knob serves longitudinal analysis alone, and run
count is the semantically meaningful unit (a run's byte size is unpredictable, and the CI cache
already enforces its own byte budget).

**The alternative that lost.** (a) A separate reuse cache file; (b) treating reuse as provable
rather than bounded; (c) byte-based retention with a default cap.

**Cost.** One store means compaction writes a "base snapshot" record — a format addition designed
now so retention is a truncate-and-prepend, not a later redesign. Conservative reuse skips fewer
runs than a more aggressive engine would (the skip is bounded by P6.5's measurement).

**Revisit when.** A real project hits a real CI-cache eviction problem — the signal to add the
deferred byte ceiling as an override, and the point at which the deferred P3.3 config file (a
`[history]` section) becomes warranted rather than "reuse PIT's location params".

---

## 2026-12-08 — Author attribution resolved at report time, not stored

**Decision.** The mutation log stores only stable references — `commit`/`baseCommit` in `RunHeader`,
the `MutantAddress` line, the killing-test name. Author/email are resolved *at report generation*
via `git blame` against the commit, and resolve to "unknown" when git history is absent. Not built
until there is a second contributor (Phase 8/9).

**Why.** Commits already map to authors in git; storing author in the log duplicates data git owns
and drifts on rebase/amend. Runtime resolution is lazy (paid only when a blame report is generated),
never stale, and keeps the log single-purpose. It must degrade gracefully rather than gate, because
shallow CI clones and rewritten history make the commit unresolvable — "git is gravy" (P3.1): it
enriches but never gates.

**The alternative that lost.** Storing author/email in the log at write time; building the blame
report now.

**Revisit when.** A second contributor or public release exists — then it is a query over the
existing `commit` field, not a schema change.

---

## 2026-12-10 — Annotation policy precedence: config > annotation > default

**Decision.** When a Bradley annotation (e.g. `@Stake`) and configuration disagree on the same
element, configuration wins; an absent annotation falls through to the built-in default. Order:
`config > annotation > default`.

**Why.** Config is the per-developer override — changed in seconds and re-run without a recompile,
so it suits local experimentation. An annotation travels with the code and is checked in, so it is
the committed, team-shared intent. The override direction (config wins) is chosen by *ease of
change*, not specificity: the thing most easily varied for a single run is the thing that should
win. Annotations stay with the code through release; configs are adjusted locally during
development.

**The alternative that lost.** `annotation > config` — the usual "more-local wins" rule. Rejected
because an annotation can only be varied by editing code and recompiling, which defeats the
per-developer, per-run adjustment that config is for.

**Cost.** A checked-in annotation can be silently neutralised by an uncommitted local config —
intended, but it means an annotation is not a hard guarantee of behaviour in anyone's local run;
the effective policy is only authoritative when the config is also under version control.

---

## 2026-12-11 — `@MustKill` shelved; `@Survive` becomes `@Survivable(mutators, text?)`

**Decision.** The annotation set drops `@MustKill`; `@Survive` is renamed `@Survivable` with
params `mutators` (an array) and optional `text`. Semantics: a marked mutant that is killed is
fine; one that survives is acknowledged, excluded from the score totals, and its `text` note
surfaces in downstream reports. Parameter ruling (same day): `mutators` omitted = blanket (all
survivors acknowledged); `mutators={}` = inert (same as absent); an explicit list acknowledges
only those operators — the distinction is bytecode-visible (javac writes no pair when omitted,
a `mutators=[]` pair when explicitly empty; probe-verified) so the ASM reader tracks pair
presence. Acknowledged survivors get a dedicated report section (per test class/domain/method,
killed/survived line items), never in the totals; a stale annotation is the engineer's to
adjust, surfaced by visibility rather than failure.

Two follow-up rulings the same day refined it. **In-scope results, any
verdict:** for a mutant the annotation covers (a listed operator, or any
operator when the list is null/omitted), any verdict — killed, survived or
timed out — is kept out of the totals and lives in the survivable section;
unlisted mutations stay in the totals as if the annotation did not exist
(maintainer clarification). A TIMED_OUT under an in-scope annotation is an
acknowledged could-survive outcome, never a regression, and renders gray on
the history bar — gray being every result that indicates neither pass nor
fail (the bar vocabulary: green KILLED / red SURVIVED, the only fail / gray
TIMED_OUT, EQUIVALENT, crashes, NO_COVERAGE, no-data). An earlier same-day
note rendered acknowledged TIMED_OUT red, driven by an IFF framing the
maintainer retracted ("just 'if'") — gray is for exactly the ambiguous signals
Survivable mutations produce. The status model outside the bar keeps
TIMED_OUT broken/excluded. This supersedes the earlier "exclude a survivor; a kill
helps the score" reading. **Best-effort history:** the bar is keyed by the
content-addressed `MutantKey`, which carries no class name, method name or
line number, so a rename leaves it unchanged and the report presents the
current class & method names with the matched history; logic edits and moves
that shift the key restart history, and that loss is expected — best effort,
not a failure condition. The alternative that lost: coarse (class, method,
operator) aggregation to stitch histories across key shifts — machinery for
a loss the maintainer explicitly accepts.

**Why.** `@MustKill` collapsed into the shipped `@Stake(CRITICAL, mutators=…)`: same test-side
placement, same trigger (a named mutator survives), same outcome (a CRITICAL finding fails the
run, P7.1 O7) — no distinct use case, "a solution in search of a problem" (maintainer). The
`@Survivable` name is honest about the semantics: acknowledge-and-exclude, not enforcement —
failing the build when a marked mutant is killed would punish the suite improving, which is why
the settled design surfaces rather than fails.

**The alternative that lost.** Rename to `@MustSurvive` for `Must*` family symmetry. Rejected:
the symmetry argument died with `@MustKill`, and "Must" promises enforcement the semantics do
not have.

**Cost of shelving.** No per-mutant hard-fail beyond Stake-CRITICAL; a suite-level "must be
killed somewhere" requirement has no annotation home (it belongs in config policy, P3.3
territory, when actually needed).

**Revisit when.** A concrete trigger distinct from `@Stake(CRITICAL, mutators=…)` is
demonstrated for `@MustKill`, or config policy grows an operator-kill requirement.

---

## 2026-12-11 — mutators arrays: omitted = ALL, explicitly empty = NONE

**Decision.** For annotations carrying a `mutators` array (`@Stake`, `@Survivable`): omitted means
ALL operators (blanket); an explicitly empty array means NONE — the annotation applies to no
operator and is treated as absent. `@Stake` logs a warning when the array is explicitly empty (no
mutators set); omission never warns. The shipped `@Stake` reader conflated the two (empty =
blanket); it was fixed to track bytecode pair presence — ASM's `visitArray` never fires for an
omitted pair and fires with zero values for `mutators={}` (probe-verified). The array is
enum-typed, not strings (maintainer ruling, same day, per the 2026-12-10 design discussion):
enum-typed annotation members are compile-time validated, so the unparseable-value edge a
string-typed member carries disappears; the only residual is version skew, which `valueOf` throws
on. Constants match operators by bare name — the shipped matching rule. The alternative that
lost: keeping strings, which would carry that runtime edge. A consequence noted: a closed enum
cannot name third-party plugin operators. *(The enum-typed portion of this record was contested
and superseded the same day — a Bradley-only closed enum forces blanket whenever PIT built-ins
matter; the member type is settled as strings + runtime validation: see the record below and
`annotations.md` §6 #8.)*

**Why.** The distinction is the difference between "acknowledge everything that survives here" and
"acknowledge nothing" — collapsing them silently turns a likely user mistake (an empty array where
operators were meant) into blanket behaviour. Empty = NONE with a warning makes the mistake
visible; omitted = ALL keeps the documented blanket form quiet.

**The alternative that lost.** Keep the shipped conflation (empty = blanket, effect unchanged) with
the warning keyed off emptiness. Rejected: it inverted the stated rule — empty would still mean
ALL — leaving the warning describing behaviour the maintainer did not rule. (An earlier record of
this decision made the same inversion; corrected the same day.)

**Cost.** A shipped-behaviour change for code that explicitly writes `mutators={}` (previously
blanket, now inert + warned). No fixture or test does this; the warning covers migration. An inert
annotation is treated as absent, so an inert method-level `@Stake` falls through to the class
stake rather than suppressing it. The enum typing is itself a breaking pre-1.0 API change for the
shipped `@Stake` (`String[]` → enum), landing with the `@Survivable` build unless ruled sooner.

**Revisit when.** A concrete case wants an inert method-level annotation to suppress a class-level
one.

---

## 2026-12-11 — mutators member type: strings, validated at runtime (fail-fast, early sweep)

**Decision.** The `mutators` member stays `String[]`. Names are validated at runtime: an early
sweep at `runStart` walks the run's test class list, checks every annotation mutator name against
the run's configured operator universe, and fails the run — before any mutation work — on a name
that matches nothing. Startup detection reports every mismatch in one error (annotation element,
name, valid set). Classes outside the test list are ignored — curation (`targetTests`,
`excludedTestClasses`, `includedTestMethods`, test-plugin filtering) keeps them out of the run,
so their annotations cannot affect results. The sweep covers the supplied class list (verified
to already include nested classes — `Glob` maps `*`→`.*`, so no separate nested reads); tests
that run from classes the sweep never saw (suite
references, inherited attribution) have their names validated at result time, with a clear
exception on an improper name — the backup throws on names, never on unswept membership, so
legitimate expansions pass silently. *(Re-ruled the same day: an earlier literal membership
guard would false-positive on suites/`@Nested`/inherited runs — verified against PIT source;
`annotations.md` §6 #8.)* Matching stays the shipped bare-name rule. (Supersedes
the enum-typed portion of the mutators-arrays record above.)

**Why.** Full per-operator control across every operator source: Bradley's, PIT's built-ins,
and third-party plugins. The enum's compile-time validation was its only remaining advantage,
and a runtime fail-fast sweep recovers it — with a strictly better universe: the run's
*configured* operators, catching "you named an operator this run does not enable," which no
compile-time check can see. The seams are all wired today (`runStart()` hook,
`ReportOptions.getMutators()`, `ClassPathBytes` test-bytecode reads).

**The alternative that lost.** A Bradley-owned closed enum mirroring the operator registry:
cannot name PIT built-ins or third-party operators — including them meant blanket (omitted),
stripping all per-operator control ("severely limits the usefulness", maintainer). Compile-time
APT validation: validates the registry, not the run's enabled operators, and needs build
integration Bradley does not ship. Post-compile gate task: same universe and host problems.

**Cost.** The error surfaces at run start, not compile time — one phase later than an APT
check, against the wrong universe anyway. The sweep reads test-class bytecode at start (the
same reads `StakeResolver` performs per result today, front-loaded).

**Revisit when.** A user project hits the run-start latency with very large test suites, or a
compile-time error path becomes demonstrably worth its machinery.

---

## 2026-12-11 — Annotation resolution: discovery + package-level handlers + a per-result disposition

**Decision.** Annotations are passive declarations; the resolution layer is active. PIT remains the
foundation (engine, execution, base totals, unmodified); Bradley is the layer above it — its core
reads the test annotations, manages the test and mutation metadata and results, and supplies the data
for complete reporting. The core is four contracts: one **discovery** scanner (test-class bytecode →
the Bradley declarations and their
parameters, per class/method element, read once per class), a **handler per annotation** implemented
in that annotation's own package (`validate` for parameter correctness — the sweep and the
result-time backup both call it — and `decide` for the mutation decision), a per-result
**disposition** (a typed effect collection carried on `MutantResult`/the delta-log event so offline
derivation sees it), and a **thin coordinator** holding only composition (discovery,
method-over-class resolution, handler dispatch), with no annotation knowledge. `@Stake` and
`@Survivable` migrate onto this pipeline; `@Mutate` belongs to the discovery-time engine/scope seam
instead.

**Why.** The current shape hand-wires each annotation end to end: `StakeResolver` and
`SurvivableResolver` are near-duplicates (own ASM visitor, descriptor, `simpleNameOf`, traversal,
empty-array warning), and the decisions are scattered across `ResultCollector.stakeOf`, a standalone
survivable check, `MutatorNameValidator` and `ResultTimeNameCheck`; `@Domain` would repeat all of
it. A per-annotation conclusion field on `MutantResult` (the proposed `excluded` flag) is accretion —
a new result field per annotation and a derived verdict baked into the event. The disposition
carries the resolver's per-result output (an interpretation); conclusions (excluded? fails?) are
derived by consumers — the "hold facts, derive downstream" rule.

**The alternative that lost.** Bespoke per-annotation result fields (level, excluded, domain, …)
plus per-annotation static resolvers — the existing shape generalised badly; it fails the second-use
test, because every new annotation repeats the wiring and adds a field.

**Cost.** A behaviour-preserving refactor of the shipped `@Stake` wiring (pinned by its obligations
and `checkStake`), plus one new abstraction (the disposition) over two current uses — justified as
the substrate extracted from the second concrete use (`@Stake` + `@Survivable`), not a prediction.

**Revisit when.** A result-affecting annotation cannot be expressed as declaration + handler + effect
(it needs an engine hook — that is the discovery-time seam, not this pipeline), or the typed
disposition proves harder to maintain than the two uses justify.

---

## 2026-12-11 — PIT's totals stay the base; Bradley's exclusion-aware totals are its own derivation

**Decision.** PIT computes its totals in its own `MutationStatisticsListener`;
`MutationCoverage.createConfig` adds it directly (`ls.add(stats)`) alongside Bradley's collector, and
both consume the same `ClassMutationResults` independently (`resultInterceptor()` is PIT-internal).
There is no SPI seam, so Bradley does not filter PIT's totals — the ">> Generated N mutations Killed
M" line stays the unfiltered base. The contract's "the run's derived totals exclude in-scope
annotated mutants" means **Bradley's own derivation** (the per-result disposition over the delta
log), rendered by Bradley's report — never PIT's `MutationStatistics`.

**Why.** Verified in PIT 1.30.2 source: the statistics listener is a sibling of Bradley's listener,
added outside the SPI factory; one listener cannot change another's input. Bradley's exclusion needs
bytecode + test attribution, available only at the collection seam, so the resolution is carried per
result and the totals derive from it (including the offline `score()` path).

**The alternative that lost.** Replacing or wrapping PIT's statistics listener so PIT's own line
carries the exclusion — no SPI seam exists; only an engine fork would, which the project rejects.

**Cost.** Two totals appear in a run: PIT's unfiltered base and Bradley's exclusion-aware
derivation. Readers must know which is which (`annotations.md` §4/§5.5).

**Revisit when.** PIT gains an SPI seam for result filtering, or a run needs PIT's own line to carry
the exclusion.

---

## 2026-12-15 — Phase 3 deferred items (YAGNI gate): build P3.2, P3.3, P3.5 (glob only); P3.4 already shipped

**Decision.** The Phase 3 policy items are unparked and scoped as follows:

- **P3.2 `--explain` — build (FULL).** Ships as a report option, not a standalone command, per the
  existing deferral note. Carries the two-switch axis ruling: console logging on by default,
  disableable via config/flags; trace file off unless explicitly specified, with its own output-path
  key and a separate disable key (params > config > default). Provenance covers the effective
  policy and the origin of every rule, plus the per-mutation trace the reporting gap names (the
  operator decision and the suppression/acknowledgement reason where one exists). The maintainer
  ruling: add it now, it can be removed later if unused.
- **P3.3 config file — build (FULL) on top of P8.2.** Extend the shipped TOML config surface to the
  existing non-report `bradley` feature parameters only (`historyPath`, `coveragePath`,
  `coverageRetention`, `domainFailThreshold`); no keys for parameters or features that do not exist.
  Human-readable table/key names, keys identical to the feature-parameter spelling where one
  exists, same merge-with-defaults model and strict validation as P8.2. The YAML spelling and the
  shipped default config resource stay non-goals.
- **P3.4 annotations — already shipped; no new build.** `@Stake`/`@Survivable` (and `@Domain`) run
  through the annotation resolution pipeline (discovery + per-annotation handlers + disposition),
  and the precedence rule `config > annotation > default` is recorded (2026-12-10). The only
  conflict was documentary: `docs/agent/DESIGN.md` §7.1 still said `annotation > config > default`, now
  corrected. No config key today expresses the same per-element policy as a shipped annotation, so
  there is no live precedence clash; the rule becomes observable only if P3.3 (or a later item)
  adds a config key governing the same element policy as an annotation.
- **P3.5 exclusions — build (FULL), glob only.** The earlier review dissolved comment-scan and
  `SOURCE`-retention; glob exclusion is what ships. The exclusion surface matches mutation targets
  by glob pattern (same vocabulary as the existing class/method globs) and records the exclusion
  reason so an over-matching pattern is visible rather than silent.

**The alternative that lost.** Leave the policy items parked for lack of demonstrated need, or
build only P3.2 while leaving P3.3/P3.5 parked. The maintainer chose to build all three now, with
P3.4 answered as already shipped.

**Cost.** The config surface grows keys for parameters that also stay feature parameters, and
`--explain` adds an output format the project must keep stable while it exists.

**Revisit when.** An explain/provenance surface or a config key goes unused across releases —
the first is removable by design ("we can take it out later"); a P3.3 config key that duplicates an
annotation's policy for the same element is the point the precedence rule must be enforced and
tested.

## 2026-12-15 — P3.3 shipped: state/gating config keys, the configuration enumeration, and the config-vision follow-ons

**Decision.** P3.3 extends the P8.2 TOML config surface to the four non-report `bradley` feature
parameters (`historyPath`, `coveragePath`, `coverageRetention`, `domainFailThreshold`), resolved
params > config > default. The enumeration of what can be configured (reporting.md §4.1) is now the
authoritative list of the surface — the maintainer's prerequisite that it exist before the surface
grows. The key set is closed: a key or table no shipped parameter backs is unknown and fails.

**The naming choice.** The two P3.3 constraints pull against each other — "human-readable table/key
names (concerns grouped in tables rather than camelCase soup)" and "keys identical to the
feature-parameter spelling where one exists." P3.2's shipped precedent (`explainConsole` →
`report.explain.console`) settles it the first way: the four settings group by concern in
`[history]`, `[coverage]` and `[domain]` tables with snake_case leaves, and the
parameter↔config-key mapping is documented explicitly (reporting.md §4.1). "Identical spelling" is
honoured at the level of that documented mapping, not the literal string.

**The explain surface stays put.** These are state and gating settings, not mutation policy, so
they do not join P3.2's pinned policy block; P3.3 leaves the console block and policy record
byte-identical and the keys remain nameable through `explicitKeys()`.

**The config-vision follow-ons.** The maintainer's 2026-12-15 comment adds two work items on the
config vision, sequenced after this surface and to be settled in their own contracts: (1) the canned
mutation-set configuration — named shorthand for a set of mutations, configurable (possibly a
separate file) and selectable on the command line, verified against PIT's own mutator mechanism
rather than invented; (2) the env-specific profiles — a per-environment default run (developer,
pre-merge, CI/CD, staging), each carrying a mutation set (or mutation-set names) and report
configuration including output paths and filenames, checking first whether Gradle or Maven already
supply a profile mechanism.

**The alternative that lost.** Ship the four settings as top-level camelCase keys (the literal
"identical spelling" reading), or fold the mutation-set and profile keys into P3.3's config file
before they have a contract. The first loses to the shipped P3.2 table precedent; the second loses
because both items are still open on mechanism (a separate file, an existing build-tool profile
capability) and a closed config surface should not grow keys for them yet.

**Cost.** The config file gains three tables and four keys; the enumeration must be kept in step
with the surface as it grows.

**Revisit when.** A mutation-set or profile mechanism is chosen — at that point the closed key set
reopens for those keys, and the enumeration grows with them.

## 2026-12-15 — P8.4 shipped: canned mutation sets on PIT's own registry, a separate file, a system property

**Decision.** P8.4 lets a user define named mutation sets in a file and select them through PIT's
own `--mutators` flag. The mechanism was verified against the pitest 1.30.2 jars before it was
designed: PIT resolves mutator names against one registry — `MethodMutatorFactory` services
grouped by name, then every `MutatorGroup` service's named groups (`DEFAULTS`, `STRONGER`, and
Bradley's family aliases) — at engine creation, with `-NAME` exclusion, `ALL`, dedup by globally
unique id and an `UNKNOWN_MUTATOR` error. The gap Bradley fills: those names are registered in
code, so a user cannot define a set without writing Java. P8.4 registers the file's sets into the
same registry through the same `MutatorGroup` ServiceLoader mechanism — no second dialect; every
launcher (CLI, Gradle, Maven) gets the feature because build plugins pass names to the same
resolver. Sets resolve lazily at first use, so a set may name another set, a PIT group or a
family alias regardless of ServiceLoader ordering; cycles and unknown members fail loudly naming
the set and the member.

**The separate file and the system property.** The sets live in their own TOML file (house
grammar), named by the `bradley.mutatorSets` system property — not by a `configPath` key. The
reason is timing, verified in the jars: `--mutators` resolves at engine creation, which precedes
listener creation, so neither the `configPath` file nor a feature parameter exists when the sets
must be readable; the system property is the only channel that does. The closed `configPath` key
set stays closed; the annotation sweep's universe (P7.2) now expands through the registry, so a
set name, group alias or `ALL` stands for the operators it resolves to and annotations naming a
set member pass under set selection.

**The alternative that lost.** Carry the sets on the `configPath` TOML surface (the task allowed
either) — rejected by the timing above: the listener factory is too late to feed mutator
resolution. Expand set names in a launcher wrapper instead of PIT's registry — rejected because
build-plugin users never pass through a Bradley wrapper, and the registry route reuses PIT's
exclusions, dedup and error handling instead of re-implementing them.

**Cost.** One new package, one ServiceLoader entry, a sets-file parser, and the universe expansion
in the listener factory. The `ALL` selection now implicitly includes user sets (they are
registered names) — documented, deterministic.

**Revisit when.** The env-profiles item (P8.5) references these set names; if profiles need
per-run set overrides, the single-source-of-set-definitions ruling here reopens.

## 2026-12-15 — P8.5 shipped: env-specific profiles on PIT's registry, a profiles file, a system property

**Decision.** P8.5 adds named per-environment runs (developer, pre-merge, CI/CD, staging). A
profile carries a mutation list (mutator ids, PIT groups, Bradley aliases, P8.4 set names, or
another profile) and the P8.2/P3.3 report configuration — output directory, artifact filenames,
section switches, explain/state/gating keys. Profiles live in their own TOML file named by the
`bradley.profiles` system property, and a profile is selected through PIT's own `--mutators`
flag: each profile name joins the mutator registry through the same `MutatorGroup` ServiceLoader
mechanism P8.4 uses for sets. The Bradley listener then reads the configured `--mutators` names
and overlays the selected profile's explicit config keys on the `configPath` file. The
precedence chain is params > profile > `configPath` > shipped default. At most one profile may
be selected; two fail loudly naming both before mutation work. The four artifact filename keys
(`report.output.report_file`, `baseline_file`, `findings_file`, `sarif_file`) join the closed
config surface with the shipped names as defaults, so a profile can name its outputs.

**Gradle and Maven were checked first, as asked.** Maven has POM profiles (activated by property,
JDK, OS or `-P`), but they specialise the POM build model — they can set plugin configuration for
a mutation task, not give PIT's runtime mutator selection and Bradley's report keys one named run
shared across launchers. Gradle has no profile concept (build scripts use project properties and
conditional task configuration). Neither supplies a PIT-runtime profile, so no build-tool profile
mechanism is wrapped or duplicated: P8.5 builds on P8.4's registry channel and Bradley's config
overlay.

**The separate file and the system property.** Same timing reason as P8.4: the profile's mutation
selection must be known at engine creation, before listener creation, where neither the
`configPath` file nor any feature parameter exists. The one property names the file for both
sides — the group at engine creation, the listener for report config.

**The alternative that lost.** Profiles on the `configPath` TOML surface — rejected for the same
timing reason as P8.4 sets, and it would make the closed key set grow per-profile. A dedicated
`--profiles` option or a `profile` feature parameter — rejected: a feature parameter is too late
for mutator resolution and a new PIT flag duplicates the registry resolution that `--mutators`
already provides (exclusions, dedup, unknown-name errors). Merging two selected profiles' report
configs — rejected: no author-defined order between overlays, so two profiles fail loudly.
Auto-activation by environment variable or OS/JDK detection (Maven-profile style) — deferred;
selection is explicit and deterministic through PIT's flag.

**Cost.** One new package (`bradley.pit.profile`), one ServiceLoader entry, a profiles parser and
four filename keys; `ReportConfig` gains an `overlay` method and filename accessors.

**Revisit when.** Teams ask for automatic profile activation (env-var/OS detection), or profiles
need to participate in the history config hash.

## 2026-12-15 — P3.5 shipped: glob exclusions at the collection seam, reason recorded, PIT flags untouched

**Decision.** P3.5 ships the glob-only exclusion surface ruled on 2026-12-15. Patterns are PIT's own
`Glob` dialect (`org.pitest.util.Glob`, verified against 1.30.2 — no second dialect), matching a
mutant's dotted class name or its class-qualified method address `ClassName#methodName`; operator
level is out of scope because the dialect has no operator dimension. Every excluded mutant leaves
every derived record (findings, results, baseline, delta, SARIF, totals, domain gate, CRITICAL
stake gate) and carries an `ExclusionRecord` naming the first configured pattern that matched.
The report gains an exclusions section listing every configured pattern's match count in
configured order (zero-match patterns marked `matched nothing` — the stale-glob signal) and the
excluded mutants; the explain trace gains `kind:"exclusion"` records with the pattern and channel
origin. A zero-match pattern does not fail the run — it can legitimately be scoped out — the
per-pattern count is the guarantee. An invalid or blank pattern fails at listener creation naming
pattern and position.

**The gap filled, not duplicated.** PIT's `excludedClasses`/`excludedMethods` are engine-level
selection: mutants never generated, PIT's totals shrunk, and `excludedMethods` matches bare method
simple names with no per-mutant record. Bradley's surface is the collection-seam disposition with
the class-qualified method lane, the recorded reason and the visible counts; PIT's flags stay
PIT's own.

**The config surface.** One parameter `excludeGlobs` and one config key `exclusions.globs`,
resolved params > config > default (absent = pre-P3.5 behaviour, byte-identical report and trace).
PIT's feature parser splits the `--features` option on commas, so the CLI parameter carries one
pattern; a multi-pattern list rides the config key (the listener still flattens repeated values
for programmatic launchers).

**The alternative that lost.** Duplicating `excludedClasses`/`excludedMethods` pass-through —
rejected: silent drift, no reason, no method-lane class qualification. Making a zero-match pattern
fail the run — rejected: conflates stale with intentionally scoped-out code. A
`report.sections.exclusions` switch — rejected: absence is the off state, a key with nothing
behind it.

**Cost.** An excluded mutant is still generated and run by PIT (PIT's unfiltered totals line
includes it, 2026-12-11 ruling); the report and trace grow one section/record kind. The config
channel keeps its content out of `configHash`, so a config pattern change reads through the delta
log's added/removed categories rather than as a re-baseline.

**Revisit when.** A parameter channel needs multi-pattern values from the CLI (would need PIT
feature-syntax support), or operator-level exclusion is demanded (would need a dialect extension).
## 2026-12-15 — Reporting decisions D1–D5 settled: the report shape, the format layering, and the remediation source

**Decision.** The five cross-cutting reporting decisions (reporting.md §4) are settled as follows:

- **D1 — Primary human-facing lens: all three, ordered tabs.** The report-demo's shape — Coverage /
  Deltas / Trends as separate tabs — is the shipped report's structure. No single primary lens; the
  tabs are ordered, each answering a different question. The shipped report (P8.1/P8.3) grows the
  Coverage and Trends tabs; the Deltas tab is new.

- **D2 — One format or layered: SARIF + human render.** Both ship. SARIF is the machine-consumption
  format (GitHub code scanning, GitLab, Azure DevOps ingest it natively); the HTML report is the
  human-facing render. The SARIF writer stays wired (R1's open item — preserving the full status —
  remains); the HTML report is not optional.

- **D3 — Remediation source: access-path-derived.** Remediation text is derived from the access-path
  role × status → action mapping (docs/agent/DESIGN.md §5), not canned per operator. This is the honest answer:
  a survivor's meaning depends on how the mutated state is accessed (direct bytecode, reflective,
  framework-generated), not just on which operator produced it. The cost: the §5 access-path model
  (typeRole inference, the applicability matrix, relocation machinery) must be built first — a whole
  work item.

- **D4 — `--explain` reopen: keep as shipped.** P3.2 stands, no reopen. The 2026-12-15 decision to
  build it at full scope is confirmed.

- **D5 — Metrics: collect vs surface vs both: P6.6 stays as written (collection only).** P6.6 is
  the long-term metrics event series (append-only, per-run and per-class lines). Surfacing those
  series in the report is a separate concern, decided when the report lens (D1) is settled — which
  it now is, so the Trends tab is the surfacing mechanism.

**The alternatives that lost.** D1: a single primary lens (delta-first or status-taxonomy or
score-first) — rejected because the report-demo's tab structure answers more questions without
forcing one framing. D2: SARIF-only or human-render-only — rejected because the two formats serve
different consumers and the cost of shipping both is one writer each. D3: canned per operator —
rejected because it is always available but dishonest: the same operator's survivor means different
things depending on the access path. D5: merge collection and surfacing — rejected because the two
have different correctness bars (collection is an append-only log; surfacing is a presentation
concern).

**Cost.** The access-path model is a whole work item (typeRole inference, the applicability matrix,
relocation machinery) that gates R2 (per-status remediation). The shipped report grows two tabs
(Coverage, Trends) and one new tab (Deltas). The SARIF writer's open item (full status preservation)
stays open.

**Revisit when.** A concrete project reports that the access-path model's typeRole inference is
wrong for their framework — the inference is heuristic, so a wrong classifier must be visible,
never silent. Or the Trends tab's metric set proves insufficient for a real project's longitudinal
questions.

---

## 2026-12-15 — P8.6 shipped: the access-path model is the fact layer; the taxonomy is derived downstream

**Decision.** P8.6 builds the DESIGN §5 access-path model as facts on the finding and derives the
reporting taxonomy from them (contract `P8.6.md`):

- **typeRole inference is heuristic over class bytes** — annotation simple names on the type and
  its members, the superclass, synthetic members (`access$`, bridges) and whether the type reads
  its own fields directly. No framework dependency beyond the relocated ASM PIT already ships. No
  rule matching leaves the type `unclassified` with the reason recorded, and unclassified mutates.
- **The applicability matrix is the §5 table, one reason per cell.** `fieldWrite` and `screening`
  map from the shipped operators; `contractRemoval` and `declarative` are carried as columns no
  operator emits yet. The one conditional cell — framework bean × fieldWrite — resolves on the
  read fact: the field read by no analysed class is reflective, so it suppresses; a read field
  mutates. A §5 blank cell (`—`), an unclassified type and an operator outside the matrix all
  mutate (default to mutate on uncertainty).
- **Relocation carries its target or its drop reason.** A generated type's field write relocates
  to the generating annotation when one is named; a synthetic-member marker names none, so the
  policy is relocate with a null target and the drop reason recorded.
- **The taxonomy is derived, never stored.** `MutantStatus` keeps its 9 values; `Taxonomy`
  classifies a survivor from facts + result: DEAD (fieldWrite, mutate policy, nothing reads the
  field), INEFFECTIVE (same method hash + delta signature as another finding), UNFALSIFIABLE
  (suppressed or relocated), SURVIVED (test gap). Findings hold the facts; the report's
  `<section id="taxonomy">` and the explain trace's `accessPath` / `classification` are renders of
  the derivation.
- **Suppression is a classification, not a filter.** A suppressed mutant is still generated, run
  and counted; it leaves the findings, results and baseline untouched. This is the §5 contract —
  the report counts suppressions per type role so a wrong classifier is visible.

**The alternative that lost.** Extending `MutantStatus` with UNFALSIFIABLE / INEFFECTIVE / DEAD, or
filtering suppressed mutants out of the findings. Status values are the history vocabulary and
cannot be re-derived when the classifier improves; filtering deletes the signal (the vendor's
Lombok/Kotlin filters are the cautionary case). Facts + derivation lets a better classifier re-read
the same run's facts.

**Cost.** Heuristic classification is approximate: a type with no markers and no direct field read
is unclassified rather than guessed, and annotation matching by simple name can mis-read a
same-named user annotation — mitigated by the recorded reason and the per-role suppression counts.
One more per-run scan (the field-read index over directory classes, lazily built on the first
field-write query).

**Revisit when.** A framework's real annotation set needs a distinct role or marker the simple-name
heuristic misses (add the marker to the classifier, not a plugin); or C5 semantic delta signatures
land, making INEFFECTIVE fire on real equivalent mutants rather than only on delta collisions.

---

## 2026-12-16 — Phase 7 gate: mutation analysis dominates, accelerated runner (C9) not warranted

**Decision.** The Phase 7 measure-first gate is answered from the controlled dogfood measurement
in `docs/research/execution-economy.md`. Test-execution overhead dominates: PIT's mutation analysis is
96–98% of wall (164/167 s in the verbose run; generation <1 s, coverage/dependency analysis 2 s),
and 194 min for 56,727 Defects4J mutants agrees. But the C9 accelerated runner is **not** built:
the JUnit 5/test-execution slice it could attack is ~188 s CPU ≈ 24 s wall (~14% of wall), while
PIT's own per-mutant hot-swap redefinition (240 s CPU, 56% of per-mutant CPU) and Bradley's report
`runEnd` (~49 s, ~29% of wall) are outside it, against the highest maintenance risk on the
roadmap (test-plugin ABI break, two-PIT-version CI).

**The cheaper levers, measured.** Killing-test memoisation per `(class, method)` saves 8.6% of
test executions (9.3% per operator) ≈ 1–2% wall; the oracle "killer first" ordering ceiling is
−58.9% test executions; the largest measured avoidable block is the Bradley `runEnd` report
render at ~29% of wall. Recommendation: profile the report render first, then memoisation; a
history-driven prioritiser only if more is needed; revisit C9 only after those and a quiet-machine
profile showing JUnit 5 container setup over half of total wall.

**The alternative that lost.** Building C9 now because the gate's literal condition
("test-execution overhead dominating") is met — rejected: the condition is met, but the slice a
replacement runner can remove is a minority of measured wall, and the measurement itself surfaces
a cheaper 29% render block. Also rejected: claiming generation/bytecode dominates — the timers
show it is <1%.

**Cost.** No production code; one document and this record. Absolute wall figures were taken
under concurrent build load (12-vCPU host, load ~37), recorded as a caveat; shares rely on PIT's
internal timings.

**Revisit when.** A quiet-machine profile on a real project shows JUnit 5 container setup above
half of total wall (C9's case), or after the report-render and memoisation levers land and the
remaining test-execution share is re-measured.

---

## 2026-12-16 — R2 shipped: per-status remediation is derived from the classification, rendered in all three outputs

**Decision.** Each finding carries a derived `Remediation` — an `action` and a `reason` (contract
`R2.md`) — computed by `Taxonomy.remediation(finding, duplicateDeltaSignatures)` from the finding's
status and the P8.6 classification; it is never stored and no `MutantStatus` value is added:

- A survivor takes its classification's §5 action: SURVIVED `write a test`, UNFALSIFIABLE `none —
  not assertable in a unit test`, INEFFECTIVE `none, or mark equivalent`, DEAD `delete the code`.
  `Taxonomy.SURVIVED.reviewerAction()` is aligned to the §5 wording (`test gap` → `write a test`).
- Every finding the taxonomy does not classify (all non-survivor statuses) defaults to the safe
  SURVIVED action with a reason naming its status: `no taxonomy classification for status <X>:
  default to the safe action`.
- The derivation is computed once per output over the run's whole finding set (duplicates
  included): `remediation:{action,reason}` on every `findings.jsonl` line, an
  `<span class="action" data-reviewer-action data-reason>` per finding on the Coverage tab, and
  `bradley/reviewerAction` / `bradley/remediationReason` on each non-killed SARIF result's
  properties. All three agree for the same finding.
- Suppression stays a classification: no finding, result, baseline entry or total changes.

**The alternative that lost.** A per-status action table for the eight non-survivor statuses and a
per-operator canned table — rejected: D3 rules remediation access-path-derived, and the safe
SURVIVED default is the one action that never hides a test gap; a reason naming the defaulted
status keeps it visible.

**Revisit when.** A status needs a distinct reviewer action beyond the safe default (e.g.
EQUIVALENT suggesting an equivalence annotation); then extend the derivation, not the enum.

---

## 2026-12-16 — Report-render trim: cache the closure walk and classpath bytes; correct the Phase 7 `runEnd` attribution

**Decision.** Apply the 2026-12-16 Phase 7 recommendation #1 by trimming the listener's measured
dominant cost, after profiling showed the ~48–49 s block is not `runEnd` report writing (~1.1 s)
but the post-minion tail of `handleMutationResult` → `BytecodeKeyer` → `ClosureHash.compute`
(re-reading/re-parsing class bytes per mutant). The fix is per-run memoisation — closure hash per
method in `BytecodeKeyer`, bytes per class name in `ClassPathBytes`, jar digest per jar in
`ClassPathIndex`, parsed class metadata/supertypes per walk in `ClosureHash` — plus an O(n²) copy
removed from `runEnd`'s `buildTabData` and a `Set` lookup in `CoverageTab`. Measured before/after
on the dogfood JFR profile: main-thread `handleMutationResult` samples 2328 → 166, `ClosureHash`
2275 → 127, PIT run mutation analysis 309 s → 163 s under higher load; details and conditions in
`docs/research/execution-economy.md`.

**The alternative that lost.** Leaving `runEnd` alone and treating the Phase 7 number as a report
budget — rejected: profiling put 86% of main-thread listener samples in the closure walk and only
3% in `runEnd`; optimizing string building/report layouts would have shaved milliseconds. Also
rejected: changing `ClosureHash.compute`'s per-call contract for unresolvable dependencies — the
memo lives in the keyer, so `compute` keeps its per-walk nonce semantics (and its tests).

**Cost.** No new schema/output change; the dogfood target includes the edited engine packages, so
self-referential closure hashes re-key and +22 mutants come from the cache code; baseline
regenerated and triaged (`docs/history/dogfood-backlog.md`), no untriaged survivor.

**Revisit when.** A real-project profile shows the closure walk still above a few percent of wall
(e.g. very large classpaths), or the next lever (killing-test memoisation, rec #2) lands and the
profiles are re-taken on a quiet machine.

## 2026-12-16 — C5 shipped: semantic delta signatures drive INEFFECTIVE classification

**Decision.** The delta signature in the key triple is semantic where the operator's mutation
description names the change and its target (`C5.md`): `sem:<effect>:<target>@L<line>` for the
field-write effects (`field-write-removed:<field>`, `field-default-written:<field>`), so
`bradley.FIELD_WRITES` and `bradley.FIELD_WRITES_STRICT` on the same field and source line share
one delta signature while the operator id still keeps their keys distinct. INEFFECTIVE stays
derived downstream by `Taxonomy` from `methodContentHash + deltaSignature`; no `MutantStatus`
value is added. Every case where the semantic signature cannot be computed falls back to the
positional instruction indexes with the reason recorded in the signature itself:
`pos:<indexes>#no-target` (description names no recognised target), `#no-description`,
`#no-source-line`. The fallback is total: no mutant is dropped and no key changes shape beyond
its `d` string.

**Measured effect.** Dogfood corpus: INEFFECTIVE findings 0 before → 19 after (18 of them the
semantic field-write pairs, 1 an existing cross-operator positional-fallback collision). The
dogfood baseline was regenerated and two consecutive runs produced identical keys and statuses:
1968 → 1978 mutants (the new `DeltaSignature` class and the changed `DefaultMutantIdentity` sit
in the mutated identity package, plus the merged `t_eb02929b` closure-hash determinism fix), with
KILLED 1898 → 1904, SURVIVED 26 → 27, NO_COVERAGE 41 → 44, TIMED_OUT 3 → 3. The unchanged fixture
checkAccessPath has no duplicate field-write site, so its 14 findings and 0 INEFFECTIVE stay put.

**The alternative that lost.** Keeping the positional instruction indexes and relying on the
taxonomy alone (INEFFECTIVE rare), or dropping the site anchor (description-only delta): the
former makes real equivalent field-write pairs invisible; the latter collapses two writes to the
same field on different lines into one key and silently drops a mutant from the results map. Also
rejected: putting the operator id in the delta signature (kills cross-operator equality) or a
bytecode offset (differs between operators on one site, not JDK-stable).

**Cost / known limits.** The semantic form covers target-bearing field-write descriptions only;
cross-class lambda/stream collapse from DESIGN §C5 stays deferred (needs constant-pool resolution).
The site anchor is the source line, so a reformatting that moves a line changes that mutant's
key (the method content hash is still line-invariant). Shared field-write key shape means a
same-operator repeated write to one field on one line is the same mutation.

**Revisit when.** Cross-class lambda/stream delta collapse is implemented, or a non-field-write
operator needs cross-operator equivalence; extend the recognised effects in `DeltaSignature`, not
the key shape or the status enum.

---

## 2026-12-16 — Killing-test memoisation blocked: PIT's `TestPrioritiser` SPI runs before execution and receives no results

**Decision.** Killing-test memoisation (rec #2 of the Phase 7 measurement) is **not built**.
PIT's prioritisation SPI — `TestPrioritiserFactory` (`org.pitest.mutationtest.build`, discovered
via `META-INF/services`, `SettingsFactory.getTestPrioritiser`) and
`TestPrioritiser.assignTests(MutationDetails) → List<TestInfo>` — is a *pre-execution assignment*,
not a per-kill feedback hook. Verified against the pinned jars (`pitest-entry` and `pitest` 1.30.2
sources, and `javap` on the 1.29.10 CI leg — byte-identical interfaces and the same
`FilteringPrioritiser(firstOrDefault(...))` wiring):

- `assignTests(MutationDetails)` receives only the mutation; the factory receives
  `(Properties, CodeSource, CoverageDatabase)` — no results and no history. Its return value is
  stored as `MutationDetails.testsInOrder` in `MutationSource.createMutations` (`MutationSource`
  `.java:72`), which `MutationTestBuilder.createMutationTestUnits` calls for every target class
  (`codeClasses.stream().flatMap(c -> mutationSource.createMutations(c))`) while building all
  units up front.
- `MutationCoverage.runAnalysis` finishes `buildMutationTests` (line 173) before
  `MutationAnalysisExecutor.run(tus)` starts any minion. The minion's
  `MutationTestWorker.processMutation` translates the already-fixed `testsInOrder` list and exits
  at the first failing test; no plugin call happens between mutants in a run.
- Runtime probe (a plugin-side `TestPrioritiserFactory` on the tool classpath, run over
  `corpus/fixture-field-writes`): PIT loaded it as the sole prioritiser (the real seam works — no
  duplicate-plugin error) and called `assignTests` for all four main-phase mutants before PIT
  printed `Created 2 mutation test units`, with no call during execution. So "remember the last
  killer and try it first for subsequent mutants" has no seam: mutant *n*'s killer does not exist
  when mutant *n+1* is ordered.

Other seams examined, none of which give within-run feedback: `MutationResultInterceptor.modify`
(controller-side, sees completed `ClassMutationResults`, can only rewrite results — no ordering
API, and units are submitted together); `TestFilter` / `FilteringPrioritiser` (runs inside
`assignTests` at generation time, and only excludes tests); the `History` SPI (`History.analyse`
is called once before the run and may return `NOT_STARTED` results with a modified test order —
PIT's own comment in `MutationTestBuilder.filterAlreadyAnalysedMutations` — but `recordResult`
only arrives after each unit, so this supports a persisted prior-run killer, not within-run
learning, and Bradley's reuse already skips unchanged mutants); `TestPluginFactory` (minion-side
runner replacement — C9, not built, excluded by the card).

**The alternative that lost.** Shipping a static `TestPrioritiser` that moves a remembered test
first from a persisted prior-run file (cross-run only, no measured benefit, thin overlap with
reuse), or rewiring `testsInOrder` in a PIT fork — both rejected: no measured reduction, or
forbidden by the no-fork constraint.

**Cost.** No production code; documentation only (this record, `docs/research/execution-economy.md`
answer (c), `docs/research/upstream-opportunities.md`, `docs/agent/DESIGN.md` C9). Phase 7's −8.6% / −9.3%
measurement stands as what within-run memoisation would save if PIT had the hook.

**Revisit when.** PIT adds per-mutant result feedback to `TestPrioritiser` (or re-prioritisation
inside the minion); then the measured −8.6–9.3% test-execution saving is reachable from a plugin.
Cross-run killer ordering could be considered with the history-driven prioritiser if a
quiet-machine profile justifies it.

---

## 2026-12-16 — P7.2 follow-on closed: the deferred rendering is P8.1/P8.3, no new contract or status

**Decision.** The `@Survivable` report section and history bars that contract `P7.2.md` deferred to
"Phase 8" are already delivered by `P8.1.md` (the survivable section and exclusion-aware totals) and
`P8.3.md` (the per-run history bars over the delta-log window). This follow-on therefore adds no new
contract, render code or `MutantStatus` value: `P7.2.md`'s non-goal is removed and replaced by a
Delivery note pointing at P8.1/P8.3, and `reporting.md` §1 records the shipped surface.

The render already satisfies the deferred obligations, verified against the existing gates: HTML
section grouped per element and per `@Domain`, deterministic ordering (total sort key + `TreeMap`),
bars one cell per recorded run in `MutantKey`'s own window plus the current run (green/red/gray),
missing or unreadable history rendering no bar, `MutantStatus` still 9-valued, suppression a
classification. Unit coverage is `ReportHistoryBarTest` (P8.3#O1–O4, I1, failure behaviour);
end-to-end is `checkReport` on `corpus/fixture-report`.

**The alternative that lost.** Re-implementing the section/bars or adding a second follow-on
contract — rejected: the surface, invariants and obligations already exist and are shipped and
tested; duplicating them would create two sources of truth for the same HTML.

**Revisit when.** A P8.1/P8.3 obligation changes and the render must move with it; or P7.1's own
Phase 8 deferral (the stake callout layout) is picked up.

## 2026-12-16 — History-driven test prioritiser: gate met on share, blocked by the same SPI (no code)

**Decision.** Recommendation #3 is **not built**. Re-measured on a quiet machine after the
report-render trim (`t_04b1d339`) and the memoisation finding (`t_b454523d`): the dogfood PIT run
(wall 127.75 s, mutation analysis 123 s, 2,005 mutants) still puts 44.6% of per-mutant CPU
(200.6 s CPU ≈ 25.1 s wall-equivalent, ~19.6% of wall) in test execution + JUnit container setup,
so the remaining share is real. But the ordering the card asks for ("order tests so likely killers
run first" / last killer) is not expressible from a Bradley plugin: re-checked PIT 1.30.2 sources
show `TestPrioritiser.assignTests(MutationDetails)` is called from `MutationSource.createMutations`
while all units are built, before any minion runs, with no results, and the minion consumes the
fixed `testsInOrder`. The only plugin-reachable alternative is prior-run/static ordering from the
persisted baseline; its `t` killing-test field exists only for mutants Bradley's `ReuseHistory`
already skips (unchanged key and class fingerprint), and mutants that do execute have new keys
with no prior killer. Ordering by aggregate historical test kill rates is possible in theory but
unmeasured. No hack around the SPI was attempted.

**The alternative that lost.** Building a static `TestPrioritiser` seeded from the previous
baseline (or from aggregate kill-rate history) to chase the −58.9% oracle ceiling — rejected:
the oracle number is measured with the same-run killer, and the prior-run data is consumed by
reuse before the prioritiser could use it, so the expected benefit is unproven and overlaps reuse.

**Cost.** No production code; the quiet re-measure and SPI evidence are in
`docs/research/execution-economy.md` (Recommendation #3) and the row is updated in
`docs/research/upstream-opportunities.md`.

**Revisit when.** PIT exposes per-mutant result feedback to `TestPrioritiser` (or re-prioritises
inside the minion); otherwise "order tests by last killer" stays an upstream candidate and the
measured ceiling stays an oracle bound, not a plugin target.

## 2026-12-16 — C5 Amendment 1: cross-class lambda/stream targets resolve from the constant pool

**Decision.** Close the deferred cross-class lambda/stream collapse: `LambdaTargetIndex` scans the
project class bytes once and reads the `invokedynamic` implementation handles at `Stream` stage
call sites, building both call-site → lambda target and target → call-site directions.
`DeltaSignature` folds the resolved target into the semantic signature: stream-stage removals
become `sem:stream-<stage>-removed:<target>@L<line>` (target is the method reference
`<owner>.<method>`, a synthetic lambda canonicalised to `<owner>.lambda#L<bodyLine>`, or `stream`
for a stage with no lambda), and a `replaced boolean return with true for <owner>::<method>`
mutant consumed by a stage takes that stage's signature at the call-site line. A synthetic lambda
is anchored on its source line rather than the compiler ordinal, so a JDK's lambda numbering cannot
re-key it; the platform default `key(method, mutant, index)` delegates to the two-arg key for
identities that do not use the index. No new `MutantStatus`, no `MutantKey` shape change, no
`Taxonomy` change — only the `d` string moves for stream-stage and boolean-return-true
descriptions. `BytecodeKeyer` builds the index lazily from `ClassPathIndex` and passes it through.

**Measured effect.** Dogfood corpus: 2005 → 2114 mutants (+109 from `LambdaTargetIndex`, its
visitors and the amended `DeltaSignature`), KILLED 1929 → 2037, SURVIVED 29 → 33, NO_COVERAGE
44 → 41, TIMED_OUT 3 unchanged; all new logic mutants are killed by `DeltaSignatureTest` (15
tests with real compiled stream fixtures) except four compiler-generated `this$0` capture writes
and two `BytecodeKeyer` cache-assignment removals, recorded in `docs/history/dogfood-backlog.md`.
INEFFECTIVE findings derived from duplicate `(methodContentHash, deltaSignature)` keys among
survivors on the dogfood baseline: 18 → 24 (the six new are the three new SWAP/STRICT survivor
pairs, 2 findings each; no existing pair regressed). Two consecutive runs produced the same 2114
keys and statuses (only PIT's `t` killing-test label varies for multiply-killed mutants);
`checkAccessPath` stays green at 14 findings / 0 INEFFECTIVE (its fixture has no stream lambda).
`docs/dogfood-baseline.jsonl` regenerated; tests 835 → 843 (`docs/claims.md`).

**The alternative that lost.** A description-only semantic form for stream stages (target
`stream@L<line>`) without reading the constant pool — rejected: it collapses the two operators on
one site but cannot see which predicate the stage consumes, so the DESIGN §C5 `filter removed` /
`lambda returns true` pair and cross-class method references stay distinct. Also rejected: carrying
the resolved target as a new `MutantKey` field or rewriting the operator descriptions to include the
handle — a key-shape migration and a message-format coupling, where folding the target into `d`
keeps the schema and the operators unchanged; and anchoring the lambda mutant on its own body line
— a multi-line lambda would then not share the stage's call-line anchor.

**Cost / known limits.** The scan reads every project class twice (method-fact pass then call-site
pass); a lambda or method reference consumed by two stream stages collapses on the
lexicographically first site (class, method, line, stage) as the deterministic tie-break. Only the
stream-stage removal descriptions and PIT's boolean-return-true wording are recognised; other
lambda effects stay on the positional fallback (deferred in `C5.md` Non-goals).

**Revisit when.** Another lambda effect (arithmetic/string return) needs to collapse with a stream
stage, or a multi-stage target needs per-stage disambiguation beyond the first-site tie-break.

## 2026-12-16 — C5 Amendment 2: non-boolean lambda effects get their own semantic deltas

**Decision.** Close the remaining C5 deferred note: `DeltaSignature` now recognises PIT's
arithmetic descriptions (`MathMutator`'s `Replaced <from> with <to>`) as
`sem:arithmetic-replaced-<from>-to-<to>:<target>@L<line>` with the target canonicalised from the
mutant's own location (`LambdaTargetIndex.canonicalTarget` maps a synthetic lambda to
`<owner>.lambda#L<bodyLine>`), and PIT's return-value descriptions (`replaced ... for
<owner>::<method>`) as `boolean-return-true` (existing), `boolean-return-false`, `return-zero`
(primitive and boxed zero collapse), `return-empty-string`, `return-null`, `return-empty-list`,
`return-empty-map`, `return-empty-set`, `return-empty-optional`, `return-empty-stream`. The owner
separator in PIT descriptions is normalised (`/` → `.`) before canonicalisation, since PIT emits
internal class names in `getDescription()`. Only boolean-return-true folds into
`stream-<stage>-removed`; an arithmetic or string-return mutation inside a lambda changes its
result rather than removing the stage, so it keeps its own effect and the mutant's line. No new
public type or method; `LambdaTargetIndex` is unchanged; only the `d` string moves for those
descriptions.

**Measured effect.** Dogfood: 2114 → 2127 mutants (+13, all new `DeltaSignature` logic, all
killed by four added `DeltaSignatureTest` cases citing C5#O13–O16); KILLED 2037 → 2050, SURVIVED
33, NO_COVERAGE 41, TIMED_OUT 3 unchanged; INEFFECTIVE findings 25 → 25 (no dogfood operator emits
these PIT descriptions, so no INEFFECTIVE pair moves). 513 existing keys were re-hashed because
their method closure includes the changed `DeltaSignature` class; the 35 untriaged keys against
the old baseline are re-keyed copies of recorded non-KILLED sites, with zero status regressions.
`docs/claims.md` tests 843 → 847; baseline regenerated; a second run matched keys and statuses.

**The alternative that lost.** Folding non-boolean lambda mutants into the consuming stream stage's
`stream-<stage>-removed:<target>@L<call-line>` delta — rejected: it would call an arithmetic or
string-return change inside a lambda equivalent to deleting the stage, which is false for every
stage except a boolean-true predicate and would let INEFFECTIVE hide a real behavioural change.
Also rejected: deriving the arithmetic target from the method name text (it carries no target) or
adding a new `MutantKey` field for the effect — the location already names the method and the key
shape stays unchanged.

**Cost / known limits.** A synthetic lambda target is still canonicalised by its body's first
source line, so two lambdas whose bodies start on one source line collide on target (the mutant
line anchor still separates distinct operations). A null index keeps the raw `owner.method`
target, including the compiler ordinal, in the semantic form — documented fallback, not a collapse.

**Revisit when.** PIT adds a non-boolean effect whose wording is outside these families, or a
lambda target needs disambiguation beyond owner + first body line.

## 2026-12-16 — D4J JUnit 3 gap: the 11 Math bugs re-scored with `suite.setName` stripped

**Decision.** Option (a): re-score all 11 bugs in a scratch copy of the Defects4J checkouts
(`/tmp/d4j-rescore`, outside the repo). Only the `suite.setName(...)` line in
`src/test/**/*.java` was removed; the patched test classes were recompiled against the existing
`cp.test` classpath and scored through `scripts/d4j_evaluate.py` with the same mutator set and
packages. The 11 went from 1,911 / 16,060 killed (13,292 NO_COVERAGE) to 10,402 / 16,060 killed
(64.8%, 2,252 NO_COVERAGE, viability 99.91%); mutant totals are unchanged. `docs/results-math.json`
now carries the re-scored rows (`test_source_patch`) and the full Math aggregate (56,727 mutants,
37,474 killed, 66.1% overall / 76.5% of covered, viability 99.79%), with the pre-re-score aggregate
kept as `aggregate_unpatched_baseline`. `docs/research/G4-evaluation.md` shows both, plus the per-bug
before/after table. No product code, script or repo test source changed.

**The alternative that lost.** Option (b), labelling the 11 `unmeasured` and leaving the excluded-11
aggregate — rejected: the controlled fix reproduced through the real sweep script in-session, and
leaving 16,060 rows (13,292 NO_COVERAGE) out of the aggregate understated the measured Math kill
rate (51.1% vs 66.1%) and left Math-98/102/105 scores unknown on no evidence. Also rejected:
patching PIT's discovery heuristics in the product runtime, or rewriting test sources in the repo;
both are changes to evaluated artefacts, whereas the scratch patch isolates the discovery variable.

**Revisit when.** Upstream PIT fixes `isJUnitThreeSuiteMethodNotForOwnClass`; re-run the sweep on
unpatched sources and confirm these numbers before dropping the scratch-patch caveat.

## 2026-12-16 — D4J buggy revisions probed on a 10-bug sample: the differential signal is the failing test, not the mutation report

**Decision.** Probe the buggy revisions (Math-1 to Math-10, 6,794 of 56,727 mutants) instead of
claiming the fixed-only sweep says nothing about buggy code. The unpatched buggy revision has no
mutation report: its Defects4J triggering tests fail, and PIT 1.30.2 refuses a non-green suite
(`PitHelpError: tests did not pass without mutation ... requires a green suite`); `--skipFailingTests`
drops whole test classes that contain a failing method (Math-1: 6 classes → 3, all then dropped,
329/329 NO_COVERAGE). The probe therefore neutralises `d4j.tests.trigger` methods in a scratch copy
of **both** revisions (outside the repo; `@org.junit.Ignore`, plus the inherited
`AbstractLeastSquaresOptimizerAbstractTest.testGetIterations` for Math-6), recompiles, rescoring with
`eval_external.py` over the same packages/tests, and diffs the PIT XMLs mutant by mutant. Result:
with the trigger methods neutralised the buggy and fixed reports are practically identical —
4,951 vs 4,954 killed of 6,794, 7/10 bugs status-identical (Math-3 differs by one flaky timeout),
and the remaining flips are 1–6 local changes per bug at the fixed methods (Math-6 `CMAESOptimizer`,
Math-7 `AbstractIntegrator.acceptStep` plus integrators). The differential detectability the
evaluation was missing lives in the trigger tests: on the fixed revision they kill 107 of the 6,794
sample mutants (fixed full 5,061 − trigger-ignored 4,954; 0–83 per bug), and on the buggy revision
they fail. Recorded in `docs/results-math.json` (`buggy_revision_probe`) and
`docs/research/G4-evaluation.md` § Buggy vs fixed revisions; the fixed-revision aggregate (56,727 mutants,
37,474 killed, 66.1%) is unchanged.

**The alternative that lost.** (a) Treating the buggy revision as unmeasurable and leaving the
completeness question open — rejected: the scratch trigger-neutralisation isolates one variable and
gives a real comparison. (b) Scoring only with `--skipFailingTests true` — rejected: PIT drops every
test class containing a failing method, so the coverage collapse (0/718 lines on Math-1) measures the
flag, not the code. (c) Claiming a differential from the fixed reports alone — rejected: without a
buggy-revision report there is nothing to compare against, and the comparison shows the report does
not separate the revisions.

**Revisit when.** The evaluation needs a mutation-report-only detector of buggy code (a bug-location
or suspiciousness metric, not a kill-rate report), or the probe is extended beyond the first 10 Math
bugs — the sample is 10/106 and JUnit 4-era only, so the conclusion is scoped to it.

## 2026-12-16 — Drop the stale uncommitted `t_d55b9c49` worktree edits as superseded

**Decision.** Drop the uncommitted edits left in `.worktrees/t_d55b9c49/` by card `t_d55b9c49`
(string-constant extraction in `ApplicabilityMatrix`, `TypeRoleClassifier`, `ExplainPolicy` and
`ReportWriter`; exhaustive-switch `AssertionError` in place of `default:`; a regenerated
`docs/dogfood-baseline.jsonl`) and remove the worktree. Before the drop, main already carried the
same cleanup from later merged work under different constant names (`REASON_NO_ENTRY`,
`REASON_MUTATE`, `ANNOTATED_AT`, `JSON_NULL`, `QUOTED_GT`), plus the R5 tabs, P8.6 access-path
matrix and R2 remediation that the worktree snapshot predates; the diff has no remaining behaviour
not already on `main`. The stale baseline file is replaced by the merged-tree regeneration.

**The alternative that lost.** Re-applying the snapshot as a patch — rejected: it would revert
merged R5/P8.6/R2 code and re-introduce duplicate constants, with no functional gain.

**Revisit when.** Never; the worktree branch (`t_d55b9c49-...`) is already merged as `906c498`.

## 2026-12-16 — C9 accelerated runner trigger re-checked: not met, no code

**Decision.** C9's revisit trigger is a quiet-machine profile showing JUnit 5 container setup
above half of total wall on a real project (`docs/agent/DESIGN.md` C9; `docs/history/decisions.md` 2026-12-16
Phase 7 gate). Against the current `docs/research/execution-economy.md` numbers the trigger is not met, so
the `TestPluginFactory` container-reusing runner is **not built**. The clean-machine re-measure
(10:33 UTC, load 7.54 at start, 110.97 s wall) puts the whole test-execution + JUnit 5 container
init slice at 200.6 s CPU = 44.6% of per-mutant CPU ≈ 25.1 s wall-equivalent ≈ 23% of wall; the
earlier verbose run (`--verbose` minion timers, 127.75 s wall) gives the same slice at ~20%
(19.6%). The profile does not separate container setup from test bodies, so container setup is at
most that ~20–23% and is bounded well below half of total wall (50%). The SPI verification stands:
`TestPluginFactory` is a reachable seam (`docs/research/upstream-opportunities.md`, seam verified), and
C9 stays deferred at its measured bound.

**The alternative that lost.** Building the runner anyway because the seam exists and the slice is
a real ~20% — rejected: C9's own trigger is container setup > half of wall; at ≤23% the highest
maintenance-risk item on the roadmap (PIT test-plugin ABI break, two-version CI) buys at most a
minority slice, and PIT's per-mutant hot-swap (55.5% of per-mutant CPU, 24.4% wall) plus minion
startup (~71 s residual) are outside what the plugin can touch.

**Cost.** Docs only — no code, no contract; `docs/research/upstream-opportunities.md` row status updated to
"seam verified, C9 not triggered".

**Revisit when.** A quiet-machine profile on a real project separates container setup from test
bodies and shows container setup above half of total wall.
