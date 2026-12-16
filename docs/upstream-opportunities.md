# Upstream opportunities — improving base PITest

Bradley is built on PIT's extension points, not a fork of its engine. Several of the things Bradley
does are *improvements over base PIT* — gaps in PIT's own correctness or scalability that Bradley
closes. This file tracks them so the project knows, at any time, what could (or should) be
contributed back upstream and which gap each one closes.

**Status conventions:** `shipped` = live in Bradley's pipeline; `upstream candidate` = identified but
not yet proposed to PIT; `upstream proposed` = an issue/PR exists.

The floor is parity: none of these make PIT's own behaviour worse; each either preserves it or closes
a gap. No item here is a regression — that is a hard constraint, not an aspiration.

**Scope note:** "improve the base" does not mean modifying PIT's mutation operators or engine.
Bradley *adds* operators through the `Mutator` SPI and improves *reuse granularity* through its own
keyer + cache; it never changes what PIT's existing mutators generate or how PIT's core decides to
run them. The improvements below close a gap PIT's own behaviour leaves open — soundness or
scalability — rather than alter PIT's core mutation behaviour. And item 1 is operator-agnostic: when
Bradley runs, mutant-level reuse applies to *every* mutant (PIT's standard mutators and Bradley's
operators alike), not just Bradley's own.

## Core improvements (upstream-contributable)

### 1. Mutant-level history — vs PIT's class-hash `History` SPI

| | |
|---|---|
| **Base PIT** | the `History` SPI invalidates at class granularity — a changed class re-runs *every* mutant in it. |
| **Bradley** | `MutantKey` = method content hash + operator + delta signature, keying individual mutants, so only the mutants whose own code changed re-run. |
| **Gap closed** | speed — the dominant lever on large code bases: re-run the changed slice, not the whole class. |
| **Status** | shipped (P5.5–P5.6 keyer, reuse P6.1–P6.5). Upstream candidate — `PLAN.md` follow-up: mutant-level filtering/prioritisation hooks on the `History` SPI. Use cases and gaps in PIT 1.30.2's SPI: `upstream-history-spi.md`. |

The keying is operator-agnostic: every mutant — PIT's standard mutators and Bradley's own alike — is
keyed the same way, so this is not scoped to Bradley's operators. It does not, however, change PIT's
base `History` SPI for anyone *not* running Bradley — that is the upstream contribution.

### 2. Dependency-closure invalidation

| | |
|---|---|
| **Base PIT** | a class's history hash is its own bytecode; a change to a class it *calls* does not change the dependent's hash. |
| **Bradley** | `ClosureHash` folds the transitive dependency closure, so a dependency change re-runs its dependents. |
| **Gap closed** | soundness — a dependency change that alters behaviour while leaving the dependent's own bytes identical is silently reused by base PIT. |
| **Status** | shipped (P6.2). Upstream candidate. |

### 3. Test-fingerprint reuse

| | |
|---|---|
| **Base PIT** | reuse keys on the code-under-test, not the tests; an edit to a test (without a code change) reuses a stale verdict. |
| **Bradley** | test-content fingerprints; editing a test re-runs the mutants it covers. |
| **Gap closed** | soundness — prevents a stale KILLED/SURVIVED when only the tests changed. |
| **Status** | shipped (P6.3). Upstream candidate. |

### 4. Cross-JDK-stable keys

| | |
|---|---|
| **Base PIT** | mutant identity is not guaranteed stable across JDK versions, so a JDK upgrade can invalidate the whole reuse cache. |
| **Bradley** | keys are a pure function of bytecode, stable across JDK versions. |
| **Gap closed** | reuse survives JDK upgrades. |
| **Status** | shipped (P6.4). Upstream candidate. |

## Additive value — Bradley's layer, not base-PIT gaps

These are things Bradley does *better than* PIT's base reporting, but they do not replace or change
base PIT behaviour; they are Bradley's own output. They supplement PIT's class-level reporting rather
than replacing it, so they are not upstream candidates in the same sense as the four above.

### 5. Per-method / per-test / per-mutator aggregation

Base PIT reports mutation score at run/class level. The per-mutant events enable method-level scores
(hot-spot identification), test effectiveness (mutants-killed-per-test), and mutator effectiveness
(which operators survive most). None of these exist in PIT's base reports.

### 6. Significance levels (`@Stake`)

Base PIT has no notion of a test's significance. `@Stake`'s IGNORABLE→CRITICAL levels drive
build-failure and report nuance that base PIT's HTML ("basic, unfiltered, no nuance") lacks.

## Unexploited extension points

PIT's extension surface beyond the four above, and Bradley's status on each. The rows marked "needs
SPI verification" have not been checked against PIT's actual seam — they are directions, not
established opportunities.

| Point | Bradley status | Notes |
|---|---|---|
| RTA precision (reachable test analysis) | untouched | the "walk project code + one step into dependencies" thread — tuning PIT's reachability for precision vs cost. |
| Test prioritisation (fail-fast kill) | blocked from a plugin | PIT's `TestPrioritiser` is called once per mutant while mutations are generated, before any test runs, and gets no results (`MutationSource.createMutations`; `assignTests(MutationDetails)`), so neither within-run killing-test memoisation nor "order tests by last killer" has a plugin seam — verified 1.30.2/1.29.10 (`docs/decisions.md` 2026-12-16). Static or prior-run ordering is reachable, but a persisted prior killer only exists for the mutants Bradley's reuse already skips (unchanged key + class fingerprint), so it has no measured benefit; per-mutant result feedback is the upstream candidate. |
| Test-framework plugins (`TestPluginFactory`) | rides PIT's JUnit/TestNG | Bradley relies on PIT's adapters; a custom plugin is a possible seam for framework-specific hooks. Needs SPI verification. |
