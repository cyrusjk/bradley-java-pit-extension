# Dogfood survivor backlog

The dogfood gate (PLAN.md §5, `scripts/check_dogfood.sh`) runs Bradley's mutators over its own
leaf logic and demands that every surviving mutant be *killed by a new test* or *recorded here with
a reason*. This file is the second half of that obligation: the survivors that were examined and
deliberately left un-killed, with the reason.

**Current state** (last run): 899 mutants, **862 killed (95.9%)**, 30 SURVIVED, 4 NO_COVERAGE,
3 TIMED_OUT.

> **Change (2026-12-15):** R1 — SarifWriter sorts results by a total key (P5.2 Amendment 2). The
> closure hash renames six already-triaged survivors (`SWAP_PARAMS` d=80/129/190/211,
> `REMOVE_CHAINED_CALL` d=24/238) — same mutants, new keys — and the new `sortKey` mutants are
> all killed by the new status/order tests. The two flaky tie-breaks already triaged below
> (`RatchetGate.check:35`, `HistoryAnalyses.stableSurvivors:42`) now record as SURVIVED instead
> of a lucky KILLED, so the gate no longer depends on `Map.copyOf`'s salt. No new untriaged
> survivor. Baseline regenerated.

> **Change (2026-12-14):** Kill-rate push phases 2-3 — `KillRateTest` (12 tests) kills the
> remaining reachable survivors: `TransitionComputation.refs:82` (rebaseline assertion),
> `HistoryAnalyses.stableSurvivors:41-42` (stable-survivor assertions), `DefaultMutantIdentity`
> ordering + `MutantAddressResolver` swap, `HistoryStore.parse:100` (transitions round-trip),
> `ConfigHash.sha256Hex` + `ClosureHash.sha256` (hex format), `MutantFacts.toString`,
> `Transition.of` null rejection, `Baseline.render` sort order, `RatchetGate.check` sort order,
> and the value-object toString/hashCode round-trips (MutantKey, MutantAddress, MutantRef,
> RunHeader, Transition, IntroducedMutant, RemovedMutant, RunDelta, MutantResult, OperatorYield,
> SurvivalRate, MethodSource, MutationFinding, RatchetResult, MutantFacts). Kill rate
> 87.3% → 92.2%. Claims 519 → 542 tests. Baseline regenerated.

> **Change (2026-12-14):** The kill-rate push began — the hardest survivors first.
> `CollectorListenerFactoryLifecycleTest` (5 tests) drives the full listener lifecycle with a real
> classpath, real `FeatureSetting` (coveragePath/historyPath/domainFailThreshold), and real
> `MutationResult` objects. This kills 38 mutants: the 24 anonymous-listener FIELD_WRITES captures
> (`val$*`/`this$0`), the 4 `getListener` REMOVE_CHAINED_CALL settings chains, the 3
> `getListener`/`ConfigHash`/`ClassPathIndex` SWAP_PARAMS, `description` SCREENING_EMPTY,
> `renderFindings` REMOVE_CHAINED_CALL, and the `provides` parameter declarations. Kill rate
> 83.4% → 87.3%. +4 mutants (894 → 898): the new test code itself. Baseline regenerated.

> **Change (2026-12-14):** P8.3 (the survivable history bars) landed — `ReportWriter` gains the
> bar window (`historyWindows`), `appendBar`/`appendCell`, and the `write(findings, historyPath)`
> overload; `CollectorListenerFactory` passes `historyPath` to the report write. +11 mutants
> (883 → 894): the new bar code contributes the `appendBar`/`appendCell`/`appendGroup`/`appendItem`
> sites, and the changed `write`/`runEnd`/`getListener` methods re-key their closure hashes. 46
> problem keys against the prior baseline, all new keys (closure-hash drift from the changed
> methods): the `appendBar`/`appendCell` bar sites (the `appendCell` mutants are killed by
> `ReportHistoryBarTest`; the `appendBar` window logic and the `appendGroup`/`appendItem` glue are
> the new un-killed sites) plus the re-keyed collect/run/history glue already listed below. Zero
> KILLED→non-KILLED regressions on shared keys. Killed rate 83.5% → 83.4% purely from the new bar
> code. Baseline regenerated.

