# Code review findings — 2026-12-10

Baseline: `ee99a44`. Full-tree adversarial review (5 parallel reviewers) followed by the author's
own line-level verification of the high-severity claims. Findings below are confirmed against the
code; severity reproduced only where noted.

Each fix follows the pipeline: specify the correct state (contract obligation) → write the RED test
→ fix → green. Severity is the fix order.

## P1 — soundness / crash

### 1. ClosureHash misses project subtypes of dependency-declared owners
**Path:** `bytecode/ClosureHash.java:232, 348`
`projectTargets(ref)` returns empty when `!isProject(ref.owner)`, and `addContributions` then only
folds the dependency jar. A project class implementing a *library* interface (e.g. a Guava
`Function`) or extending a library base, whose override changes, leaves callers' closure hashes
unchanged → the caller's mutant reuses a stale verdict.
**Correct state:** a virtual/interface call whose declared owner is a dependency class still
enumerates *project* subtypes of that owner (CHA), so a project override change invalidates callers.
**Contract:** P6.2 Invariant 1 (fold every subtype). Add an obligation row.

### 2. InstructionStream omits the exception table
**Path:** `bytecode/InstructionStream.java` (no `visitTryCatchBlock`)
`catch (IOException)` → `catch (Exception)` emits byte-identical opcode/operand streams; only the
exception-table `type` differs. The stream (and thus closure hash / mutant key) is unchanged, so a
catch-type change reuses a stale verdict.
**Correct state:** the exception table (handler ranges + catch types) is part of the canonical
stream, so a catch-type or try-range change re-keys.
**Contract:** P6.2 Invariant 1. Add an obligation row.

### 3. Chained-call matcher over-matches `Stream.map`/`flatMap`/etc.
**Path:** `chain/ChainedCallMutatorFactory.java:61-63`
`returnsOwner` compares the *erased* return type to the owner, so `Stream.map` (returns `Stream<R>`)
matches as returning `Stream`. This is the type-correctness case P2.1/P2.3 name as excluded, and it
duplicates mutants the dedicated stream/reactive operators already emit.
**Correct state:** a call whose return type differs from its owner at the generic level (type
parameter) is not a self-typed chained stage; `Stream.map` is not matched by `REMOVE_CHAINED_CALL`.
**Contract:** P2.3 O4, P2.1. Pin with a test.

### 4. StakeResolver crashes on overloaded test methods
**Path:** `stake/StakeResolver.java:57-78`
`visitMethod` matches by name only and throws `IllegalArgumentException` on >1 match. A legitimate
overloaded test method aborts the whole report — not the "unreadable class" degradation P7.1 allows.
**Correct state:** resolve by name + descriptor; an overloaded name resolves to the matching
descriptor, and only an *ambiguous* (indistinguishable) match degrades.
**Contract:** P7.1 O9. Add/clarify obligation.

## P2 — contract / semantic

### 5. `@Stake(mutators=...)` never applies
**Path:** `stake/StakeResolver.java:93`
`resolve` matches `stake.mutators().contains(operator)` against the fully-qualified id
(`bradley.SWAP_PARAMS`); the contract and its own unit test use bare `SWAP_PARAMS`. The scope
silently never applies.
**Correct state:** a mutators scope matches the operator's simple name (or its full id), so
`@Stake(mutators={"SWAP_PARAMS"})` applies to `bradley.SWAP_PARAMS`.
**Contract:** P7.1 O5. Pin with a test using the real qualified id.

### 6. emitCoverage emits uncovered classes
**Path:** `run/CollectorListenerFactory.java:147-154`
Skips only when code-lines is `null`, never when covered-lines is empty — a class with
`coveredLines=0` still emits a line, contradicting "one line per *covered* class".
**Correct state:** a class with no covered lines emits no line.
**Contract:** P6.6 O8. Pin with a test (uncovered class → no line).

### 7. SeriesPruner crashes on a malformed pre-existing line
**Path:** `metrics/SeriesPruner.java:50-54`
`pruneDays` does an uncaught `Json.parse` + unchecked cast + `Instant.parse`; append runs before
prune, so one corrupted line wedges the series.
**Correct state:** a line that cannot be parsed during day-prune is removed (treated as expired),
never crashes the run.
**Contract:** P6.6 Failure behaviour ("never a crash"). Add an obligation row.

### 8. javax.* reference crashes instead of re-running
**Path:** `bytecode/ClosureHash.java:586-593, 511-517`
`isJdk` deliberately excludes `javax.*`, and the comment promises "fail to resolve and re-run rather
than silently reuse", but `addDependencyJar` throws `IllegalStateException` — a crash, not a re-run.
**Correct state:** an unresolvable dependency reference degrades to re-run, never crashes.
**Contract:** P6.2 Failure behaviour. Fix the throw to a re-run signal.

## P3 — minor / robustness (fix opportunistically after P1/P2)

- `SeriesPruner.applyRetention` over-range digit string (`"9999999999"`) → `NumberFormatException`,
  violating "never a crash".
- `SeriesPruner.rewrite` is non-atomic (truncate-then-write) — a data-loss window on the artifact.
- `MetricsEvent.mutantTotal` sums into `int` (overflow >2.1B).
- `Json.parse` reads int but `durationMs` is written long (int/long asymmetry).
- `coverageRetention` prunes per-line not per-run (inconsistent unit vs the mutation series).
- `StakeResolver.resolve` strict `>` means tied-max `text()` is discovery-order dependent.
- `Baseline.parse` silently drops unknown shapes (vs `HistoryStore.parse` throwing).
- `RunSnapshot.score` ignores IGNORABLE (stake not persisted into history).
- `Json.quote` does not escape unpaired surrogates / C1 controls.
- `check_sarif.py` caches the SARIF schema forever.
- `check_spec.py` block-comment / javadoc `@Test` false positives.

## Discarded (not a defect)

- `deltaSignature` is positional instruction index, not semantic delta — an acknowledged, deferred
  shortcut (P5.6 non-goals), not a bug.
- `CommitDetector` resolving git HEAD against JVM CWD, not the project dir — false positive: for a
  build-tool run (Gradle/Maven) the JVM CWD *is* the project root, and `git rev-parse HEAD` already
  resolves the repo from any subdirectory. Anchoring at the report dir instead is actively wrong (the
  corpus harness scopes it under `/tmp`).
