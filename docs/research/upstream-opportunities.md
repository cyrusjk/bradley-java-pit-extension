# Upstream opportunities — improving base PITest

Bradley is built on PIT's extension points, not a fork of its engine. Several of the things Bradley
does are *improvements over base PIT* — gaps in PIT's own correctness or scalability that Bradley
closes. This file tracks them so the project knows, at any time, what could (or should) be
contributed back upstream and which gap each one closes.

**Status conventions:** `shipped` = live in Bradley's pipeline; `upstream candidate` = identified but
not yet ready to propose to PIT; `ready to file` = issue/PR draft verified with a filing checklist,
waiting on the maintainer to open it; `upstream proposed` = an issue/PR exists.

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
| **Status** | shipped (P5.5–P5.6 keyer, reuse P6.1–P6.5). Upstream candidate — `docs/agent/PLAN.md` follow-up: mutant-level filtering/prioritisation hooks on the `History` SPI. Use cases and gaps in PIT 1.30.2's SPI: `upstream-history-spi.md`. |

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

### 5. JUnit 3 renamed-`TestSuite` discovery

| | |
|---|---|
| **Base PIT** | `JUnitCustomRunnerTestUnitFinder.isJUnitThreeSuiteMethodNotForOwnClass` compares the runner description's class name to the test class name; a JUnit 3 `suite()` that calls `suite.setName("...")` makes them differ, so the class is dropped (`Found 0 tests`). |
| **Bradley** | no change — relies on stock PIT discovery; the gap surfaced through the Defects4J Math evaluation (`docs/research/d4j-junit3-gap.md`). |
| **Gap closed** | correctness — JUnit 3 `TestCase` classes whose `suite()` renames the suite are discovered (accept the suite when its children belong to the examined class); aggregator suites of other classes stay rejected. |
| **Status** | upstream candidate — same root cause as existing issue https://github.com/hcoles/pitest/issues/863 ("PIT finds only a subset of tests", open; thread names `isJUnitThreeSuiteMethodNotForOwnClass` and `suite.setName`). Draft text, minimal repro and one-method patch in `upstream-junit3-suitemethod.md`; not posted (maintainer, 2026-12-16: research/testing not sufficient to add to the thread). |

## Additive value — Bradley's layer, not base-PIT gaps

These are things Bradley does *better than* PIT's base reporting, but they do not replace or change
base PIT behaviour; they are Bradley's own output. They supplement PIT's class-level reporting rather
than replacing it, so they are not upstream candidates in the same sense as the five above.

### 6. Per-method / per-test / per-mutator aggregation

Base PIT reports mutation score at run/class level. The per-mutant events enable method-level scores
(hot-spot identification), test effectiveness (mutants-killed-per-test), and mutator effectiveness
(which operators survive most). None of these exist in PIT's base reports.

### 7. Significance levels (`@Stake`)

Base PIT has no notion of a test's significance. `@Stake`'s IGNORABLE→CRITICAL levels drive
build-failure and report nuance that base PIT's HTML ("basic, unfiltered, no nuance") lacks.

## Unexploited extension points

PIT's extension surface beyond the four above, and Bradley's status on each; all three rows have
been checked against PIT 1.30.2's actual seam (evidence below each).

| Point | Bradley status | Notes |
|---|---|---|
| RTA precision (reachable test analysis) | blocked from a plugin (no PIT seam) | PIT 1.30.2 has no reachability-analysis phase to tune. Test selection is exact dynamic block coverage (`DefaultTestPrioritiser.pickTests` → `CoverageDatabase.getTestsForBlockLocation`), and the instrumented class set is fixed from `ReportOptions` in `SettingsFactory.createCoverageOptions` / `CoverageOptions.getFilter` with no plugin SPI. `TestPrioritiserFactory` can only re-order/filter the candidate tests already derived from coverage; `CoverageTransformer` runs after test assignment (report-only). Bradley's own RTA is `RtaPolicy`/`ClosureHash` (P6.2), not a PIT extension point. Evidence below. |
| Test prioritisation (fail-fast kill) | blocked from a plugin | PIT's `TestPrioritiser` is called once per mutant while mutations are generated, before any test runs, and gets no results (`MutationSource.createMutations`; `assignTests(MutationDetails)`), so neither within-run killing-test memoisation nor "order tests by last killer" has a plugin seam — verified 1.30.2/1.29.10 (`docs/history/decisions.md` 2026-12-16). Static or prior-run ordering is reachable, but a persisted prior killer only exists for the mutants Bradley's reuse already skips (unchanged key + class fingerprint), so it has no measured benefit; per-mutant result feedback is the upstream candidate. |
| Test-framework plugins (`TestPluginFactory`) | seam verified, C9 not triggered | A custom `TestPluginFactory` owns test discovery (`TestUnitFinder`/`TestSuiteFinder`), environment check and full test execution (`TestUnit.execute(ResultCollector)`), including container/engine lifecycle; PIT loads every `TestPluginFactory` on the client classpath via `META-INF/services` and combines them by `Configuration.priority()` — `--testPlugin` is **defunct** in 1.30.2. It cannot change test selection/order (`testsInOrder` is fixed before execution) or hot-swap. Candidate use is C9's accelerated/container-reusing JUnit 5 runner, bounded by the measured test-execution slice (~20% wall); revisit only on C9's quiet-machine trigger (`docs/research/execution-economy.md`, `docs/agent/DESIGN.md` C9). Also the discovery-time seam for test-side control annotations (`docs/annotations.md` §3). Evidence below. |

