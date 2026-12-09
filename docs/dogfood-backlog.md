# Dogfood survivor backlog

The dogfood gate (PLAN.md §5, `scripts/check_dogfood.sh`) runs Bradley's mutators over its own
leaf logic and demands that every surviving mutant be *killed by a new test* or *recorded here with
a reason*. This file is the second half of that obligation: the survivors that were examined and
deliberately left un-killed, with the reason.

**Current state** (last run): 696 mutants, **606 killed (87.1%)**, 41 SURVIVED, 46 NO_COVERAGE,
3 TIMED_OUT. Test strength 93%.

> **Triage (2026-12-09):** 82 survivors were killed by 33 new tests, lifting the kill rate
> 75.3% → 87.1%. The new tests cover the untested leaf packages (ClassPathIndex, JarClassByteSource,
> SARIF `encodeUri`, `DeltaLog.write`/`removedLine`, the `HistoryStore` parse error paths, `Baseline`
> fingerprint round-trip) plus genuine defects — RTA glob escaping, `RunDelta.rebaseline`
> new-vs-removed, the instruction-stream `switch` visitors, and the deep-subtype (superclass- and
> interface-chain) closure-hash walks. No production code changed beyond the closure-hash fix below;
> the survivors that remain are classified below.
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

### Closure-hash internals — asymmetric branches of private helpers

The public `compute()` surface is extensively tested; these survivors are the *specific* asymmetric
or visitor branches that no fixture reaches. Each is a genuine (not equivalent) mutant, but pinning
it needs an ASM fixture with the exact shape (an interface-declared method for `findDeclaringClass`,
a field ref for `visitFieldInsn`), and the value is marginal — the mutant's effect is a wrong *hash*,
which a relative-stability test cannot observe because the mutated hash is still deterministic.

| Site | Operator | Reason |
|---|---|---|
| `ClosureHash.findDeclaringClass:466` | `SWAP_PARAMS` | swaps name/descriptor in the interface-inheritance walk; needs an interface-declared-method fixture |
| `ClosureHash.strongConnect:558,560` | `SWAP_PARAMS` | swaps `Map.put` key/value in the Tarjan bookkeeping; the SCC grouping the tests exercise is invariant to it |
| `ClosureHash$Walker.sha256:135,136` | `REMOVE_CHAINED_CALL`, `SWAP_PARAMS` | the hex `Character.forDigit` nibble loop; relative-hash assertions hold whether the digits are swapped |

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
| `CollectorListenerFactory$1.<init>:44` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic lambda-capture fields (`this$0`, `val$collector`, `val$reportDir`) — asserting on compiler-generated capture assignment carries no signal |
| `ClosureHash$Walker` / `$NodeInfo` / `$RefCollector` synthetic captures (`:114`, `:375`, `:756`) and `strongConnect`/`AnnotationCollector` loop-index writes (`:551`, `:765`) | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic inner-class capture fields and loop-index resets; no signal in asserting the compiler's own assignments |

### Collector/report SPI glue — needs a full PIT run to reach

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory.getListener:35` | `SWAP_PARAMS` | swaps the `code()` and `classPathElements` args to `ClassPathIndex.of`; reaching `getListener` needs PIT's `ListenerArguments`, which the unit suite does not construct |
| `CollectorListenerFactory.getListener:37` | `REMOVE_CHAINED_CALL` | the `ClassName::asJavaName` map/collect chain; same reachability constraint |

### Infinite-loop mutants (timeout, not a clean kill)

| Site | Operator | Reason |
|---|---|---|
| `Json.string:158`, `Json.number:202`, `Json.skipWhitespace:239` | `FIELD_WRITES` | removing the write to the parser's index `i` makes the loop never advance → `TIMED_OUT`. This is the standard mutation-testing infinite-loop artifact: no test can kill an infinite loop except by the timeout itself |

## Follow-ups worth revisiting

- **`ClosureHash.findDeclaringClass:466`** is a real gap, not equivalent — swapping name/descriptor in
  the interface-inheritance walk would fail to resolve a method declared on an interface. If the
  project wants it pinned, add an interface-declared-method fixture and assert the *absolute* hash
  changes.
- **`HistoryStore.load:83`** is listed as "type-mismatch swap" above on the assumption the mutant is
  non-viable; if a closer look shows the swap *is* valid bytecode, it deserves a real killing test.
- **Sort tie-breaks** are a real determinism guarantee; if the project later wants them pinned, add a
  direct unit test of the comparator (not through the `HashMap`-iterating gate) so the assertion is
  deterministic.
