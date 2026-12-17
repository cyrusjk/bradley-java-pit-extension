# How a run tests mutations

Bradley plugs into PIT for the mutation engine. This page explains what the engine does while a run
is in progress, because the numbers in the report — and their meaning — depend on it. The report
statuses themselves are described in [Interpreting the report](interpreting-the-report.md).

## The question each mutant answers

A mutation test is a controlled experiment: change the code in exactly one way, run the tests, and
see whether any test fails.

- A **mutator** (mutation operator) is a rule — e.g. `SWAP_PARAMS` swaps two arguments,
  `SCREENING_NULL` returns `null` early, `CHARSET_ENCODING` changes an encoding.
- A **mutant** is one mutator applied at one **site** (class, method, bytecode instruction).
  Applying `SWAP_PARAMS` at 300 sites produces 300 mutants, each with its own identity and its own
  verdict.
- A mutant is **KILLED** if a test fails while it is applied, **SURVIVED** if every test still
  passes, and **NO_COVERAGE** if no test executes the mutated line at all.

Because only one mutation is present at a time, the outcome can be attributed to it without
ambiguity: the verdict belongs to that mutation, the failing test belongs to that kill, and the
location is the exact site in your source.

## Two phases

### 1. The coverage pass — the suite runs once, unmutated

Before any mutation is applied, PIT runs the scoped test suite against the unmutated code. This is
a gate: if the suite fails without any mutation, the run stops ("tests did not pass without
mutation") rather than measuring a broken baseline.

While that single pass runs, PIT records **which tests cover which lines**. That coverage map —
not the whole suite — is what makes the mutation phase affordable: a mutation can only affect a
test that actually executes the mutated code.

### 2. The mutation phase — one mutant at a time

PIT generates the mutant list for the selected target classes (every selected mutator at every
applicable site). Then each mutant is evaluated independently:

1. The mutation is applied to the bytecode of that one class in the test JVM. The rest of the
   code is untouched.
2. PIT runs **only the covering tests** — the tests that the coverage pass saw executing the
   mutated line. Coverage is line/block-level, so the set can include a test that touches the line
   without reaching the mutated instruction; such a test simply passes.
3. The covering tests run until one fails. On the first failure the mutant is **KILLED**,
   `killingTest` records the failing test, and the remaining covering tests are skipped for that
   mutant (PIT's `--fullMutationMatrix` option runs them all and reports every killer).
4. If every covering test passes, the mutant is **SURVIVED**, and `numberOfTestsRun` is the size
   of the covering set.
5. If no test covers the line, the mutant is **NO_COVERAGE** and no tests are run. A mutant that
   hangs, crashes the test JVM or exhausts memory is recorded `TIMED_OUT`, `RUN_ERROR` or
   `MEMORY_ERROR`, not as a kill.
6. The mutation is discarded; the next mutant starts from clean bytecode.

Mutations are never accumulated. A killed mutant cannot hide the next one, and a failure is
caused by exactly one change.

## What each mutant record contains

Every evaluated mutant produces one record. Its fields give the three attributions the report
relies on:

| Field(s) | Meaning | Attribution |
|---|---|---|
| `mutatedClass`, `mutatedMethod`, `methodDescription`, `lineNumber`, `mutator`, `indexes`/`blocks`, `description` | the exact mutation site and change (the index/block pair disambiguates several mutants on one line) | **to the mutation site** — source links, novelty comparisons, stable identity |
| `status` | KILLED, SURVIVED, NO_COVERAGE, TIMED_OUT, MEMORY_ERROR, … | **to the mutation** — verdicts, per-mutator and per-class totals, the survivor list |
| `killingTest` (KILLED), `numberOfTestsRun` | which test noticed it, and how many tests ran first | **to the test** — per-test detection, the test side of the report |

Note that the numbers are per mutant, not per test: a mutant can have many covering tests, and a
test can cover many mutated sites. `numberOfTestsRun` is the number of covering tests that ran
until the kill (or all of them, for a survivor), not the size of the whole suite.

## Why not apply all mutations at once?

Applying every mutation in one pass and then correlating failing tests with coverage looks cheaper,
but it does not produce per-mutant results:

- **A failing test implicates many mutants.** A test executes many lines, and on a real project
  its coverage can span dozens or hundreds of mutated sites. One failure says "at least one of
  these mutation sites broke this test", not which one — so no survivor list and no verdict per
  mutator can be derived.
- **Mutations interact.** One mutation can make another unobservable (for example an early
  `return null` hides a later change in the same method), so a pooled result is not the union of
  the individual verdicts.
- **Crash or hang takes the pool down.** One mutant that loops or segfaults (common when mutating
  code that touches `Unsafe` or native memory) loses every other result sharing that run.
- **Passing proves little.** A test that passes in a pooled run only says it was not disturbed by
  any of the mutations it covered — not that any particular mutant survived (another test may
  cover and kill it).
- **Isolating afterwards costs the same.** Recovering per-mutant attribution from pooled
  outcomes requires repeated subset runs (group testing / binary search). When most mutants are
  killed — the normal case for a decent suite — nearly every group fails, so the saving disappears
  and you pay again with the interaction problems above.

Production tools therefore evaluate one mutation at a time, and PIT makes that affordable by
running a *unit* of mutants per minion JVM (reusing the JVM and class loader across mutants in the
unit, with each mutation applied in isolation), running units in parallel with `--threads N`, and
limiting what each mutant runs to its covering tests.

## What this buys you

The per-mutant record is what makes a mutation report actionable:

- a **survivor list** naming the exact class, method and line where the code changed and no test
  objected — the places to add or strengthen an assertion;
- **per-mutator, per-class, per-method and per-test** results, so an operator can be evaluated
  (reach, viability, precision, overlap with PIT's default operators) and the report can show
  which test is responsible for catching a change;
- a **stable identity** for each mutant, so Bradley's history and delta log can compare the same
  mutant across runs, reuse results for unchanged mutants, and report what is new, killed or
  regressed since the last run.

See [Interpreting the report](interpreting-the-report.md) for the status vocabulary and the
classification/remediation applied to survivors, and [Usage](usage.md) for the run parameters,
history paths and reuse features.