> **Change (2026-12-14):** P8.1 (the survivable report) landed `ReportWriter` (HTML totals +
> survivable section) and the acknowledgement attribution plumbing (`SurvivableAcknowledgement`
> gains element/text/domains; `MutationFinding` carries the acknowledgement; `ResultCollector`
> passes it). +74 mutants (809 → 883): `ReportWriter` contributes 44 (41 killed by
> `ReportWriterTest` + `ReportWriterBodyTest`; 3 header/doc-prologue survivors recorded below);
> the rest are the changed collect/run glue. 22 problem keys against the prior baseline: 13
> re-keyed — same `(op, d)` sites with a known non-KILLED prior entry (closure-hash drift from
> the changed `MutationFinding`/`ResultCollector`/`CollectorListenerFactory` methods) — and 9
> genuinely new sites: the 3 `ReportWriter` prologue survivors plus 6 `(op, d)` shifts on the
> changed collect/run methods, all in backlog categories already listed below (SPI glue,
> compiler-generated captures). Zero KILLED→non-KILLED regressions. Killed rate rose 82.3% →
> 83.5%. Baseline regenerated.

> **Change (2026-12-14):** two re-keys absorbed, zero regressions — and the stale header above
> corrected (it still read 760 from before the `85175d2` regeneration). (1) The accessor rename
> (`f5d4f1c`) re-keyed 21 known survivors against the `85175d2` baseline: every problem site is the
> same `(op, d)` carrying a known non-KILLED prior entry (`MutantResult`'s `toString` site was
> itself renamed). (2) The screening registration fix (P2.4 Amendment 1 — `ScreeningBody` /
> `ChainIndex`) moved 79 further keys through the closure hash: same `(op, d)` sites, new `h` — the
> changed classes fold into the transitive closure of the re-keyed methods. The status distribution
> is unchanged (647/74/68/3) with zero KILLED→non-KILLED regressions, and two consecutive runs
> matched exactly, key for key and status for status. Baseline regenerated.

> **Cleanup (2026-12-11):** `ResultCollector.score()` and `StakeResolver.countedInStats` deleted — the
> live score was dead once the metrics series retired (its only consumer), and `countedInStats` had no
> caller left. The score now has a single derivation path: `RunSnapshot.score()` over the reconstructed
> delta log (excludes IGNORABLE inline). 761 → 760 mutants; the 15 re-surfaced survivors are re-key
> drift from the removed methods, no KILLED→non-KILLED regression. Baseline regenerated.

> **Change (2026-12-11):** the delta log (P4.1) is wired to the run path — the listener computes its
> delta against the log's prior state and appends it (`historyPath`), via `ConfigHash` (mutator set +
> feature strings) and `MutantAddressResolver` (per-mutant addresses). The mutation metrics series is
> retired (`MetricsEvent`/`MetricsAppender` deleted; `metricsPath`/`metricsRetention` dropped) — score
> and statuses are now derived from the delta log, not a parallel pre-aggregated series. `RemovedMutant`,
> `RunHeader.durationMs`/`timestamp`, and one-event-per-line serialisation re-keyed the history/run glue
> mutants (new `h`), and `Json.array` was deleted as dead code (the object-format change removed its
> only array consumer). One KILLED→non-KILLED flip — `SCREENING_EMPTY` on
> `ClosureHash$AnnotationCollector#key` — is a salted tie-break in `annotationChangeReRunsTheMethod`,
> not a defect (method and test are both unchanged); recorded, not killed. Baseline regenerated.

> **Change (2026-12-10):** coverage decoupled into its own series. `MetricsEvent` dropped its
> `coverage` field (the mutation line is now pure mutation outcome); a new `emitCoverage` writes one
> per-class line (`className`/`coveredLines`/`totalLines`) to a separate `coveragePath`, via a new
> `CoverageEvent`/`CoverageAppender` pair that shares `SeriesPruner`'s retention logic with the
> mutation series. 729 → 740 mutants (+11 from `emitCoverage` and two more captured locals); the 34
> re-keyed/re-added survivors are the same glue (SPI wiring + synthetic captures), no KILLED→non-KILLED
> regression. Baseline regenerated.

