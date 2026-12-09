# Dogfood survivor backlog

The dogfood gate (PLAN.md §5, `scripts/check_dogfood.sh`) runs Bradley's mutators over its own
leaf logic and demands that every surviving mutant be *killed by a new test* or *recorded here with
a reason*. This file is the second half of that obligation: the survivors that were examined and
deliberately left un-killed, with the reason.

**Current state** (last run): 696 mutants, **524 killed (75.3%)**, 56 SURVIVED, 113 NO_COVERAGE,
3 TIMED_OUT. Test strength 90%.

> **Change (2026-12-09):** the baseline was regenerated after the closure-hash identity scheme
> landed (P6.2–P6.5) and the inherited-method resolution bug was fixed — both change every mutant's
> `h`, so the previous baseline (473 mutants, last cut at `cb6b87e`) no longer matched. The kill
> rate fell 81% → 75% purely from ~2200 new lines of leaf code (ClosureHash, fingerprints, reuse,
> SARIF) whose mutants were never in the old baseline; there are **no KILLED→non-KILLED regressions**.
> The 171 new survivors (113 NO_COVERAGE, 56 SURVIVED, 3 TIMED_OUT) are untriaged — see below.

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

## Backlog — examined, deliberately not killed

### Equivalent mutants — cannot be killed by any test

| Site | Operator | Reason |
|---|---|---|
| `MutantResult.equals:42` | `SWAP_PARAMS` | `Objects.equals(a, b)` is symmetric; swapping the two `String` arguments is unobservable |
| `Transition.equals:63` | `SWAP_PARAMS` | same — `Objects.equals(killingTest, that.killingTest)` is symmetric |
| `TransitionComputation.compute:49` | `SWAP_PARAMS` | same — `Objects.equals(prev.killingTest(), curr.killingTest())` is symmetric |
| `HistoryStore.load:83` | `SWAP_PARAMS` | `Map.put(key, value)` with `MutantKey`/`MutantRef` of *different* types; the swap is a bytecode type error, not an observable behaviour |

### Sort-order determinism — the failure mode is non-determinism, hard to pin in a test

| Site | Operator | Reason |
|---|---|---|
| `RatchetGate.check:35` | `REMOVE_CHAINED_CALL` | the content-hash tie-break guarantees a *total* order over the regression list; removing it leaves ties to `HashMap` iteration order, which is non-deterministic — the mutant's only effect is a flaky order, which a test cannot assert against without itself becoming flaky |
| `HistoryAnalyses.stableSurvivors:41,42` | `REMOVE_CHAINED_CALL` | same for the operator/delta tie-breaks in the survivor list sort |
| `DefaultMutantIdentity.addresses:37,38` | `REMOVE_CHAINED_CALL` | same for the `thenComparing`/`thenComparingInt` links in the ordinal assignment sort |

The primary key (`operatorId`, `methodContentHash`) *is* covered; only the tie-breaks that pin a
deterministic order among otherwise-equal keys are unexercised, and their removal yields a
non-deterministic — not a wrong — result.

### Canonical-format detail, unspecified by contract

| Site | Operator | Reason |
|---|---|---|
| `InstructionStream$StreamMethodVisitor.emit:63` | `REMOVE_CHAINED_CALL` | the `'\n'` separator between instructions is part of the canonical stream, but P5.6 leaves the exact stream text unspecified; dropping it still yields a deterministic, name/descriptor-free stream, so no contract row is violated |

### Screening on degenerate-but-valid boilerplate

The `SCREENING_*` operators flag "this method's return value is never observed", which is true for
`hashCode`/`toString` of immutable value types. The `equals`/`hashCode` *contract* (equal ⇒ equal
hash) is already asserted; a constant-zero `hashCode` or empty `toString` is degenerate but not a
bug.

| Sites | Operator | Reason |
|---|---|---|
| `MutantRef.hashCode`, `RunHeader.hashCode`, `Transition.hashCode`, `MutantAddress.hashCode`, `MutantKey.hashCode` | `SCREENING_ZERO` | hashCode value unobserved; constant-zero is degenerate-but-valid, contract already tested |
| `MutantKey.toString`, `MutantFacts.toString` | `SCREENING_EMPTY` | toString is diagnostic only; unobserved by design |
| `DefaultMutantIdentity.compareIndexes` | `SCREENING_ZERO` | the empty-indexes branch is covered; the non-empty branch's *value* is only an internal sort key |

### Private helpers, indirectly exercised

| Site | Operator | Reason |
|---|---|---|
| `TransitionComputation.refs:67` | `SCREENING_EMPTY` | private; the `compute()` path that populates `newMutants` is covered, the empty-vs-non-empty distinction of the local list is not worth a direct assertion |
| `CollectorListenerFactory.classBytes:77` | `SCREENING_NULL` | private; returning null would be caught by the `create()` SPI path, but the null is never a reachable production value |

### Compiler-generated noise

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory$1.<init>:39` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic lambda-capture fields (`this$0`, `val$collector`, `val$reportDir`) — asserting on compiler-generated capture assignment carries no signal |

### Infinite-loop mutants (timeout, not a clean kill)

| Site | Operator | Reason |
|---|---|---|
| `Json.number:198`, `Json.skipWhitespace:230`, `Json.string:157` | `FIELD_WRITES` | removing the write to the parser's index `i` makes the loop never advance → `TIMED_OUT`. This is the standard mutation-testing infinite-loop artifact: no test can kill an infinite loop except by the timeout itself |

## Follow-ups worth revisiting

- **`HistoryStore.load:83`** is listed as "type-mismatch swap" above on the assumption the mutant is
  non-viable; if a closer look shows the swap *is* valid bytecode, it deserves a real killing test.
- **Sort tie-breaks** are a real determinism guarantee; if the project later wants them pinned, add a
  direct unit test of the comparator (not through the `HashMap`-iterating gate) so the assertion is
  deterministic.