## RTA precision — SPI verification (PIT 1.30.2)

**Verdict: blocked from a plugin — PIT has no reachability analysis, so there is nothing to tune.**

- **No reachability phase.** No class, interface or method in the `pitest` / `pitest-entry` 1.30.2
  sources matches "reachability" (grep for `reachab` over all extracted `.java` sources hits one
  javadoc sentence in `ClientClasspathPlugin`). PIT selects tests from measured block coverage, not a static
  call graph, and walks neither project code nor dependencies.
- **Coverage collection is fixed before plugins see it.** `CoverageMinion.main` installs
  `CoverageTransformer` with `CoverageOptions.getFilter()` (`execute/CoverageMinion.java:79`,
  `execute/CoverageOptions.java:48`), built in `SettingsFactory.createCoverageOptions()`
  (`config/SettingsFactory.java:230-234`) solely from `ReportOptions.getTargetClasses()` and
  `getExcludedClasses()` plus hard-coded `commonClasses()` (`org.pitest.*`, `java.*`, …). There is
  no factory or plugin SPI for the instrument filter.
- **Test assignment is a coverage lookup.** `MutationCoverage.buildMutationTests` resolves the
  prioritiser through `TestPrioritiserFactory.makeTestPrioritiser(Properties, CodeSource,
  CoverageDatabase)` (`tooling/MutationCoverage.java:362-363`; `build/TestPrioritiserFactory.java:11`)
  and `MutationSource.createMutations` calls `assignTests(MutationDetails)`
  (`build/MutationSource.java:63,73`). The default `DefaultTestPrioritiser.pickTests`
  (`build/DefaultTestPrioritiser.java:38-42`) is the union of
  `CoverageDatabase.getTestsForBlockLocation(BlockLocation)` over the mutant's blocks, sorted by
  `TestInfoPriorisationComparator`. `CoverageDatabase` exposes only `testCount()`,
  `getTestsForClass`, `getTestsForBlockLocation`, `getCoverageIdForClass` (`CoverageDatabase.java:8-18`).
- **Adjacent seams give no RTA tuning.**
  - `TestPrioritiserFactory`: a plugin can re-order or filter the candidate set (and could build its
    own call graph from `CodeSource` bytes), but the candidates already come from exact dynamic
    coverage — no precision gain and no coverage cost reduction.
  - `CoverageTransformerFactory` (`build/CoverageTransformerFactory.java:6`): `transformCoverage` is
    called after `buildMutationTests` (`tooling/MutationCoverage.java:173` then `184,206`), and the
    code comment marks the transform cosmetic so it "cannot affect results".
  - `History.limitTests(List<MutationDetails>) -> Predicate<ClassName>` (`History.java:14`, called at
    `tooling/MutationCoverage.java:162`): a coarse test-class filter for the coverage run, not
    reachability.
- **Bradley already has an RTA.** `bradley.pit.bytecode.RtaPolicy` + `ClosureHash` (opt-in via
  `rtaSafeTypes` / `rtaClosedWorld`, P6.2, `docs/agent/DESIGN.md` C7) is Bradley's own dependency-closure
  invalidation for history reuse, not a PIT extension point and unrelated to PIT's test selection.

**Evidence.** Sources read from the Gradle cache: `pitest-1.30.2-sources.jar` and
`pitest-entry-1.30.2-sources.jar` (`~/.gradle/caches/modules-2/files-2.1/org.pitest/{pitest,pitest-entry}/1.30.2/`).
Files read: `tooling/MutationCoverage.java`, `build/MutationSource.java`,
`build/DefaultTestPrioritiser.java`, `build/TestPrioritiserFactory.java`,
`build/FilteringPrioritiser.java`, `build/CoverageTransformer*.java`, `coverage/CoverageDatabase.java`,
`coverage/CoverageData.java`, `coverage/LegacyClassCoverage.java`, `coverage/TestInfo.java`,
`coverage/execute/CoverageOptions.java`, `coverage/execute/CoverageMinion.java`,
`config/SettingsFactory.java`, `config/PluginServices.java`, `History.java`, plus a full-tree grep for
`reachab` / dependency / analysis classes. **Not verified:** PIT 1.29.10 for this seam (1.30.2 only);
no runtime probe, since there is no candidate class or method to load — the finding is an absence in
the source; third-party plugins (arcmutate) and future PIT plans were not checked.