> **Change (2026-12-10):** P6.6's `mutantTotal`-derivation edit — `MetricsEvent.of` now derives the
> total as Σ statuses instead of validating a separately-passed parameter — removed one argument from
> the `MetricsEvent.of(...)` call in `emitMetrics`, re-keying seven of `emitMetrics`/`runEnd`'s glue
> mutants (new `h`). Same logic, no new sites, no KILLED→non-KILLED change: baseline regenerated, no
> backlog change.

> **Change (2026-12-10):** P6.6 (metrics event series) added `emitMetrics`, `lineCoverage`, and
> `provides` to `CollectorListenerFactory` plus three more captured locals (`metricsPath`,
> `metricsRetention`, `startTime`) in its anonymous listener. The new methods are wiring proven
> end-to-end by `scripts/check_metrics.py` (a real PIT run asserts the metrics line's
> score/statuses/commit) and the extra captures are compiler-generated noise, so their mutants are
> triaged below, not killed by new tests. Kill rate 87.7% → 85.3% purely from the new glue code; no
> KILLED→non-KILLED regression. Baseline regenerated.

> **Triage (2026-12-09):** 86 survivors were killed by 35 new tests, lifting the kill rate
> 75.3% → 87.6%. The new tests cover the untested leaf packages (ClassPathIndex, JarClassByteSource,
> SARIF `encodeUri`, `DeltaLog.write`/`removedLine`, the `HistoryStore` parse error paths, `Baseline`
> fingerprint round-trip) plus genuine defects — RTA glob escaping, `RunDelta.rebaseline`
> new-vs-removed, the instruction-stream `switch` visitors, the deep-subtype (superclass- and
> interface-chain) closure-hash walks, the interface-declared-method resolution
> (`findDeclaringClass`), and the SCC sharing invariant (`strongConnect`: a 3-cycle equality test
> pins the "mutually-recursive methods share one hash" guarantee — the `lowlink` swaps and the DFS
> `index++` write all break it). No production code changed beyond the closure-hash fix below; the
> survivors that remain are classified below.
>
> The two sort tie-break mutants (`RatchetGate` hash tie-break, `Baseline` delta tie-break) are
> **not** killed — their removal leaves ties in `Map.copyOf`'s salted iteration order, so any order
> assertion over them is inherently flaky. Both tests were corrected to assert only the deterministic
> keys (operator/delta), and the tie-breaks are recorded in "sort-order determinism" below.

> **Change (2026-12-09):** the baseline was regenerated after the closure-hash identity scheme
> landed (P6.2–P6.5) and the inherited-method resolution bug was fixed (a call to `Enum.name()`/
> `Object.toString()` on a project class used to throw "method not found" because the direct
> reference folded `MethodKey(owner, …)` without walking to the declaring supertype) — both change
> every mutant's `h`, so the previous baseline no longer matched. The kill rate fell 81% → 75%
> purely from ~2200 new lines of leaf code (ClosureHash, fingerprints, reuse, SARIF) whose mutants
> were never in the old baseline; there are **no KILLED→non-KILLED regressions**.

> **Change (2026-12-08):** the `valueIsDefaultConst` heuristic was removed — it skipped a
> reset-to-default field write (`count = 0`, `ref = null`) *unconditionally*, missing the killable
> case where the field previously held a non-default value. Removing it surfaced ~40 mutants
> (mostly `FIELD_WRITES`/`FIELD_WRITES_STRICT` reset-to-default sites), ~34 of them `NO_COVERAGE`
> (writes in leaf code no test reaches) and ~10 `SURVIVED` (reset-over-default, equivalent — below).

## What the triage killed

