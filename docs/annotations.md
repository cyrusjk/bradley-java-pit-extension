# Annotations — requirements working draft

**Status:** design draft, not yet contracted. The annotation set, targets, and
precedence are settled (@MustKill shelved 2026-12-11; @Survive → @Survivable). The
feedback-class reading seam is proven by the shipped @Stake wiring; the control-class
seam is still open and gates whether control annotations are a first tranche or a
later one. The resolution architecture (how annotations are discovered and their
effects resolved — §5) is drafted 2026-12-11, pending a maintainer ruling. This is
the consolidation point before any contract (FULL pipeline) is written.
**Author:** Project maintainer
**Last updated:** 2026-12-11

Bradley annotations are **test-side only**. None live in production code — a
test-tooling dependency in prod code is a code smell and a security risk, and
the earlier "policy on the code under test" idea is abandoned. Everything
below applies to test classes, test packages, and test methods.

---

## 1. The annotation set

Four annotations, all `@Retention(CLASS)`, all `@Repeatable` (the single
`mutators`/`level` form covers the common case; repeatability is for the rare
"two levels or two texts on one element" and is a backward-compatible add).

| Annotation | `@Target` | Purpose | Parameters |
|---|---|---|---|
| `@Domain` | `PACKAGE, TYPE, METHOD` | Name a capability this element covers (DB access, payments, service, critical); scope mutation to it; multiple domains may apply to one element | `name`, `include`, `exclude` |
| `@Mutate` | `TYPE, METHOD` | Narrow/widen operators on the code a test covers — **experimental** (P7.4): `operators`, `scope` (`NARROW`/`WIDEN`); engine-time seam, feature `bradley-scope` |
| `@Stake` | `TYPE, METHOD` | Weight the significance of an outcome involving this test | `level`, `mutators?`, `text?` |
| `@Survivable` | `TYPE, METHOD` | Declare these mutations survivable here: a survivor is acknowledged and excluded from the score; `text` surfaces downstream | `mutators`, `text?` |

**`mutators`-array convention (ruled 2026-12-11; member type settled same day):** the member
stays `String[]` — a closed enum cannot name PIT built-in operators, which would force blanket
(all-or-nothing) whenever they matter; strings keep full per-operator control (maintainer).
Names are validated at **runtime, fail-fast**, in two passes (ruled 2026-12-11). **Startup
sweep**: at `runStart`, enumerate the run's test class list — which already includes nested
classes under any glob matching the outer (verified 2026-12-11: `Glob` maps `*`→`.*`, and
`findClasses` returns `Outer$Nested.class`, so `@Nested` coverage needs no separate reads) —
and check every annotation mutator name against the run's configured operator universe, failing before any
mutation work if a name matches nothing — one error, every location (element, name, valid set).
Classes curated out of the run are ignored: they cannot run, so their annotations cannot affect
results. **Runtime backup**: framework expansions (JUnit4 suite references, inherited `@Test`
attribution) can execute tests from classes the sweep never saw; for those, result-time
resolution — which already reads the test's annotation bytecode — validates each name against
the universe and throws a clear exception (class, method, name, valid set) on an improper name.
The backup throws on names, never on unswept membership, so legitimate expansions pass
silently; silent failure is excluded by construction — every executed test's names pass exactly
one of the two checks. Matching stays the shipped bare-name rule.
Omitted = ALL (the annotation applies to
every operator — the blanket form, no warning); an explicitly empty array = NONE (applies to no
operator — inert, treated as absent; `@Stake` and `@Survivable` both log a warning (ruled
2026-12-11, warn only), because an empty array where
operators were meant is almost always a mistake). The distinction is bytecode-visible: ASM's
`visitArray` never fires for an omitted pair and fires with zero values for `mutators={}`
(probe-verified). Fixed in the shipped `@Stake` reader — see §6.6.

