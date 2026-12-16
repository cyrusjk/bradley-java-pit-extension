# Upstream PIT — JUnit 3 `TestCase` with a renamed `suite()` is skipped by discovery

Source material for a PIT tracker issue (and a candidate one-method fix). Draft only — not filed.

## Title

JUnit 3 test class with `static Test suite()` calling `TestSuite.setName(...)` is reported as
`Found 0 tests`

## Summary

PIT 1.30.2's JUnit 3/4 finder rejects a JUnit 3 `TestCase` class whose static `suite()` returns a
`TestSuite` with a display name different from the class name. Under JUnit 4.12's `SuiteMethod`
runner, `Description.getClassName()` on such a suite is the suite's *display name*, not the test
class name, so
`JUnitCustomRunnerTestUnitFinder.isJUnitThreeSuiteMethodNotForOwnClass` assumes the class aggregates
other tests and drops it. The suite's children are tests of that very class and are never
discovered, so every mutant in the class reports `NO_COVERAGE`.

This is common in legacy (JUnit 3) code bases; Defects4J's Apache Commons Math tests hit it
(`SimpleRegressionTest`, `FrequencyTest`, `EigenDecompositionImplTest`, ... — see
`docs/research/d4j-junit3-gap.md`).

## Minimal reproduction

Two files in `demo/`:

```java
// src/demo/Calc.java
package demo;

public class Calc {
    public int add(int a, int b) {
        return a + b;
    }
}
```

```java
// src/demo/CalcTest.java
package demo;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

public class CalcTest extends TestCase {

    public CalcTest(String name) {
        super(name);
    }

    public static Test suite() {
        TestSuite suite = new TestSuite(CalcTest.class);
        suite.setName("Renamed Calculator Tests");
        return suite;
    }

    public void testAdd() {
        assertEquals(4, new Calc().add(2, 2));
    }
}
```

Run PIT 1.30.2 against it (JUnit 4.12 + hamcrest-core 1.3 on the classpath):

```bash
JUNIT_JAR=/path/to/junit-4.12.jar
HAMCREST_JAR=/path/to/hamcrest-core-1.3.jar
PIT_DIST=/path/to/pitest-1.30.2   # dir containing pitest-command-line-1.30.2.jar and its deps

javac -cp "$JUNIT_JAR" -d out src/demo/*.java

java -cp "out:$JUNIT_JAR:$HAMCREST_JAR:$(ls "$PIT_DIST"/*.jar | tr '\n' ':')" \
  org.pitest.mutationtest.commandline.MutationCoverageReport \
  --reportDir report --sourceDirs src \
  --classPath "$PWD/out" --classPath "$JUNIT_JAR" --classPath "$HAMCREST_JAR" \
  --targetClasses demo.Calc --targetTests demo.CalcTest \
  --outputFormats XML --timestampedReports=false --verbose
```

(Each classpath element is a separate `--classPath`; `--classPath` is comma-separated, not
colon-separated. Verified 2026-12-16 on JDK 11 against stock PIT 1.30.2 jars from the Gradle
cache.)

### Observed

```
MINION : Found 0 tests
MINION : WARNING : No executable tests were found after examining the 2 test classes supplied.
MINION : 0 tests discovered
>> Generated 2 mutations Killed 0 (0%)
>> Mutations with no coverage 2. Test strength 100%
>> 2 tests examined
>> Ran 0 tests (0 tests per mutation)
```

Removing only the `suite.setName(...)` line makes the same test class run and the mutants get
killed. A JUnit probe of the runner shows why:

```
runner=org.junit.internal.runners.SuiteMethod
  className=[Renamed Calculator Tests] testClass=null
    className=[demo.CalcTest] testClass=class demo.CalcTest isTest=true display=[testAdd(demo.CalcTest)]
```

### Expected

The test class is discovered and its tests run:

```
>> Generated 2 mutations Killed 2 (100%)
>> 1 tests examined
>> Ran 2 tests (1 tests per mutation)
```

## Environment

- PIT 1.30.2 (`org.pitest.junit.JUnitCustomRunnerTestUnitFinder`), JUnit 4.12
- JDK 11 and JDK 25 (the Defects4J Math runs were observed on both: D4J test JVM on JDK 11,
  PIT/BRADLEY on JDK 25; the minimal repro above was re-run on JDK 11)

## Root cause (PIT 1.30.2 source)