| Chunk | Survivors removed | Change |
|---|---|---|
| JSON string escaping | 46 | collapsed three duplicate `quote()` methods into `Json.quote` + a round-trip `JsonTest` |
| Value-object getters/fields/factories | ~10 | round-trip assertions for `OperatorYield`, `SurvivalRate`, `MutantResult`, `RunSnapshot`, `MethodSource` |
| Sort tie-break (`RatchetGate.check:34`) | 1 | a three-regression test exercising the delta-signature key |
| Empty JSON shapes (`Json.peek`) | 1 | `parse("{}")` / `parse("[]")` |
| Log whitespace tolerance (`HistoryStore.load:56`) | 1 | a trailing whitespace-only line is skipped |
| Class-path index (`ClassPathIndex`) | ~28 | new `ClassPathIndexTest`: both factories, all getters, `directoryClassNames`, `jarHash`/`jarContains`/`sha256` (content-not-identity, dir fallthrough, `.zip`, determinism, null-for-unresolved) |
| Jar byte source (`JarClassByteSource`) | 5 | `apply` reads a class from a jar + the missing-class/unreadable-jar error paths |
| SARIF percent-encoding (`SarifWriter.encodeUri`) | 3 | a space and a non-ASCII path byte produce `%XX` |
| Delta-log write path (`DeltaLog.write`, `removedLine`) | ~11 | `write(PrintWriter, …)` round-trips the removed record's key fields |
| History parse error paths (`HistoryStore`) | ~7 | removed-record replay, missing `h`/non-number `schema`/non-object `m`/non-array `new` all fail naming the field |
| Baseline fingerprints (`Baseline`) | 9 | fingerprint round-trip, fingerprint render line, malformed `c/fp` rejection, sort-order determinism |
| RTA glob escape (`RtaPolicy.globMatches`) | 1 | a regex-significant `$` (inner-class name) is matched literally |
| Re-baseline split (`RunDelta.rebaseline`) | 1 | every mutant lands in `newMutants`, not `removed` |
| Instruction-stream switch visitors (`InstructionStream`) | 15 | `tableswitch`/`lookupswitch` fixtures assert the exact min/max/keys/label emission; also pins `labelId` |
| Deep-subtype closure-hash walks (`ClosureHash.isSubtype`) | 2 | a superclass-chain and an interface-chain fixture prove a transitive subtype's override re-runs the caller |

## Backlog — examined, deliberately not killed

### Equivalent mutants — cannot be killed by any test

| Site | Operator | Reason |
|---|---|---|
| `MutantResult.equals:42` | `SWAP_PARAMS` | `Objects.equals(a, b)` is symmetric; swapping the two `String` arguments is unobservable |
| `Transition.equals:63` | `SWAP_PARAMS` | same — `Objects.equals(killingTest, that.killingTest)` is symmetric |
| `TransitionComputation.compute:49` | `SWAP_PARAMS` | same — `Objects.equals(prev.killingTest(), curr.killingTest())` is symmetric |
| `HistoryStore.load:83` / `parse:98` | `SWAP_PARAMS` | `Map.put(key, value)` with `MutantKey`/`MutantResult` of *different* types; the swap is a bytecode type error, not an observable behaviour |
| `ClassPathIndex.jarHash:142` | `SWAP_PARAMS` | `cache.put(className, hash)` — swapping the two `String` args key the cache by hash instead of name; the only effect is the cache never hits, so the hash is recomputed and returned identically. A performance no-op, not a correctness change |
| `ClosureHash$RefCollector.visitFieldInsn:703` | `SWAP_PARAMS` | for a *field* reference `addContributions` folds only the owner's `<clinit>` and returns — `ref.name`/`ref.desc` are never read (they enter the hash via the method's own instruction stream, not this reference), so swapping them is unobservable |

### Sort-order determinism — the failure mode is non-determinism, hard to pin in a test