`@Domain` and `@Mutate` are partners — together they read "for this domain,
apply only these operators". Domains extend to methods (ruled 2026-12-11):
multiple domains may apply to the same package, class, or method (DB access,
payments, service, critical, …), and a per-domain fail threshold is a
config-policy requirement for the control tranche (`package-info.java` remains
the natural home for package-level domains). `@Stake`/`@Survivable` are facts
*about the test*, so they live at method/class level.

### The `text` field

`text` (not `reason`) contextualizes a finding; it never replaces the
mutation's own description. A finding carries two distinct fields, rendered
together: the operator's description ("`SWAP_PARAMS` swapped the last two
arguments") and the author's `text` ("covered in integration tests", "ignore
until ABC-123 is fixed"). The javadoc on the parameter carries the
"contextualizes, doesn't replace" contract.

---

## 2. Precedence

`config > annotation > default`.

Config wins because it is the per-developer, no-recompile override; the
annotation is the committed intent that travels with code. Every annotation is
inert when absent (`@Stake` = `NORMAL`, `@Mutate` = all operators,
`@Survivable` = no declarations, `@Domain` = unscoped). Every annotation needs a
config equivalent (third-party/generated code cannot be annotated) — same
config-section question as the parked P3.3.

---

## 3. Reading seam — the gate

Split by *when* the annotation must be read:

- **Feedback** (`@Stake`, `@Survive`, `@MustKill`) are needed at **report
  time**. The report listener can reach the test classpath via
  `ListenerArguments.data()` → `ReportOptions` →
  `getMutationClassPaths().test()` (test class names) + `getClassPath()`
  (bytecode read). No `TestPlugin`, no engine hook, no extra config.
- **Control** (`@Domain`, `@Mutate`) are needed at **discovery/engine time**
  (operator narrowing before mutation, scope before running). These need the
  test-plugin seam (`TestPluginFactory`, a ServiceLoader SPI — verified
  auto-discovered, no build config) or a config-first expression.

Verified bytecode facts: package annotations land in
`package-info.class` as a class-level `RuntimeInvisibleAnnotations` attribute
(CLASS retention → invisible to reflection, visible to ASM), read identically
to a class-level annotation on any test class; only the target name differs
(`<package>.package-info`). `ClassReader` reads invisible annotations by
default.

**Resolved for the feedback class (2026-12-11):** the shipped `@Stake` wiring
proves the report-time read — `StakeResolver` reads test bytecode from the
classpath at report time, `checkStake` green end to end — so the
`getMutationClassPaths()` spike is moot for feedback annotations. The control
class (`@Domain`/`@Mutate`, discovery/engine time) still needs its own seam
check before that tranche.

---

## 4. Score interaction

@Survivable = run the mutation, capture the actual verdict, and keep the
results of **in-scope** mutants out of the score totals: for a mutant the
annotation covers (a listed operator, or any operator when the list is
null/omitted = blanket), any verdict — killed, survived, timed out — belongs
to the survivable section, not the totals (ruled 2026-12-11, superseding the
earlier "exclude a survivor; a kill helps the score" reading). Unlisted
mutations stay in the totals as if the annotation did not exist (maintainer
clarification, same day). Running beats skipping: the verdict is captured
either way. A TIMED_OUT under an in-scope annotation is an acknowledged
could-survive outcome — never a regression, never in the totals, and gray on
the history bar: it is an ambiguous signal, neither pass nor fail (vocabulary
below).

**Parameter semantics (ruled 2026-12-11):** `mutators` omitted = blanket —
every mutation that survives at this element is acknowledged. `mutators={}`
(explicitly empty) = inert — same effect as if the annotation were absent.
An explicit list acknowledges only those operators. The distinction is
bytecode-visible and probe-verified: javac writes no `mutators` pair when
omitted and a `mutators=[]` pair when explicitly empty, so the reader tracks
pair presence ("never visited" = blanket, "visited but empty" = inert). The
shipped `@Stake` reader conflated the two (empty set = blanket); it was
fixed to track pair presence — see §6.6 and §1's convention note.