`org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java`:

```java
private boolean isNotARunnableTest(Runner runner, String className) {
  try {
    return (runner == null)
        || runner.getClass().isAssignableFrom(ErrorReportingRunner.class)
        || isParameterizedTest(runner)
        || isAJUnitThreeErrorOrWarning(runner)
        || isJUnitThreeSuiteMethodNotForOwnClass(runner, className);
  } catch (final RuntimeException ex) {
    return true;
  }
}

private boolean isJUnitThreeSuiteMethodNotForOwnClass(final Runner runner,
    final String className) {
  // use strings in case this hack blows up due to internal junit change
  return runner.getClass().getName()
      .equals("org.junit.internal.runners.SuiteMethod")
      && !runner.getDescription().getClassName().equals(className);
}
```

JUnit 4.12's `JUnit38ClassRunner.makeDescription` builds the suite description from
`TestSuite.getName()` when it is non-null
(`Description.createSuiteDescription(name)`), so a renamed suite has `getClassName()` equal to the
display name. Its children (built from `testAt(i)`) are normal test descriptions whose
`getClassName()` is the test class. The check only compares the suite's display name and rejects the
class even though every child belongs to it.

The check exists to reject aggregator classes whose `suite()` returns a suite of *other* test
classes; that case must keep being rejected from being treated as its own test class (PIT still
expands suite children via `RunnerSuiteFinder` as before).

## Proposed fix

Accept a `SuiteMethod` runner when its description contains test children of the class being
examined. One method, no new API:

```diff
--- a/org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java
+++ b/org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java
@@ -215,10 +215,14 @@
   private boolean isJUnitThreeSuiteMethodNotForOwnClass(final Runner runner,
       final String className) {
     // use strings in case this hack blows up due to internal junit change
+    final Description description = runner.getDescription();
     return runner.getClass().getName()
         .equals("org.junit.internal.runners.SuiteMethod")
-        && !runner.getDescription().getClassName().equals(className);
+        && !description.getClassName().equals(className)
+        && description.getChildren().stream()
+            .noneMatch(child -> child.getClassName().equals(className));
   }
```

`Description` is already imported. Accepting the class lets the existing finder path split the
suite description's test children into units (`splitIntoFilteredUnits`), each filtered by its
`Description.toString()`.

### Patch verification

Applied to PIT 1.30.2 in a scratch copy (not upstream) and run against the reproduction above:

- before: `Found 0 tests`, `Generated 2 mutations Killed 0 (0%)`
- after: `Found 1 tests`, `Generated 2 mutations Killed 2 (100%)`, `Ran 2 tests`
- aggregator control (`AggregateTests.suite()` returning `new TestSuite("Aggregate Tests")` with
  `addTestSuite(CalcTest.class)`): `AggregateTests` itself is still rejected as a test class; only
  the child class is examined, exactly as base PIT already does through `RunnerSuiteFinder`.

Caveat: the check inspects direct children only. A `suite()` that wraps the class's tests inside an
extra nested `TestSuite` is still rejected/split to zero units, which is the existing behaviour for
that shape; the common `new TestSuite(ThisTest.class)` + `setName(...)` form is fixed.

## Filing checklist

- **Repo:** `hcoles/pitest` (GitHub). Issue, then a one-method PR against `master`.
- **File:** `pitest/src/main/java/org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java` (the
  class is `org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java` in the PIT 1.30.2 source jar;
  the method is at lines 215–221). Verified against the 1.30.2 sources jar on 2026-12-16 — the
  context lines match the diff below.
- **Exact issue title:** `JUnit 3 test class with static Test suite() calling TestSuite.setName(...) is reported as Found 0 tests`
- **Labels:** `bug`, `junit` (use whichever of these the repo has)
- **Issue body:** Summary, Minimal reproduction, Observed, Expected, Environment, Root cause from
  this file. The verified repro command is the `javac` + `java ... MutationCoverageReport` block
  under "Minimal reproduction" (re-verified 2026-12-16 on JDK 11, stock PIT 1.30.2: `Found 0
  tests`, 2 mutations, `Killed 0`, `NO_COVERAGE 2`). The patched result was `Found 1 tests`,
  2 mutations, `Killed 2 (100%)`, `Ran 2 tests`.
- **Patch** (same hunk as "Proposed fix"):