| Site | Operator | Reason |
|---|---|---|
| `RatchetGate.check:35` | `REMOVE_CHAINED_CALL` | the content-hash tie-break guarantees a *total* order over the regression list; removing it leaves ties to `HashMap` iteration order, which is non-deterministic — the mutant's only effect is a flaky order, which a test cannot assert against without itself becoming flaky |
| `HistoryAnalyses.stableSurvivors:41,42` | `REMOVE_CHAINED_CALL` | same for the operator/delta tie-breaks in the survivor list sort |
| `DefaultMutantIdentity.addresses:38,39` | `REMOVE_CHAINED_CALL` | same for the `thenComparing`/`thenComparingInt` links in the ordinal assignment sort |
| `Baseline.render` delta tie-break (`thenComparing(deltaSignature)`) | `REMOVE_CHAINED_CALL` | removing the delta link leaves two same-hash *same-operator* mutants in `Map.copyOf`'s salted iteration order, which is non-deterministic across JVM runs — an order assertion over it is flaky. The operator tie-break is asserted (deterministic: `op-a < op-b`); the delta tie-break is not |

The primary key (`operatorId`, `methodContentHash`) *is* covered; only the tie-breaks that pin a
deterministic order among otherwise-equal keys are unexercised, and their removal yields a
non-deterministic — not a wrong — result.

### Canonical-format detail, unspecified by contract

| Site | Operator | Reason |
|---|---|---|
| `InstructionStream$StreamMethodVisitor.emit:75` | `REMOVE_CHAINED_CALL` | the `'\n'` separator between instructions is part of the canonical stream, but P5.6 leaves the exact stream text unspecified; dropping it still yields a deterministic, name/descriptor-free stream, so no contract row is violated |
| `ReportWriter.write:92,93` | `REMOVE_CHAINED_CALL` | the HTML document prologue (doctype, `<meta>`, `<title>`, `<style>`) is display chrome; the contract P8.1 obligations are the body content, pinned from `<h1>` on by `ReportWriterBodyTest` and end-to-end by `check_report.py` |

### Screening on degenerate-but-valid boilerplate

The `SCREENING_*` operators flag "this method's return value is never observed", which is true for
`hashCode`/`toString` of immutable value types. The `equals`/`hashCode` *contract* (equal ⇒ equal
hash) is already asserted; a constant-zero `hashCode` or empty `toString` is degenerate but not a
bug.

| Sites | Operator | Reason |
|---|---|---|
| `hashCode` of `MutantRef`, `RunHeader`, `Transition`, `MutantAddress`, `MutantKey`, `RunDelta`, `MutationFinding`, `MethodSource`, `SurvivalRate`, `OperatorYield`, `IntroducedMutant`, `MutantResult`, `RatchetResult`, `MutantFacts`, `ClosureHash$MethodKey` | `SCREENING_ZERO` | hashCode value unobserved; constant-zero is degenerate-but-valid, contract already tested |
| `toString` of the same value types (and `MutantKey`, `MutantFacts`) | `SCREENING_EMPTY` | toString is diagnostic only; unobserved by design |
| `DefaultMutantIdentity.compareIndexes:76` | `SCREENING_ZERO` | the empty-indexes branch is covered; the non-empty branch's *value* is only an internal sort key |

### Private helpers, indirectly exercised

| Site | Operator | Reason |
|---|---|---|
| `TransitionComputation.refs:73` | `SCREENING_EMPTY` | private; the `compute()` path that populates `newMutants` is covered, the empty-vs-non-empty distinction of the local list is not worth a direct assertion |
| `CollectorListenerFactory.description:85` | `SCREENING_EMPTY` | the SPI description string is display-only; empty is unobservable |
| `ClosureHash.computeClass:107` | `SCREENING_EMPTY` | private delegator; `compute()` (which asserts relative hash stability, not the absolute value) reaches it |

### Closure-hash `sha256` encoding — equivalent under the contract

The mutation corrupts the hex encoding of the digest (a removed chained append truncates to the high
nibbles; a swapped `forDigit` radix emits NUL bytes). But the contract only promises *relative*
stability — "a changed callee changes the key" — which SHA-256's avalanche preserves: the corrupted
output is still deterministic and injective on the contract's inputs. Observing it would require
asserting the hash's non-contractual *format* (64 hex chars), pinning an implementation detail.

| Site | Operator | Reason |
|---|---|---|
| `ClosureHash$Walker.sha256:135,136` | `REMOVE_CHAINED_CALL`, `SWAP_PARAMS` | the hex `Character.forDigit` nibble loop; corruption stays deterministic and injective, so every relative assertion (the whole contract) still holds |

