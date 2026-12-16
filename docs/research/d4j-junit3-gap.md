# D4J Math JUnit 3 coverage gap

**Verdict: JUnit 3 test-runner/discovery issue in PIT 1.30.2 (the evaluation runtime), not a Bradley
product defect.** The mutants are generated and viable; the mutated classes are simply never
executed because PIT refuses test classes whose JUnit 3 `suite()` renames the suite. No product
code was changed.

## The 11 low/zero-coverage bugs

Pre-re-score numbers (from the unpatched sweep; current per-bug numbers are in
`docs/results-math.json`), bugs with >50% `NO_COVERAGE`:

| Bug | Mutants | Killed | Survived | NoCov | NoCov % |
|---|---|---|---|---|---|
| Math-75 | 1474 | 342 | 201 | 922 | 62.6% |
| Math-76 | 2288 | 288 | 85 | 1914 | 83.7% |
| Math-77 | 2284 | 192 | 55 | 2037 | 89.2% |
| Math-80 | 2265 | 161 | 49 | 2055 | 90.7% |
| Math-81 | 2265 | 161 | 49 | 2055 | 90.7% |
| Math-86 | 2196 | 169 | 34 | 1993 | 90.8% |
| Math-89 | 1371 | 299 | 187 | 885 | 64.6% |
| Math-90 | 1371 | 299 | 187 | 885 | 64.6% |
| Math-98 | 391 | 0 | 0 | 391 | 100.0% |
| Math-102 | 97 | 0 | 0 | 97 | 100.0% |
| Math-105 | 58 | 0 | 0 | 58 | 100.0% |

Math-98, Math-102 and Math-105 had **zero tests run**, so their 0% kill rate was unmeasured, not
a statement about the test suite (they were re-scored on 2026-12-16; see the closing note below).
The others have a mix of JUnit 4 test classes (discovered and run) and JUnit 3 `TestCase` classes
(skipped), hence partial coverage.

## Root cause

The older Apache Commons Math tests are JUnit 3 (`extends junit.framework.TestCase`) and declare a
static `suite()` that renames the returned suite:

```java
public static Test suite() {
    TestSuite suite = new TestSuite(SimpleRegressionTest.class);
    suite.setName("BivariateRegression Tests");   // <-- the trigger
    return suite;
}
```

(FrequencyTest -> "Frequency Tests", EigenDecompositionImplTest -> "EigenDecompositionImpl Tests",
BigMatrixImplTest -> "BigMatrixImpl Tests", ChiSquareFactoryTest -> "ChiSquareTestFactory Tests",
etc.)

Under JUnit 4.12's `SuiteMethod` runner, `Runner.getDescription().getClassName()` is the
`TestSuite`'s name, not the test class name. PIT 1.30.2's JUnit 3/4 compatibility finder
(`org.pitest.junit.JUnitCustomRunnerTestUnitFinder.isJUnitThreeSuiteMethodNotForOwnClass`) rejects
any `SuiteMethod` runner whose `Description.getClassName()` differs from the test class name — it
assumes such a `suite()` aggregates other classes instead of this one. So the whole class is
dropped from discovery.

Evidence, on Math-105 (single test class in the package):

1. Reproduced through the sweep script (the script has no `--verbose` flag; that flag was run on
   the underlying PIT command, see below):

   ```bash
   cd ~/git/mutation-tooling
   export DEFECTS4J_HOME=/tmp/defects4j D4J_JAVA_HOME=~/.local/jdk11 \
          BRADLEY_JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
   python3 scripts/d4j_evaluate.py --project Math --bugs 105 \
       --work-dir /tmp/d4j-sweep \
       --reports-dir /tmp/d4j-repro/reports \
       --out /tmp/d4j-repro/results.json --threads 4 --rescan
   ```

   Output: `58 mutants, 0 killed (0.0%), viability 1.000`.