## Test-framework plugins (`TestPluginFactory`) — SPI verification (PIT 1.30.2)

**Verdict: reachable seam, not built.** A Bradley-supplied `TestPluginFactory` can replace test
discovery and test execution (including framework container lifecycle) wholesale; it cannot change
test selection/order or hot-swap. There is no `TestFrameworkPlugin` type in 1.30.2 — the factory
returns `org.pitest.testapi.Configuration` (the task body's name predates this check).

**The contract as shipped**

- `org.pitest.testapi.TestPluginFactory extends ClientClasspathPlugin`:
  `Configuration createTestFrameworkConfiguration(TestGroupConfig config, ClassByteArraySource source,
  Collection<String> excludedRunners, Collection<String> includedTestMethods)`, `String name()`, and
  `description()` from `ClientClasspathPlugin`. Javadoc: the plugin sits on the client classpath, so
  its dependencies must be shaded under distinct packages. The `source`/`config`/`excludedRunners`/
  `includedTestMethods` arguments are the only config inputs.
- The returned `Configuration` has four overridable members:
  - `testUnitFinder()` → `TestUnitFinder.findTestUnits(Class<?> clazz, TestUnitExecutionListener
    listener)` returns the `List<TestUnit>` for one class (empty = "not mine"). The listener exists
    for frameworks whose test execution happens during discovery (JUnit 5) and is passed through
    `TestUnitExecutionListener.executionStarted` / `executionFinished`.
  - `testSuiteFinder()` → `TestSuiteFinder` (a `Function<Class<?>, List<Class<?>>>`) expands a class
    to nested/suite classes before the finder runs (`FindTestUnits.findTestUnitsForAllSuppliedClasses`).
  - `verifyEnvironment()` → `Optional<PitHelpError>`; a non-empty result excludes that config when
    another one works.
  - `priority()` (default `Configuration.DEFAULT_PRIORITY = 10`, lower sorts first).
- `TestUnit` is the execution unit: `void execute(ResultCollector rc)` plus `getDescription()`.
  `AbstractTestUnit` supplies the description; a plugin can implement `TestUnit` directly and own
  the entire engine/container lifecycle inside `execute`. `ExecutedInDiscovery` marks units already
  run during discovery so PIT does not re-run them.
- That is the full seam: discovery, test execution, environment check, priority. `TestUnit` is
  executed by `MutationTestWorker` via `MultipleTestGroup` in the pre-computed `testsInOrder` order,
  with early-exit at the first failure (unless `fullMutationMatrix`), and `HotSwap.insertClass` is
  outside it.

**How PIT loads and selects it**

- Registration is plain `ServiceLoader`: `META-INF/services/org.pitest.testapi.TestPluginFactory`.
  The `pitest-1.30.2.jar` service file registers `org.pitest.junit.JUnitTestPlugin`;
  `pitest-junit5-plugin-1.2.3.jar` registers `org.pitest.junit5.JUnit5TestPluginFactory`
  (`jar tf` / extracted service file). `ClientPluginServices.findTestFrameworkPlugins` loads them
  with `ServiceLoader.load(TestPluginFactory.class, loader)` on the minion's context classloader.
- `--testPlugin` does **not** select a plugin: `ConfigOption.TEST_PLUGIN` is annotated
  `"Defunct parameter, to be removed once gradle plugin updated"`, `ReportOptions.testPlugin` is
  only echoed by `toString()`, and no code reads it.
- Selection is by combining all discovered factories: `MinionSettings.getTestFrameworkPlugin` calls
  every `createTestFrameworkConfiguration(...)`, drops `NullConfiguration` results, and wraps the
  rest in `PrioritisingTestConfiguration`. That filters to `verifyEnvironment().isEmpty()`, sorts
  by `priority()` ascending, and for each test class takes the first `TestUnitFinder` (and suite
  finder) that returns non-empty. Built-in `JUnitCompatibleConfiguration` returns
  `DEFAULT_PRIORITY + 1` (11) "to be used after any test plugins added to the classpath";
  `JUnit5Configuration` uses the default 10, so a custom plugin at 10 is ordered by ServiceLoader
  order against it — overriding `priority()` below 10 is the reliable way to win.
- Both minion sides use it: `MutationTestMinion.createTestPlugin` → `findTestsForTestClasses`
  (discovery once per minion, before any mutant runs) and `CoverageMinion.createTestPlugin` →
  `discoverTests` (coverage phase).

**What it can and cannot influence against the measured slice**

- `docs/research/execution-economy.md` (clean-machine re-measure): test execution + JUnit 5 container init =
  200.6 s CPU = 44.6% of per-mutant CPU ≈ 25.1 s wall-equivalent ≈ 23% of the 110.97 s wall (about
  20% in the earlier 127.75 s run). The split between container setup and test bodies was not
  measured. The plugin owns `TestUnit.execute`, so it owns that container setup — stock
  `JUnit5TestUnit.execute` calls `LauncherFactory.create()` fresh for every single test execution
  (per mutant), which is the obvious thing a custom plugin could amortise (keep a launcher/session
  per test class across the minion's mutants, since `TestUnit` instances are discovered once per
  minion and reused for every mutant in the unit).
- It cannot touch hot-swap (`replaced class with mutant`, 249.7 s CPU / 24.4% wall), minion
  startup/scheduling residual (~71 s wall), mutation generation (<1 s), or report generation —
  those are outside `TestUnit.execute`.
- It cannot change which tests PIT runs or their order: `MutationDetails.testsInOrder` is assigned
  by `TestPrioritiser` before execution (`docs/history/decisions.md` 2026-12-16) and `MutationTestWorker`
  consumes it; the plugin only provides a `TestUnit` for each test PIT asks for.
- `@Scenario`/control annotations (`docs/annotations.md` §3) are the other reason for the seam:
  discovery runs with the plugin loaded, though the shipped `@Stake`/`@Domain` read test bytecode at
  report time without it.
- Cost constraint: PIT's changelog marks the 1.0.0 test-plugin contract as a hard ABI break for
  external plugins; pin a tested PIT range and CI on two versions (`docs/agent/DESIGN.md` §10).

**Revisit trigger.** C9's gate: the accelerated/container-reusing runner is revisited only after the
report-render trim and prioritiser work, and only if a quiet-machine profile shows JUnit 5 container
setup is over half of total wall on a real project (`docs/research/execution-economy.md` Recommendation;
`docs/agent/DESIGN.md` C9). The current profile puts the whole test-execution slice at ~20–23% of wall and
does not separate container setup from test bodies, so C9's default ("not worth the maintenance")
still stands — the seam exists and is reachable if that gate fires.

**Evidence.** Sources jar read from the Gradle cache:
`~/.gradle/caches/modules-2/files-2.1/org.pitest/pitest/1.30.2/2a57bcf26876b4b1e9d3b43f8d41c10fe96883b9/pitest-1.30.2-sources.jar`
(files: `org/pitest/testapi/{TestPluginFactory,Configuration,TestUnitFinder,TestSuiteFinder,TestUnit,AbstractTestUnit,TestUnitExecutionListener,ExecutedInDiscovery}.java`,
`org/pitest/testapi/execute/FindTestUnits.java`, `org/pitest/junit/JUnitTestPlugin.java`,
`org/pitest/mutationtest/config/{MinionSettings,PrioritisingTestConfiguration,PrioritisingTestUnitFinder,PrioritisingTestSuiteFinder,ClientPluginServices,PluginServices,ReportOptions,ConfigOption,TestPluginArguments}.java`,
`org/pitest/mutationtest/execute/{MutationTestMinion,MutationTestWorker}.java`,
`org/pitest/coverage/execute/CoverageMinion.java`,
`org/pitest/mutationtest/environment/{EnvironmentResetPlugin,ResetEnvironment}.java`,
`org/pitest/plugin/ClientClasspathPlugin.java`), plus `pitest-1.30.2.jar`'s `META-INF/services/org.pitest.testapi.TestPluginFactory`
and `pitest-junit5-plugin-1.2.3.jar` (`META-INF/services` entry; class bytecode via `javap` on
`JUnit5TestPluginFactory`, `JUnit5Configuration`, `JUnit5TestUnitFinder`, `JUnit5TestUnit`).

Not verified: a runtime probe of a custom `TestPluginFactory` (no code was built — the verdict is
from the sources); the actual share of the 20–23% wall slice attributable to `LauncherFactory.create()`
vs test bodies; the JUnit/TestNG equivalents of `priority()` and `verifyEnvironment()` beyond
`JUnitCompatibleConfiguration`; whether an older supported PIT (1.29.x) has the same
`TestPluginFactory`/`Configuration` shape (only 1.30.2 sources and the 1.2.3 JUnit 5 plugin jar were
read for this card).