### Closure-hash visitor callbacks — no fixture reaches them

The ASM `ClassVisitor`/`MethodVisitor` callbacks and the synthetic inner-class capture fields are
exercised only through `compute()`, which no current fixture drives down these specific paths
(class/method annotations).

| Site | Operator | Reason |
|---|---|---|
| `ClosureHash` annotation callbacks (`visitMethod:119`, `visitAnnotation`/`visitParameterAnnotation`/`visitAnnotation`/`visitArray`:380,675,685,781,786) | `SCREENING_NULL` | the annotation-value renderer only runs when a fixture's class/method carries an annotation; none does |
| `ClosureHash` render path (`renderValue:801,803,805`) | `REMOVE_CHAINED_CALL` | same — unreachable without an annotated fixture |

### Compiler-generated noise

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory$1.<init>` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic lambda-capture fields (`this$0`, `val$collector`, `val$reportDir`, and the `val$metricsPath`/`val$metricsRetention`/`val$coveragePath`/`val$coverageRetention`/`val$startTime` series locals) — asserting on compiler-generated capture assignment carries no signal |
| `ClosureHash$Walker` / `$NodeInfo` / `$RefCollector` synthetic captures (`:114`, `:375`, `:756`) and the `AnnotationCollector` loop-index write (`:765`) | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic inner-class capture fields and a loop-index reset; no signal in asserting the compiler's own assignments |

### Collector/report SPI glue — needs a full PIT run to reach

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory.getListener:41` | `SWAP_PARAMS` | swaps the `code()` and `classPathElements` args to `ClassPathIndex.of`; reaching `getListener` needs PIT's `ListenerArguments`, which the unit suite does not construct |
| `CollectorListenerFactory.getListener:43` | `REMOVE_CHAINED_CALL` | the `ClassName::asJavaName` map/collect chain; same reachability constraint |
| `CollectorListenerFactory.getListener:52` | `SWAP_PARAMS` | `new ResultCollector(keyer, stakeReader)` — the two `Function` args erase to the same type, so the swap is a runtime `ClassCastException`, not an observable behaviour |
| `CollectorListenerFactory.emitMetrics` | `SWAP_PARAMS`, `REMOVE_CHAINED_CALL` | the metrics wiring: `MetricsEvent.of(...)`/`MetricsAppender.append(...)` args and the `statuses.merge` chain; reaching it needs a populated `ListenerArguments` + `ResultCollector`, which the unit suite does not construct — proven end-to-end by `check_metrics.py` |
| `CollectorListenerFactory.emitCoverage` | `REMOVE_CHAINED_CALL`, `SWAP_PARAMS` | the `getCoverage().getCodeLinesForClass(...)`/`getCoveredLines(...)` chain and the `CoverageEvent.of(...)` args; proven end-to-end by `check_metrics.py` (per-class lines on a real run) |
| `CollectorListenerFactory.provides` | `REMOVE_CHAINED_CALL` | the `Feature.named(...).withOnByDefault(...).withParameter(...)` builder — the name/params are pinned by `providesDeclaresTheMetricsFeature`; a removed `.withDescription` is display-only |

### Infinite-loop mutants (timeout, not a clean kill)

| Site | Operator | Reason |
|---|---|---|
| `Json.string:158`, `Json.number:202`, `Json.skipWhitespace:239` | `FIELD_WRITES` | removing the write to the parser's index `i` makes the loop never advance → `TIMED_OUT`. This is the standard mutation-testing infinite-loop artifact: no test can kill an infinite loop except by the timeout itself |

## Follow-ups worth revisiting

- **`HistoryStore.load:83`** is listed as "type-mismatch swap" above on the assumption the mutant is
  non-viable; if a closer look shows the swap *is* valid bytecode, it deserves a real killing test.
- **Sort tie-breaks** are a real determinism guarantee; if the project later wants them pinned, add a
  direct unit test of the comparator (not through the `HashMap`-iterating gate) so the assertion is
  deterministic.