2. Same inputs through `scripts/eval_external.py`:

   ```bash
   export JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
   CP=$(defects4j export -p cp.test -w /tmp/d4j-sweep/Math-105 | tail -1)
   python3 scripts/eval_external.py --name Math-105-verbose \
       --classes /tmp/d4j-sweep/Math-105/target/classes \
       --tests /tmp/d4j-sweep/Math-105/target/test-classes \
       --target 'org.apache.commons.math.stat.regression.*' \
       --target-tests org.apache.commons.math.stat.regression.SimpleRegressionTest \
       --source-dirs /tmp/d4j-sweep/Math-105/src/main/java \
       --classpath "$CP" --report /tmp/d4j-repro/ext
   ```

   Output: `58 mutants, NO_COVERAGE=58, viability 1.000`.

3. The same PIT command with `--verbose` shows discovery dropping the one test class:

   ```
   Created 1 mutation test units in pre scan
   Sending 1 test classes to minion
   MINION : Found 0 tests
   MINION : WARNING : No executable tests were found after examining the 1 test classes supplied.
   MINION : 0 tests discovered
   Line Coverage (for mutated classes only): 0/71 (0%)
   >> 1 tests examined
   >> Ran 0 tests (0 tests per mutation)
   ```

4. JUnit 4 itself runs the class fine (`JUnitCore SimpleRegressionTest`: `OK (9 tests)`), and a
   probe of the runner shows why PIT rejects it:

   ```
   runner=org.junit.internal.runners.SuiteMethod
   class=org.apache.commons.math.stat.regression.SimpleRegressionTest
   desc.className=BivariateRegression Tests        <-- != class name
   desc.children=9
   ```

5. Controlled experiment: a copy of the same test class with only the `suite.setName(...)` line
   removed (renamed `SimpleRegressionTestNoName`) yields:

   ```
   >> Generated 17 Killed 17 (100%)
   >> NO_COVERAGE 0
   >> 1 tests examined
   >> Ran 18 tests
   ```

   versus `NO_COVERAGE 17` for the untouched class. The suite name alone flips the result.

## Why this is not a Bradley defect

- Bradley's mutator code never touches test discovery; the failure happens in PIT's JUnit 3/4
  `TestUnitFinder` before mutation analysis.
- All 58 Math-105 mutants are generated and viable (viability 1.000); the mutation operators did
  their job.
- The Bradley runtime bundles stock PIT 1.30.2 and `pitest-junit5-plugin`; the JUnit 4/3 plugin
  (`org.pitest.junit.JUnitTestPlugin`) is stock PIT. The finding is an upstream PIT limitation
  with re-named JUnit 3 `TestSuite`s, surfaced by the Defects4J evaluation environment.
- The sweep script's hard-coded `--source-dirs .../src/main/java` does not match the old Math
  layout (`src/java`), but that only affects source-line attribution; mutants are still generated
  and the zero-coverage cause is test discovery, not source paths.

## Recommended follow-up (not done here)

- Upstream PIT: make `isJUnitThreeSuiteMethodNotForOwnClass` compare against the suite's contained
  test classes (or accept `TestSuite` descriptions whose children belong to the class), not the
  suite's display name. Draft issue, minimal repro and patch: `docs/research/upstream-junit3-suitemethod.md`.
- Until then, the D4J sweep cannot score these 11 bugs without rewriting the JUnit 3 `suite()`
  methods or running a JUnit 3-compatible harness outside PIT. **Re-scored 2026-12-16** with the
  `suite.setName` lines stripped in a scratch copy of the test sources (outside the repo): the 11
  now measure 10,402 / 16,060 killed (64.8%) with 2,252 NO_COVERAGE, and the full Math aggregate
  is 56,727 mutants, 37,474 killed (66.1%; 76.5% of covered), viability 99.79%. The pre-re-score
  aggregate is kept in `docs/results-math.json` as `aggregate_unpatched_baseline`; see
  `docs/research/G4-evaluation.md` § JUnit 3 re-score.