**Report space (ruled 2026-12-11):** in-scope annotated mutants — any verdict,
per the totals ruling above — live in their own report section: per test
class/domain/method, a line item of Survivable mutations killed/survived
(domain grouping waits for the `@Domain` tranche; package/class until then).
They cannot be included in the totals. A
once-survivable mutation that is no longer survivable is the engineer's to
adjust: the report makes it visible, the tool never fails on it.

**Survivability history (ruled 2026-12-11, contract pending):** each annotated
mutation gets a history bar over the delta-log span — in the same table cell
as the mutation name (above or below it) for compactness. **Bar vocabulary (settled 2026-12-11, corrected same
day): green = KILLED; red = SURVIVED — the only fail; gray = every result
that indicates neither pass nor fail** — TIMED_OUT (an ambiguous signal:
"might indicate an infinite loop but we don't know for sure"), EQUIVALENT,
crashes (RUN_ERROR/MEMORY_ERROR/NON_VIABLE), NO_COVERAGE and no-data
iterations (missing data and no data are indistinguishable, both gray). Gray
exists for exactly the ambiguous signals Survivable mutations produce — that
is why the annotation and this section exist. The status model
outside the bar is unchanged: TIMED_OUT stays broken/excluded (PIT counts it
detected; Bradley excludes it as broken). The bar spans the
mutant key's own history
window and never a rebaseline boundary. History is best effort, keyed by
`MutantKey` (ruled 2026-12-11): the key is content-addressed and carries no
class name, method name or line number, so a rename leaves it unchanged —
the report presents the current class & method names (developers navigate by
them) with the matched history. Logic edits and moves that shift the key
restart history; that loss is expected and is not a failure. No coarse
(class, method, operator) aggregation is built — the fine key is the best
effort. A mutation whose annotation went away drops out of the section.

Bradley computes its own score from its own `MutantStatus` model (where
`EQUIVALENT` is already a distinct, excluded status), so this is a Bradley-side
concern with no PIT-model obstacle. PIT's own HTML score has no post-hoc
exclusion switch (denominator = all results), and is out of scope — it stays
the unfiltered floor; Bradley's report is where the nuance lives.

---

## 5. Resolution architecture — discovery, handlers, disposition

Today each annotation is hand-wired end to end. `StakeResolver` and
`SurvivableResolver` are near-duplicates — each carries its own ASM visitor,
descriptor constant, `simpleNameOf`, method-over-class traversal and
empty-array warning — and the decisions are scattered across four unrelated
places: `ResultCollector.stakeOf` resolves stake inline, the survivable check
is a standalone function, `MutatorNameValidator` owns the sweep,
`ResultTimeNameCheck` the result-time backup. `@Domain` would repeat all of it.

**The layer.** PIT is the foundation — the engine, execution and base totals stay
PIT's, unmodified. Bradley is the layer above it: its core reads the test
annotations, manages the test and mutation metadata and results, and supplies the
data a complete report needs (the exclusion-aware totals are one consumer, not the
whole). The contracts below are that core's interpretation seam.

**The model.** An annotation is a **passive declaration**: inert member values
in test bytecode. It does not store, hold, resolve or do anything. The active
work is the resolution layer's: read the declaration, decide its effect on a
mutant result, carry that effect forward; conclusions derive downstream.
`@Stake` already implements this shape — `StakeResolver` reads,
`StakeResolver.resolve` interprets, `MutantResult.level` carries the output,
and `score()`/`SarifWriter`/`failOnCritical` derive conclusions — so this
architecture generalises what is proven rather than inventing a parallel
mechanism.

### 5.1 The four contracts

1. **Discovery** — one scanner. Input: a test class's bytecode. Output: the
   Bradley declarations and their parameters, per element (class + each
   method). Read once per class, shared by validation and decision; replaces
   the per-annotation ASM visitors.