```diff
--- a/org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java
+++ b/org/pitest/junit/JUnitCustomRunnerTestUnitFinder.java
@@ -215,10 +215,14 @@
   private boolean isJUnitThreeSuiteMethodNotForOwnClass(final Runner runner,
       final String className) {
     // use strings in case this hack blows up due to internal junit change
+    final Description description = runner.getDescription();
     return runner.getClass().getName()
         .equals("org.junit.internal.runners.SuiteMethod")
-        && !runner.getDescription().getClassName().equals(className);
+        && !description.getClassName().equals(className)
+        && description.getChildren().stream()
+            .noneMatch(child -> child.getClassName().equals(className));
   }
```

- **What to link:** the issue in the PR body; in the issue, the JUnit 4.12
  `org.junit.internal.runners.SuiteMethod`/`JUnit38ClassRunner.makeDescription` behaviour
  (a renamed `TestSuite` makes the suite Description's class name the display name) and the
  internal evidence `docs/research/d4j-junit3-gap.md` (root cause, Defects4J Math-105 reproduction). Do not
  link local paths into the public issue; summarise the Defects4J observation instead.
- **Do not:** open the issue/PR from automation — filing is the maintainer's action. Record the
  issue/PR URL here and change the status to `upstream proposed` once filed.

## Related upstream issue (not filed)

**Existing upstream issue (same root cause):** https://github.com/hcoles/pitest/issues/863 —
"PIT finds only a subset of tests" (opened 2021-02-21, open). No comment, issue or PR was posted;
maintainer decision (2026-12-16): not enough research and testing yet to add to the thread.

The issue thread already identifies the exact root cause: comment 2021-02-23
(https://github.com/hcoles/pitest/issues/863#issuecomment-784099969) logs
`runner.getClass().getName() = org.junit.internal.runners.SuiteMethod`,
`runner.getDescription().getClassName() = DateFormatUtils Tests`, the source
`suite.setName("DateFormatUtils Tests")`, and names `isJUnitThreeSuiteMethodNotForOwnClass` in
`org.pitest.junit.JUnitCustomRunnerTestUnitFinder`. Related open issue: #172 (JUnit 3 `suite()`
method, 2015); #694 closed as a duplicate of #172.

**What the thread lacks** (candidate comment on #863, not posted): a minimal standalone repro and a
one-method patch. Both are in this file — "Minimal reproduction" and "Proposed fix" / "Filing
checklist" patch hunk — with the verified before/after results on the minimal repro
(`Found 0 tests` → `Found 1 tests`, `Killed 0 (0%)` → `Killed 2 (100%)`, aggregator control still
rejected). No GitHub write actions were performed.

## Search evidence

Queries run against `hcoles/pitest` on 2026-12-16 (GitHub CLI `gh search issues`/`gh search prs` and
web search):

- `SuiteMethod` (issues): 1 hit — #863 "PIT finds only a subset of tests" (open). (PRs): none matching.
- `JUnitThreeSuiteMethodNotForOwnClass` (issues): no hits (that identifier is not in issue text).
- `TestSuite.setName` (issues): no hits.
- `"Found 0 tests"` (issues): hits include #767, #172 ("Not finding tests in classes that have
  suite() method (junit 3 tests)", open, 2015), #694 ("Found 0 tests when testing
  commons-collections", closed, comment links #172), plus unrelated test-framework reports (#313,
  #436, #479, #515, #567, #602, #819, #878, #1259, #1352). Read #172, #694, #767, #863.
- `junit 3` (issues and PRs): #172 and #863 relevant; other hits unrelated.
- `suite()` (issues): #172, #863 relevant; others unrelated.
- `setName suite` (issues): 1 hit — #863.
- `JUnitCustomRunnerTestUnitFinder` (PRs): #126 merged 2014, unrelated; no PR for this fix.
- Timeline of #863: no linked PR, no maintainer resolution; one cross-reference to #694.

**Not verified:** GitHub code search for forks/branches containing the patch; closed PRs beyond the
`gh search prs` queries above (default search covers open+closed, and `SuiteMethod` returned no PRs);
whether a maintainer intends to fix it inside #863 rather than a new issue; other trackers (JIRA,
mailing list) were not searched.

## Status

`upstream candidate` — same root cause as existing issue https://github.com/hcoles/pitest/issues/863.
Not posted: maintainer (2026-12-16) ruled the research and testing insufficient to add to the thread.