## When PIT fixes it — re-verification procedure (trigger not fired)

The re-score above is a workaround; the rows in `docs/results-math.json` carrying
`test_source_patch` should be replaced by **unpatched**-source numbers once a PIT release fixes
`isJUnitThreeSuiteMethodNotForOwnClass`. Checked 2026-12-16: the latest release is **1.31.0**
(2026-12-14) and its `pitest-1.31.0-sources.jar` (and `master`) still contain the unchanged
method (one `getDescription().getClassName().equals(className)` check, no child-class lookahead),
so the trigger has not fired and nothing below was run.

1. **Confirm the fix is in a release.** Download the newest `pitest-<ver>-sources.jar` from Maven
   Central and grep `org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java` for
   `isJUnitThreeSuiteMethodNotForOwnClass` — it must accept a renamed suite whose children belong
   to `className` (the diff in `docs/research/upstream-junit3-suitemethod.md`). If not, stop here.

2. **Build the runtime with that PIT version.** The `pitestRuntime` configuration follows the
   `pitestVersion` property, so no source edit is needed:

   ```bash
   cd ~/git/mutation-tooling
   ./gradlew preparePitestRuntime -PpitestVersion=<ver>
   ```

   If the version gaps matter (e.g. 1.31.0 raises the minimum runtime Java) or the change holds,
   bump `pinnedPitestVersion` in `build.gradle` instead and run `./gradlew build verify` with it.

3. **Re-run the 11 bugs on unpatched sources.** Use a fresh work dir so `defects4j checkout`
   yields pristine test sources (no `suite.setName` stripping) — `/tmp/d4j-rescore` from 2026-12-16
   is the *patched* scratch copy; do not reuse it. Write to a separate results file first:

   ```bash
   export BRADLEY_RUNTIME_DIR=~/git/mutation-tooling/build/pitest-runtime \
          DEFECTS4J_HOME=/tmp/defects4j D4J_JAVA_HOME=~/.local/jdk11 \
          BRADLEY_JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
   python3 scripts/d4j_evaluate.py --project Math \
       --bugs 75,76,77,80,81,86,89,90,98,102,105 \
       --work-dir /tmp/d4j-reverify --reports-dir /tmp/d4j-reverify/reports \
       --out /tmp/d4j-reverify/results.json --threads 4 --rescan
   ```

4. **Compare** `/tmp/d4j-reverify/results.json` against the `test_source_patch` rows currently in
   `docs/results-math.json`, per bug: `total` (mutants) must be identical (mutation is unaffected
   by discovery); `killed`, `survived`, `no_coverage`, `timed_out`, `non_viable`, `statuses` and
   `by_mutator` should match the patched rows. Expect the patched totals (10,402 / 16,060 killed,
   2,252 NO_COVERAGE, viability 99.91%) — any gap means the upstream fix discovers a different
   test set than stripping `suite.setName(...)` did (e.g. nested-suite caveat in
   `docs/research/upstream-junit3-suitemethod.md`), so report the new numbers as-is rather than
   reconciling them.

5. **If they match (or after deciding to adopt the new numbers)** update:
   - `docs/results-math.json`: replace the 11 rows with the unpatched results, delete
     `test_source_patch` from each, recompute `aggregate`, drop `aggregate_unpatched_baseline`
     (18,223 NO_COVERAGE was measured with the broken finder, so it is not a baseline for fixed
     PIT), and update the totals in `docs/research/G4-evaluation.md`
     (intro paragraph, aggregate table, failure modes, § JUnit 3 re-score → mark superseded with
     the PIT version and date) and the `docs/history/decisions.md` entry that names `test_source_patch`.
   - `docs/research/upstream-junit3-suitemethod.md`: change status to the shipped fix (version) and close
     the `docs/research/upstream-opportunities.md` row.