2. **Handler** — per annotation, implemented in that annotation's own package
   (`StakeHandler` in `bradley.pit.stake`, `SurvivableHandler` in
   `bradley.pit.survivable`, future `DomainHandler` in
   `bradley.pit.domain`). Two jobs:
   - `validate(declarations, universe)` — parameter correctness. The startup
     sweep and the result-time backup both call it; each annotation package
     keeps its own rules.
   - `decide(effectiveDeclarations, mutationContext, sink)` — the decision
     about the mutant: given the owning tests' declarations (method-over-class
     already applied) plus the result, emit effects.

3. **Disposition** — the tracking. A typed effect collection the handlers fill
   per result, carried on `MutantResult`/the delta-log event so offline
   derivation sees it. Consumers query the effects they care about; the
   conclusions (excluded? fails?) derive there, not in the handler.

4. **Coordinator** — thin composition, no annotation knowledge. Holds the
   handler set; per result runs discovery (cached per class), resolves
   method-over-class, hands each handler the effective declarations, returns
   the disposition.

### 5.2 The flow

- `runStart` — every handler validates the supplied classes (the sweep;
  `CollectorListenerFactory.runStart` already exists).
- Per mutant — discovery (cached) → effective declarations per owning test →
  handlers decide → disposition.
- `runEnd` — consumers read dispositions: totals exclusion (Bradley's
  derivation, §4), SARIF significance, build failure, the survivable section.

### 5.3 Two seams

The pipeline above is the **result-time seam** — annotations that interpret
results (`@Stake`, `@Survivable`). `@Mutate` (operator narrowing/widening) is
a **discovery-time seam** — it changes which mutants are built, so it lives
in a PIT `MutationInterceptorFactory` under `bradley.pit.scope` (contract
P7.4, **experimental**: feature `bradley-scope`, on by default, disable with
`--features -bradley-scope`). It resolves each mutant's covering tests'
`@Mutate` declarations and narrows/removes or widens/generates mutants before
mutation testing; policies from overlapping covering tests combine by union.
`@Domain` can sit on either side depending on whether it scopes discovery or
groups results. Naming the split keeps the handler pipeline from becoming a
god-object that tries to do both.

### 5.4 Evolution and migration

A new result-affecting annotation = a declaration type + a handler in its
package + an effect type; the scanner, coordinator and `MutantResult` shape do
not change. Migration is behaviour-preserving and test-pinned: `@Stake` is
shipped and pinned by its obligations and `checkStake`; migrate it onto the
pipeline first, then `@Survivable` (whose unit seam is already in place). The
old standalone resolvers become handler internals or are retired.

### 5.5 PIT's totals are the base; Bradley's exclusion-aware totals are its own

PIT computes its totals in `MutationStatisticsListener` —
`MutationCoverage.createConfig` adds it directly (`ls.add(stats)`) alongside
Bradley's collector, and both consume the same `ClassMutationResults`
independently; `resultInterceptor()` is PIT-internal. There is no SPI seam, so
an SPI listener cannot filter PIT's totals. The contract-level "the run's
derived totals" therefore means **Bradley's own derivation** (the disposition
carried per mutant), never PIT's `MutationStatistics`; PIT's line stays the
unfiltered base, as §4 already records.

---

## 6. Open questions

1. **Reading seam** — feedback class: resolved (§3, shipped @Stake wiring).
   Control class (`@Domain`/`@Mutate`): open, gates that tranche.
