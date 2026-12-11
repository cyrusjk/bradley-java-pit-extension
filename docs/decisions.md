# Decisions

One-paragraph records for decisions that were not obvious, appended at the moment of the decision,
with the alternative that lost. No ADR ceremony. See `PLAN.md` §8.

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