2. **Control annotations config-first?** `@Domain`/`@Mutate` carry the
   coverage ambiguity (`@Mutate` on a test is a proxy for "the code this test
   reaches", which breaks when two tests cover the same mutant). They may be
   better as config (named code) with the annotations as a thin convenience.
3. **`@Stake` level set** — ordered enum, provisional `IGNORABLE / NORMAL /
   IMPORTANT / CRITICAL` (the scale runs both directions).
4. **First tranche** — feedback (`@Stake` shipped, `@Survivable` next) because
   it is report-time, unambiguous, and highest-value; control
   (`@Domain`/`@Mutate`) second. `@MustKill` is shelved — see `parking-lot.md`.
5. **Stale-suppression signal** — resolved (2026-12-11): the dedicated report
   space surfaces the killed/survived line items; the tool never fails on a
   marked mutant being killed; the engineer adjusts the annotation when it
   goes stale.
6. **`@Stake` empty-vs-omitted** — corrected ruling (2026-12-11, superseding the
   earlier note here, which inverted it): **empty array = NONE, omitted = ALL** —
   for `@Stake` as well as `@Survivable`. The shipped reader had conflated them
   (empty = blanket); fixed: the reader tracks bytecode pair presence, discards an
   explicitly empty array as absent (the annotation applies to no operator — an
   inert method-level array falls through to the class stake) and logs a warning;
   omitted stays blanket with no warning. The runtime model is unchanged — its
   empty set only ever means "all", since inert annotations never reach it.
7. **Survivability history** — design ruled 2026-12-11, settled in §4; the
   contract is the next step.
8. **Mutator member type + validation** — resolved (2026-12-11): **strings, validated at
   runtime, fail-fast, early sweep.** The enum direction was contested and dropped: a
   Bradley-only closed enum cannot name PIT built-ins, forcing blanket (all-or-nothing)
   whenever they matter. The sweep's seams are verified in the shipped wiring: `runStart()`
   is a listener hook already overridden by the collector (`CollectorListenerFactory`), the
   configured operator universe is `ReportOptions.getMutators()` (already wired for
   `ConfigHash`), and test bytecode is reachable via `ClassPathBytes` + the test class-name
   list (`StakeResolver`'s existing read path). A name that matches nothing fails the run
   before mutation work begins, with every mismatch reported at once (element, name, valid
   set). Enumeration source ruled (2026-12-11): the sweep walks the run's test class list
   (`getMutationClassPaths().test()`); classes outside it are ignored — curation (`targetTests`,
   `excludedTestClasses`, `includedTestMethods`, test-plugin filtering) keeps them out of the
   run, so their annotations cannot affect results — and a test that runs from an unswept class
   fails the run with a regular clear exception. Guard premise refined (verified 2026-12-11):
   discovery is bounded to supplied classes (`CoverageMinion.getTestsFromParent` →
   `findTestUnitsForAllSuppliedClasses`; the parent sends the `.test()`-pipeline classes), but
   framework-level expansions can execute tests from classes outside the supplied set: JUnit4
   suites (PIT ships `JUnit4SuiteFinder` explicitly — a `@SuiteClasses` list can reference
   unsupplied classes), JUnit5 `@Nested` (platform discovery within a supplied outer; whether
   `.test()` already includes `Foo$Nested` depends on Glob/findClasses semantics — unverified),
   inherited `@Test` from a base class outside the globs (identifier attribution unverified). A
   literal "not in the list → puke" guard would false-positive on these legitimate patterns.
   Ruled (2026-12-11, middle option): the startup sweep covers the supplied class list, and a
   runtime backup validates names at result time for tests that run from classes the sweep
   never saw — throwing on improper names, never on unswept membership. Silent failure is
   excluded by construction. The Glob/findClasses `$`-semantics probe is settled (2026-12-11):
   `Glob` maps `*`→`.*` and `findClasses` returns nested `.class` files, so `.test()` already
   includes `Foo$Nested` under any package glob matching the outer — the sweep enumerates the
   list as-is; no separate nested reads. S2 resolved (2026-12-11): the backup rides the existing
   per-result annotation read; improper names throw `IllegalArgumentException` (repo convention);
   no dedicated exit code (PIT has none — the exception surfaces non-zero through the existing
   path; JUnit's ConsoleLauncher is binary 0/1); no BuildMessage complement (PIT's verify channel
   is advisory only — it never fails the run). `@Survivable` warns on an explicit-empty array
   exactly as `@Stake` does (warn only — obligation O8). Contract: `docs/history/contracts/P7.2.md`.

*Parked:* `@Forget`/`@Remember` (reuse override), `@MustKill` — see
`parking-lot.md`.
*Related:* `reporting.md` §1 (remediation), §2 (`--explain`), `decisions.md`
P3.3 (config file), `parking-lot.md`.
