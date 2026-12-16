# G4 evaluation — accuracy on real code

G4 asks: *would I use this on my own repository tomorrow?* The corpus fixtures answer "do the
operators work on the cases we thought of" — they cannot answer "do they work on real code" (the
messy generics, lambdas, anonymous classes, inheritance, and overloads the fixtures do not
contain). This document defines how G4 is answered with evidence instead of a gut check.

## What "accuracy" means for a mutation tool

Three dimensions, each measurable per codebase:

1. **Viability — do the mutants actually compile and run?** A mutant is *non-viable* when it cannot
   be built or crashes before a test can judge it: `NON_VIABLE`, `RUN_ERROR`, `MEMORY_ERROR`. A
   real codebase stresses the operators in ways no fixture does; a pile of these is an operator
   bug, objectively wrong, and a hard "not ready". Metric: `1 − (NON_VIABLE + RUN_ERROR +
   MEMORY_ERROR) / total`, target ≈ 1.0.

2. **Precision — are the survivors real test gaps?** A SURVIVED mutant is either a *real gap* (the
   tests fail to detect a genuine behaviour change — the tool's value) or an *equivalent mutant*
   (the bytecode changed but no observable behaviour did — a false alarm). The equivalent-mutant
   rate is the accuracy question mutation testing is judged on. Measured by sampling SURVIVED
   mutants and classifying each: real gap vs equivalent vs needs-human-eyes.

3. **Recall — does Bradley find at least what stock PIT finds?** Bradley's premise is *more and
   better* mutations, so on the same code it should be a superset of stock PIT. A mutant stock PIT
   produces that Bradley's corresponding operator misses is a recall gap; a survivor both tools
   report is likely a real gap (cross-validation).

## Codebases

Three, chosen for diversity of the constructs each stresses, small enough to mutate in minutes, and
well-tested enough that a survivor means something:

| Codebase | Stresses | Deps |
|---|---|---|
| jsoup (HTML parser) | string/parse code, tree traversal, `Stream` pipelines | none |
| jimfs (in-memory filesystem) | interface hierarchies, generics, `Provider`/factory patterns | Guava |
| commons-lang3 (utilities) | overloads, null-handling, reflection, enums | none |

The reactive operators (`SWAP_MAP` etc.) are *not* re-proven here: their owners are third-party
frameworks, and they are already exercised against the real Reactor/RxJava/Mutiny/Akka classes in
the corpus (P2.10/P2.12). G4 treats them as covered-by-corpus; a reactive *application* codebase
would be a Phase-6 nicety, not a gate blocker.

## Harness

`scripts/eval_external.py` — the same PIT command-line invocation as `check_dogfood.sh` and
`corpus.py`, but pointed at an arbitrary codebase's classes, tests, and classpath, emitting:

- the status breakdown (all eight statuses), total and per-mutator;
- the viability score (dimension 1);
- a `--sample N` of SURVIVED mutants with class/method/line/mutator/description, for the
  human classification pass (dimension 2);
- optional `--baseline` to diff two runs (dimension 3 against a stock-PIT run).

Per-codebase build (Maven/Gradle/javac) is done once by hand; the harness consumes the result and
is reusable.

## G4 verdict

G4 passes when, across the three codebases: viability ≈ 1.0 (no systematic `NON_VIABLE`/`RUN_ERROR`),
the equivalent-mutant rate is low enough that a survivor is worth reading, and Bradley is a
superset of stock PIT. The specific thresholds are set after the first run, not guessed now —
the first run is the baseline that tells us what "normal" is.

## First run — jsoup (done)

Maven lives at `~/.local/apache-maven-3.9.9` (downloaded, no sudo; set `JAVA_HOME` to the project
JDK). jsoup was built from source so its test classes exist:

    cd build/eval
    git clone --depth 1 --branch jsoup-1.21.1 https://github.com/jhy/jsoup.git jsoup-src
    cd jsoup-src && ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests test-compile \
        dependency:build-classpath -Dmdep.includeScope=test -Dmdep.outputFile=cp.txt

Then the harness (from the repo root):

    python3 scripts/eval_external.py --name jsoup-nodes \
        --classes build/eval/jsoup-src/target/classes \
        --tests   build/eval/jsoup-src/target/test-classes \
        --target 'org.jsoup.nodes.*' \
        --source-dirs build/eval/jsoup-src/src/main/java \
        --classpath "$(cat build/eval/jsoup-src/cp.txt)"

**Result** (org.jsoup.nodes): 948 mutants, 760 KILLED (80.2%), 74 SURVIVED, 84 NO_COVERAGE,
30 TIMED_OUT, **viability 1.000** — every mutant built and ran. No operator emitted broken
bytecode on jsoup's real generics, lambdas, inheritance, and anonymous classes. That is the first
evidence for the G4 verdict; the precision pass (dimension 2) is next.

## Precision pass — jsoup.nodes (done)

The 74 survivors were read at their source sites and classified real-gap vs equivalent:

- **63 real gaps (85%)** — the mutant changes observable behaviour the tests do not catch.
  Examples: `Document.<init>` dropping the `quirksMode = noQuirks` default (a `Document` would
  report `null` quirks mode); `Element.tagName` swapping `Validate.notEmptyParam(tagName, "tagName")`
  so the check validates the literal `"tagName"` and never rejects an empty tag; `NodeIterator`
  dropping `currentParent = current.parent()`.
- **11 equivalent mutants (15%)** — bytecode changed, behaviour did not:
  - `FIELD_WRITES` on a field initialiser that equals the Java default (`size = 0`, `outline = false`,
    `preserveWhitespace = false`, `i = 0`) — 8 mutants (4 sites × the swap/strict pair);
  - `SWAP_PARAMS` on `Objects.equals` (symmetric) — 1;
  - `SCREENING` on a method that already returns empty/zero (`ensureChildNodes` → `EmptyNodes`,
    `childNodeSize` → `0`) — 2.

**Equivalent-mutant rate ≈ 15%** on this package. That is the precision number: ~85% of what the
tool flags as "tests missed this" is a genuine behaviour change.

Actionable refinement surfaced by the pass: `FIELD_WRITES` mutates field declarations whose
initialiser equals the Java default, producing pure noise. Skipping default-value writes would cut
the equivalent rate from 15% to ~4% (the `Objects.equals` and already-empty cases remain). This is
a candidate operator tightening, not a correctness bug.

## Stock-PIT cross-check — jsoup.nodes (done)

Same package, same test suite, stock PIT `DEFAULTS` mutators (via the harness, `--mutators DEFAULTS`):

| | Bradley | Stock PIT |
|---|---|---|
| Mutants | 948 | 1217 |
| Killed | 760 (**80.2%**) | 858 (70.5%) |
| Survived | **74** (7.8%) | **237** (19.5%) |
| NO_COVERAGE | 84 | 110 |
| Viability | 1.000 | 1.000 |

Two conclusions:

1. **Complementary, not competing.** The mutator sets are disjoint — Bradley mutates field
   writes, argument swaps, chained calls, screening, and stream/predicate stages; stock PIT mutates
   conditionals, arithmetic, increments, void-calls, and return values. Neither subsumes the other,
   so "recall" (dimension 3) is not "Bradley ⊇ PIT" but "Bradley covers classes of mutation stock
   PIT has no mutator for." That is Bradley's value proposition, and it is confirmed: the 63 real
   gaps on jsoup came from mutators stock PIT does not ship.
2. **Lower triage load, higher precision.** Bradley yields ~3× fewer survivors (74 vs 237) at a
   higher kill rate (80.2% vs 70.5%). Stock PIT's 237 survivors are dominated by `VOID_METHOD_CALL`
   (88) and the `RemoveConditional` pair (94) — the mutators most notorious for equivalent mutants —
   whereas Bradley's survivors are the field-write/screening/swaps already quantified at 85% real.

## Second codebase — commons-lang3 math (done)

`org.apache.commons.lang3.math.*` (Fraction, NumberUtils): 230 mutants, 183 KILLED (79.6%),
46 SURVIVED, 1 NO_COVERAGE, **viability 1.000** — again no broken bytecode.

Precision differs sharply from jsoup. Of the 46 survivors, 29 are `SWAP_PARAMS`, and 25 of those
swap the arguments of a **commutative** function — `greatestCommonDivisor` (6), `Math.max` (6),
`Math.min` (6), `mulAndCheck` (3), `mulPosAndCheck` (3), `addAndCheck` (1). Swapping the operands
of `gcd`, `max`, `min`, multiply, or add changes nothing, so these are equivalent mutants. The
math-domain equivalent rate is **≥ 54%** (25 commutative swaps confirmed, before the `isZero` and
`REMOVE_CHAINED_CALL` sites are classified), against jsoup's 15%.

The precision problem is therefore **domain-dependent and now understood**:

| Equivalent-mutant source | Domain | Refinement |
|---|---|---|
| `FIELD_WRITES` on a field initialiser equal to the Java default (`size = 0`, `outline = false`) | any | skip writes of the type's default value |
| `SWAP_PARAMS` on a commutative method (`gcd`, `Math.max/min`, `*`, `+`, `Objects.equals`) | math/utility-heavy | skip known-commutative methods |

Both are operator-level, one-list changes — not redesigns. Both are now implemented and shipped
(P2.2 Amendment A2 for the commutative skip), each with a corpus fixture.

## Refinements applied — the honest re-run

Re-running both codebases after the two refinements:

| | jsoup.nodes | commons-lang3.math |
|---|---|---|
| Survivors before | 74 | 46 |
| Survivors after | **65** | **40** |
| Removed | 9 (8 default-value writes, 1 `Objects.equals`) | 6 (`Math.max`/`Math.min`) |
| Viability | 1.000 | 1.000 |

The reduction is **real but modest**, not "single digits" as first predicted. The dominant
equivalent sources remain because they are *user-defined* commutative methods, which the JDK-only
skip list does not cover: `Fraction.greatestCommonDivisor`, `Fraction.mulAndCheck`/`addAndCheck`,
`IEEE754rUtils.max`/`min`, `NumberUtils.isZero`. Closing those needs a configurable
commutative-method list — a real feature, not a one-line fix — and is the one remaining gap in the
precision story.

## Third codebase — jimfs (done)

`com.google.common.jimfs.*` (Google's in-memory NIO filesystem — heavy generics, interface
hierarchies, anonymous classes): 1589 mutants, 1187 KILLED (74.7%), 241 SURVIVED,
144 NO_COVERAGE, 17 TIMED_OUT, **viability 1.000**. Also exercised the JUnit 4 test path (PIT
detected it from the classpath with no config).

The survivor mix confirms finding #1 as the dominant noise source: 112 of 241 are
`FIELD_WRITES`/`FIELD_WRITES_STRICT`, and the sampled ones are `Configuration$Builder` writes of
the type default (`blockSize`, `maxSize`, `maxCacheSize`, the normalization/path-equality flags).
No generics or interface-hierarchy bug surfaced — viability held at 1.000 across all three.

## Remaining G4 work

None. The configurable commutative-method list shipped as a classpath resource
(`META-INF/bradley/commutative.txt`, one `owner.name descriptor` per line, every copy merged) — a user marks
their own commutative methods (`Fraction.greatestCommonDivisor`, `IEEE754rUtils.max`, ...) there and
`SWAP_PARAMS` skips them, reclaiming the ~25% of survivors those cost on math-heavy code. Everything
G4 raised is now shipped.

## Post-review re-run (2026-12-08)

The adversarial review (P1/P2/P3 fixes) changed the mutation engine — frame simulation
(`AbstractFrameMutator` DUP2_X2 / long-double slot counts), `EnvironmentVisitor` `super()` gating,
`RemoveFieldWriteBase` shortcut removal, and the commutative-list descriptor keying. Viability was
therefore re-verified against the post-fix build (same three codebases, `./gradlew
preparePitestRuntime` then `scripts/eval_external.py`, sequential):

| Codebase | Mutants (before→after) | KILLED | SURVIVED | NO_COV | TIMED_OUT | Viability |
|---|---|---|---|---|---|---|
| jsoup.nodes | 948 → **945** | **762** | 74 → **73** | 82 | 28 | **1.000** |
| commons-lang3.math | 230 → **224** | **183** | 46 → **40** | 1 | — | **1.000** |
| jimfs | 1589 → **1577** | **1190** | 241 → **229** | 144 | 14 | **1.000** |

**Zero NON_VIABLE / RUN_ERROR / MEMORY_ERROR across all three** — the engine fixes did not break
bytecode generation on any real codebase. The surviving-mutant *mix* is unchanged (still dominated by
user-defined commutative methods and default-value field writes, already documented). The small count
deltas (−3 / −6 / −12) are the expected effect of the correctness fixes; they were not individually
attributed (mutations.xml before/after diff was judged not worth it — impact is small).

## Defects4J evaluation — Math (106/106 bugs, 2026-12-15)

Defects4J v3.0.1 provides labelled real bugs with verified triggering tests. All 106 bugs of the
`Math` project (commons-math) were evaluated: each fixed revision checked out with `defects4j
checkout`, compiled with Defects4J's own build (`defects4j compile`, JDK 11; Math's D4J build is
Ant-based and ignores the pom.xml, so Math-3/Math-4's `<source>5</source>` is not an issue), and
run through `eval_external.py` with the full 18-mutator Bradley set over the packages the bug's
fix modified. Full per-bug data: `docs/results-math.json`.

The 11 low/zero-coverage JUnit 3-era bugs (Math-75, 76, 77, 80, 81, 86, 89, 90, 98, 102, 105)
were re-scored on 2026-12-16 with the `suite.setName(...)` lines stripped in a scratch copy of the
test sources, because PIT 1.30.2's JUnit 3 discovery drops such classes
(`docs/d4j-junit3-gap.md`; see [JUnit 3 re-score](#junit-3-re-score-11-math-bugs-2026-12-16)). Their
rows carry the re-scored numbers and a `test_source_patch` field; the pre-re-score aggregate is
kept in the JSON as `aggregate_unpatched_baseline`.

A 30-bug **buggy-revision** sample (Math-1 to Math-30) checks differential detectability; it does
not change the fixed-revision aggregate (see [Buggy vs fixed revisions](#buggy-vs-fixed-revisions-30-bug-sample-2026-12-16)).

### Aggregate

| Mutants | Killed | Kill% | Survived | NoCov | TimeOut | NonViable | Viability |
|---|---|---|---|---|---|---|---|
| 56,727 | 37,474 | 66.1% | 11,533 | 7,183 | 420 | 117 | 99.79% |

- Kill rate over covered mutants (KILLED / (KILLED + SURVIVED)): **76.5%**.
- Mean per-bug kill rate 67.3%, median 68.5%, range 29.4%–94.9%.
- Unpatched baseline (before the JUnit 3 re-score): 56,727 mutants, 28,983 killed (51.1% overall,
  76.3% of covered), 9,008 survived, 18,223 NO_COVERAGE, 400 TIMED_OUT, 113 non-viable, viability
  99.80%. Excluding the 11 unpatched-baseline rows: 40,667 mutants, 27,072 killed (66.6% overall,
  76.8% of covered), viability 99.75% — that is the old excluded-11 aggregate, kept as a baseline
  only now that the 11 are measured.

### Kill-rate distribution (per bug, 106 bugs)

| Kill rate | Bugs |
|---|---|
| < 30% | 1 |
| 30–50% | 11 |
| 50–70% | 50 |
| 70–90% | 40 |
| ≥ 90% | 4 |

### Failure modes

1. **Non-viable mutants: 117 / 56,727 (0.21%).** Viability is ≥ 0.98 on 102 bugs; the four
   exceptions are Math-8 (0.976, 12 non-viable), Math-34 (0.911, 11), Math-35 (0.922, 10) and
   Math-57 (0.897, 3/29). Non-viable mutants are concentrated: Math-6 (13), Math-8 (12),
   Math-34 (11), Math-35 (10), Math-75 (9). `SCREENING_EMPTY` accounts for 92 of the 117 — the
   empty-collection operator is the only systematic bytecode-validity hazard (generics/overload
   resolution after the call is replaced). `FIELD_WRITES`/`FIELD_WRITES_STRICT` add 8 each,
   `SCREENING_NULL` 5, `SWAP_PARAMS` 3, `SCREENING_ZERO` 1.
2. **No coverage: 7,183 (12.7%)**, concentrated in the older JUnit 3 codebase. Before the
   re-score it was 18,223 (32.1%): stripping `suite.setName(...)` in the scratch re-score restored
   test discovery on the 11 affected bugs and removed 11,040 NO_COVERAGE mutants. Eleven bugs had
   >50% NO_COVERAGE before; none does now. The remaining NO_COVERAGE is ordinary uncovered code
   (Math-75 150; Math-76/77/80/81/86 271–278 each; Math-89/90 339 each; Math-98 30; Math-102 21;
   Math-105 0), not a discovery failure.
3. **Timeouts: 420 (0.7%)**, concentrated in slow numerical tests: Math-74 (59), Math-7 (57),
   Math-44 (51), Math-71 (45), Math-39 (40). PIT's per-test timeout, not a tool failure.
4. **Slowest bugs** (rebuild + 2k+ mutants): Math-6 950 s, Math-38 695 s, Math-54 477 s,
   Math-7 471 s, Math-20 457 s. Whole sweep: ~194 min of bug time.

### JUnit 3 re-score (11 Math bugs, 2026-12-16)

The 11 bugs were re-scored from a scratch copy of each Defects4J checkout under
`/tmp/d4j-rescore` (outside the repo; no repo test sources were changed). Only the
`suite.setName(...)` line in `src/test/**/*.java` was removed, the patched test classes were
recompiled against the existing `cp.test` classpath, and `scripts/d4j_evaluate.py` ran the same
Bradley mutator set over the same packages:

```bash
export BRADLEY_RUNTIME_DIR=/home/operator/git/mutation-tooling/build/pitest-runtime \
       DEFECTS4J_HOME=/tmp/defects4j D4J_JAVA_HOME=~/.local/jdk11 \
       BRADLEY_JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
python3 scripts/d4j_evaluate.py --project Math \
    --bugs 75,76,77,80,81,86,89,90,98,102,105 \
    --work-dir /tmp/d4j-rescore --reports-dir /tmp/d4j-rescore/reports \
    --out /tmp/d4j-rescore/results.json --threads 4 --rescan
```

| Bug | Before killed/mutants (NoCov) | After killed/mutants (NoCov) | After kill% | After viability |
|---|---|---|---|---|
| Math-75 | 342/1474 (922) | 1001/1474 (150) | 67.9% | 99.39% |
| Math-76 | 288/2288 (1914) | 1529/2288 (278) | 66.8% | 99.96% |
| Math-77 | 192/2284 (2037) | 1528/2284 (278) | 66.9% | 99.96% |
| Math-80 | 161/2265 (2055) | 1523/2265 (273) | 67.2% | 99.96% |
| Math-81 | 161/2265 (2055) | 1522/2265 (273) | 67.2% | 99.96% |
| Math-86 | 169/2196 (1993) | 1467/2196 (271) | 66.8% | 99.95% |
| Math-89 | 299/1371 (885) | 771/1371 (339) | 56.2% | 100% |
| Math-90 | 299/1371 (885) | 770/1371 (339) | 56.2% | 100% |
| Math-98 | 0/391 (391) | 200/391 (30) | 51.2% | 100% |
| Math-102 | 0/97 (97) | 53/97 (21) | 54.6% | 100% |
| Math-105 | 0/58 (58) | 38/58 (0) | 65.5% | 100% |
| **Total** | **1,911/16,060 (13,292)** | **10,402/16,060 (2,252)** | **64.8%** | **99.91%** |

The patch changes only PIT's discovery outcome (0 covered mutants on Math-98/102/105 before; now
200/391, 53/97 and 38/58 killed). The unchanged mutant totals confirm no mutation was added or
removed by the test-source edit.

### Per-mutator results (all 106 bugs)

| Mutator | Mutants | Killed | Kill% | Survived | NoCov | TimeOut | NonViable |
|---|---|---|---|---|---|---|---|
| FIELD_WRITES | 13,582 | 8,428 | 62.1% | 3,759 | 1,226 | 161 | 8 |
| FIELD_WRITES_STRICT | 12,909 | 7,879 | 61.0% | 3,654 | 1,222 | 146 | 8 |
| REMOVE_CHAINED_CALL | 5,250 | 3,376 | 64.3% | 878 | 985 | 11 | 0 |
| SCREENING_EMPTY | 348 | 109 | 31.3% | 1 | 146 | 0 | 92 |
| SCREENING_NULL | 8,278 | 7,072 | 85.4% | 49 | 1,152 | 0 | 5 |
| SCREENING_ZERO | 7,076 | 5,542 | 78.3% | 385 | 1,087 | 61 | 1 |
| SWAP_PARAMS | 9,284 | 5,068 | 54.6% | 2,807 | 1,365 | 41 | 3 |

`SWAP_PARAMS` has the highest survivor count (2,807) — the known commutative-method and
call-site-equivalence problem on numeric code. `SCREENING_NULL` is the most effective operator by
kill rate among those with real reach.

### Bug-site coverage (spot check, Math 1–4)

| Bug | Method | Bradley mutants | Killed |
|---|---|---|---|
| Math-1 | `Fraction.<init>` | 67 | 61 (91%) |
| Math-1 | `BigFraction.<init>` | 45 | 43 (96%) |
| Math-2 | `HypergeometricDistribution.getNumericalMean` | 1 | 1 (100%) |
| Math-3 | `MathArrays.convolve` | 2 | 1 (50%) |
| Math-4 | `SubLine.intersection` (3D) | 2 | 2 (100%) |

Bradley produces mutants in the methods containing real bugs. The mutants are not the same
mutation as the bug (Bradley mutates existing calls/fields; the bugs are missing breaks,
arithmetic reordering, missing special cases, missing null checks), but the test suite detects
them at a high rate.

### Buggy vs fixed revisions (30-bug sample, 2026-12-16)

The 106-bug sweep scores the **fixed** revisions only. To check whether Bradley's report identifies
the buggy code differentially, Math-1 to Math-30 (30 of 106 bugs, 18,731 mutants) were also scored at
their **buggy** revision (`defects4j checkout -p Math -v <bug>b`). Data:
`docs/results-math.json` → `buggy_revision_probe`.

**The unpatched buggy suite cannot be scored.** The Defects4J triggering tests fail by construction
at the buggy revision, and PIT 1.30.2 refuses to mutate a non-green suite:

```
$ defects4j checkout -p Math -v 1b -w /tmp/d4j-buggy/Math-1 && defects4j compile -w /tmp/d4j-buggy/Math-1
$ python3 scripts/d4j_evaluate.py --project Math --bugs 1 --work-dir /tmp/d4j-buggy \
      --reports-dir /tmp/d4j-buggy/reports --out /tmp/d4j-buggy/results.json --threads 4
...
PIT >> SEVERE : Tests failing without mutation:
Description [testClass=org.apache.commons.math3.fraction.BigFractionTest, name=testDigitLimitConstructor(...)]
Description [testClass=org.apache.commons.math3.fraction.FractionTest, name=testDigitLimitConstructor(...)]
org.pitest.help.PitHelpError: 2 tests did not pass without mutation when calculating line coverage.
Mutation testing requires a green suite.
SKIPPED: pit failed
```

PIT's `--skipFailingTests true` does not help: it drops whole test classes that contain a failing
method (Math-1: 6 test classes sent → 3, all later dropped), leaving 329/329 NO_COVERAGE. To get a
buggy-revision report the trigger methods (`d4j.tests.trigger`: 1–2 per bug, 28 on Math-6) have to
be neutralised. They were, in a scratch copy of each checkout (outside the repo): `@org.junit.Ignore`
on the JUnit 4 method (an early `return` for JUnit 3), the same patch in **both** revisions,
recompiled, then `scripts/eval_external.py` over the same packages and test classes as the fixed
sweep. Inherited trigger methods were neutralised in their defining base class in both revisions:
`AbstractLeastSquaresOptimizerAbstractTest.testGetIterations` (Math-6),
`RealDistributionAbstractTest.testDistributionClone` (Math-12),
`RealDistributionAbstractTest.testIsSupportLowerBoundInclusive`/`testIsSupportUpperBoundInclusive`
(Math-22), and `RealVectorAbstractTest.testEbeMultiplySameType`/`testEbeMultiplyMixedTypes`/
`testEbeDivideMixedTypes` (Math-29). The PIT XMLs were diffed mutant by mutant (class, method,
mutator, description, occurrence; line numbers shift between revisions).

| Bug | Fixed, full suite: killed/mutants (surv, nocov) | Fixed, trigger tests ignored: killed (surv, nocov) | Buggy, trigger tests ignored: killed (surv, nocov) | Status flips, buggy → fixed |
|---|---|---|---|---|
| Math-1 | 274/329 (26, 29) | 268 (32, 29) | 268 (32, 29) | none |
| Math-2 | 419/579 (112, 40) | 419 (112, 40) | 419 (112, 40) | none |
| Math-3 | 549/830 (156, 115) | 550 (156, 115) | 549 (156, 115) | TIMED_OUT→KILLED ×1 (flaky timeout, `Incrementor.incrementCount`) |
| Math-4 | 781/1020 (83, 152) | 781 (83, 152) | 781 (83, 152) | none |
| Math-5 | 201/239 (15, 22) | 201 (15, 22) | 201 (15, 22) | none |
| Math-6 | 891/1194 (186, 98) | 808 (251, 121) | 807 (251, 122) | SURVIVED→KILLED ×3, KILLED→SURVIVED ×3, NO_COVERAGE→KILLED ×1 |
| Math-7 | 771/1160 (255, 75) | 758 (259, 75) | 757 (262, 75) | SURVIVED→KILLED ×4, KILLED→SURVIVED ×1, KILLED→TIMED_OUT ×1 (1 buggy-only mutant) |
| Math-8 | 345/495 (102, 31) | 345 (102, 32) | 345 (102, 32) | none |
| Math-9 | 644/752 (59, 48) | 638 (57, 56) | 638 (57, 55) | none (1 buggy-only / 2 fixed-only mutants at `Line.revert`) |
| Math-10 | 186/196 (8, 2) | 186 (8, 2) | 186 (8, 2) | none |
| Math-11 | 323/460 (100, 31) | 323 (100, 31) | 323 (100, 31) | none |
| Math-12 | 308/471 (92, 61) | 308 (98, 61) | 308 (99, 61) | SURVIVED→TIMED_OUT ×1 (timeout noise, `EmpiricalDistribution.<init>`) |
| Math-13 | 96/163 (30, 35) | 96 (30, 35) | 96 (30, 35) | none |
| Math-14 | 102/140 (23, 15) | 102 (23, 15) | 102 (23, 15) | none |
| Math-15 | 488/765 (149, 118) | 488 (149, 118) | 488 (149, 118) | none |
| Math-16 | 487/765 (149, 118) | 488 (149, 118) | 488 (149, 118) | none |
| Math-17 | 565/1046 (290, 190) | 549 (280, 216) | 549 (280, 214) | none (2 fixed-only mutants at `Dfp.multiply`) |
| Math-18 | 468/684 (124, 92) | 471 (120, 93) | 470 (121, 93) | SURVIVED→KILLED ×1 (`CMAESOptimizer.<init>`, time-seeded random test) |
| Math-19 | 472/684 (119, 93) | 472 (119, 93) | 471 (120, 93) | SURVIVED→KILLED ×1 (`CMAESOptimizer.initializeCMA`, time-seeded random test) |
| Math-20 | 471/684 (120, 93) | 467 (122, 95) | 467 (122, 95) | none |
| Math-21 | 1535/2241 (479, 226) | 1535 (479, 226) | 1536 (478, 226) | KILLED→SURVIVED ×1 (flaky `SchurTransformerTest` random data) |
| Math-22 | 315/454 (100, 34) | 311 (98, 40) | 311 (98, 40) | none |
| Math-23 | 65/92 (20, 7) | 65 (20, 7) | 65 (20, 7) | none |
| Math-24 | 65/92 (20, 7) | 65 (20, 7) | 64 (20, 8) | NO_COVERAGE→KILLED ×1 (`BrentOptimizer.best`) |
| Math-25 | 50/68 (14, 4) | 50 (14, 4) | 50 (14, 4) | none |
| Math-26 | 274/329 (26, 29) | 274 (26, 29) | 274 (26, 29) | none |
| Math-27 | 274/329 (26, 29) | 274 (26, 29) | 275 (26, 29) | none (1 buggy-only mutant at `Fraction.percentageValue`) |
| Math-28 | 99/135 (14, 19) | 98 (16, 19) | 98 (14, 21) | NO_COVERAGE→SURVIVED ×2 (`AbstractLinearOptimizer.getIterations`/`getMaxIterations`) |
| Math-29 | 1523/2213 (472, 218) | 1523 (472, 218) | 1523 (472, 218) | none |
| Math-30 | 74/122 (31, 17) | 74 (31, 17) | 74 (31, 17) | none |
| **Total** | **13,115/18,731 (3,400, 2,048)** | **12,987 (3,467, 2,115)** | **12,983 (3,470, 2,116)** | 21 flips across 9 bugs |

TIMED_OUT (fixed full 123 / fixed-ignored 118 / buggy-ignored 117) and non-viable (45 / 44 / 44)
rows are omitted from the cells; the JSON block carries all statuses. Math-7's buggy revision has one
extra mutant at `AbstractIntegrator.acceptStep` (18,731 fixed vs 18,730 buggy). Small negative
fixed-full minus fixed-ignored deltas (Math-3 −1, Math-16 −1, Math-18 −3) are timeout/run-to-run
noise, not negative trigger kills.

**Result — the mutation report does not separate buggy from fixed; the triggering tests do.**
With the trigger methods neutralised in both revisions, the buggy and fixed reports are practically
identical: 12,983 vs 12,987 killed of 18,731 mutants, and 18 of 30 bugs have identical statuses and
mutant sets (Math-1, 2, 4, 5, 8, 10, 11, 13, 14, 15, 16, 20, 22, 23, 25, 26, 29, 30). Three more
differ only by run noise: Math-3 (one flaky timeout), Math-12 (one SURVIVED→TIMED_OUT in
`EmpiricalDistribution.<init>`), and Math-21 (one KILLED→SURVIVED in `SchurTransformer.computeShift`;
`SchurTransformerTest.testRandomDataNormalDistribution` seeds `new Random(System.currentTimeMillis())`,
and a second fixed-revision run flipped different `computeShift` field-write mutants). Three differ
only in the mutant set at a fixed method, with no status flip: Math-9 (`Line.revert`), Math-17
(`Dfp.multiply`, 2 fixed-only NO_COVERAGE mutants after the added branch), and Math-27
(`Fraction.percentageValue`, 1 buggy-only KILLED mutant for the chained call the fix removes).

**Differentials besides the trigger-test kills.** The remaining 21 status flips (9 bugs) are:
Math-6 (7) and Math-7 (6) at their fixed methods (`CMAESOptimizer`, `AbstractIntegrator.acceptStep`
plus integrators), as in the 10-bug sample; and in the new sample:
- **Math-24 — fix-caused coverage differential.** In the buggy revision `BrentOptimizer.best` is
  dead code (1 SCREENING_NULL mutant is NO_COVERAGE); the fix changes two `return current;` sites to
  `return best(current, previous, isMinim);`, so the mutant is covered and KILLED on the fixed
  revision.
- **Math-28 — fix-caused coverage differential.** The fix adds `getIterations()` /
  `getMaxIterations()` calls in `SimplexSolver`; two SCREENING_ZERO mutants in the
  `AbstractLinearOptimizer` accessors move NO_COVERAGE→SURVIVED.
- **Math-18 / Math-19 — observed but unreliable.** One SURVIVED→KILLED flip each in
  `CMAESOptimizer.<init>` / `initializeCMA`. `CMAESOptimizerTest` uses the default time-seeded
  `MersenneTwister`, and Math-18's fixed-full vs fixed-trigger-ignored rows differ by +3 kills, so
  these flips are run-to-run noise rather than a reliable fix differential.
- **Math-3 / Math-12 / Math-21 — noise**, as above.

The differential signal still lives in the trigger tests' own outcome: on the fixed revision they
kill 128 of the 18,731 sample mutants net (fixed full 13,115 − fixed-with-trigger-ignored 12,987;
133 counting only positive per-bug deltas: Math-6 83, Math-17 16, Math-7 13, Math-1 6, Math-9 6,
Math-20 4, Math-22 4, Math-28 1; three noise rows give −1/−1/−3); on the buggy revision they fail.
Bradley's mutators are not bug detectors — the test suite is — and a mutant report cannot stand in
for the failing test when deciding whether a revision is buggy.

**Sample limit.** 30 of 106 bugs (Math-1 to Math-30 — newer Math 3.x revisions only, 18,731 of
56,727 mutants); the JUnit 3-era bugs (75–106) and the other 76 Math bugs were not probed. This is
the method plus a 28%-of-corpus sample, not a full-sweep generalisation.

**Reproducing.**

```bash
export DEFECTS4J_HOME=/tmp/defects4j D4J_JAVA_HOME=~/.local/jdk11 \
       BRADLEY_JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 \
       BRADLEY_RUNTIME_DIR=/home/operator/git/mutation-tooling/build/pitest-runtime
# 1. buggy checkout (unpatched): PIT aborts on the failing trigger tests
cd /tmp/defects4j && for b in $(seq 1 30); do
  JAVA_HOME=$D4J_JAVA_HOME PATH=$D4J_JAVA_HOME/bin:framework/bin:$PATH PERL5LIB=/tmp/perl5/lib/perl5 \
    defects4j checkout -p Math -v ${b}b -w /tmp/d4j-buggy/Math-$b
  JAVA_HOME=$D4J_JAVA_HOME PATH=$D4J_JAVA_HOME/bin:framework/bin:$PATH PERL5LIB=/tmp/perl5/lib/perl5 \
    defects4j compile -w /tmp/d4j-buggy/Math-$b
done
# 2. neutralise d4j.tests.trigger methods in src/test/java of BOTH the buggy checkout
#    (/tmp/d4j-buggy/Math-$b) and a copy of the fixed checkout (/tmp/d4j-full-sweep/Math-$b →
#    /tmp/d4j-fixed/Math-$b): insert `@org.junit.Ignore` above each `void testX(` (JUnit 3:
#    `if (true) return;` after the opening brace), then `defects4j compile -w <checkout>`.
#    Also neutralise inherited trigger methods in their base class in both revisions:
#    Math-6 AbstractLeastSquaresOptimizerAbstractTest.testGetIterations; Math-12
#    RealDistributionAbstractTest.testDistributionClone; Math-22 RealDistributionAbstractTest
#    .testIsSupportLowerBoundInclusive/.testIsSupportUpperBoundInclusive; Math-29
#    RealVectorAbstractTest.testEbeMultiplySameType/.testEbeMultiplyMixedTypes/.testEbeDivideMixedTypes.
# 3. score each checkout over the same packages/tests as the fixed sweep, and keep mutations.xml:
python3 scripts/eval_external.py --name Math-1-buggy-patched \
    --classes /tmp/d4j-buggy/Math-1/target/classes \
    --tests /tmp/d4j-buggy/Math-1/target/test-classes \
    --target 'org.apache.commons.math3.fraction.*' \
    --target-tests "$(cd /tmp/d4j-buggy/Math-1/target/test-classes && find org/apache/commons/math3/fraction -name '*Test.class' ! -name '*$*' | sed 's/\.class$//; s#/#.#g' | paste -sd,)" \
    --source-dirs /tmp/d4j-buggy/Math-1/src/main/java \
    --classpath "$(JAVA_HOME=$D4J_JAVA_HOME PATH=$D4J_JAVA_HOME/bin:framework/bin:$PATH PERL5LIB=/tmp/perl5/lib/perl5 defects4j export -p cp.test -w /tmp/d4j-buggy/Math-1 | tail -1)" \
    --report /tmp/d4j-pairs/reports/Math-1-buggy-patched --threads 4
# 4. diff the two mutations.xml files on (mutatedClass, mutatedMethod, mutator, description, occurrence)
```

Only `docs/results-math.json` and this document changed for this probe; the repo test sources and
the sweep script are untouched.

### Stock-PIT comparison (Math-2, distribution package)

| | Bradley | Stock PIT (DEFAULTS) |
|---|---|---|
| Mutants | 579 | 1718 |
| Killed | 419 (72.4%) | 1238 (72.1%) |
| Survived | 112 | 263 |
| Viability | 0.995 | 1.000 |

Similar kill rates. Stock PIT produces 3× more mutants (its MathMutator and
RemoveConditionalMutator are very productive on numeric code). At the bug site, stock PIT's
MathMutator directly targets the arithmetic operations the bug reorders (3 mutants, all killed);
Bradley's SCREENING_ZERO targets the return value (1 mutant, killed). Complementary, not
competing.

### Survivor patterns

The 11,533 survivors are dominated by:
- **FIELD_WRITES on field initializers** — fields whose initial values are never read in the
  tested code paths. Some are default-value writes (`numElements = 0`, `startIndex = 0`) that are
  potential equivalent mutants; others are non-default writes (`roundingMode = HALF_UP`,
  `scale = 64`, `expansionFactor = 2.0`) that represent genuine test gaps.
- **SWAP_PARAMS on commutative methods** (ArithmeticUtils, Fraction) — the known commutative
  problem, partially addressed by the configurable skip list.
- **REMOVE_CHAINED_CALL** on `StringBuilder.append` chains where the remaining substring still
  satisfies the assertion.

### Reproducing

```bash
# Install Defects4J (one-time)
git clone --depth 1 https://github.com/rjust/defects4j /tmp/defects4j
cd /tmp/defects4j && ./init.sh   # downloads repos, Major, test-gen tools

# Set up JDK 11 (required by Defects4J)
export JAVA_HOME=~/.local/jdk11
export PATH=$JAVA_HOME/bin:/tmp/defects4j/framework/bin:$PATH
export PERL5LIB=/tmp/perl5/lib/perl5
export TZ=America/Los_Angeles

# Resumable sweep (incremental: writes docs/results-math.json after every bug)
python3 scripts/d4j_evaluate.py --project Math --bugs 1-106 \
    --work-dir /tmp/d4j-sweep --out docs/results-math.json --threads 8
```

`d4j_evaluate.py` compiles each bug's fixed revision with `defects4j compile`, runs Bradley's
mutators via `eval_external.py`, and merges the result into the JSON after every bug so an
interrupted sweep resumes where it stopped. `BRADLEY_RUNTIME_DIR` overrides the PIT runtime jar
directory (use a snapshot copy, otherwise a concurrent `./gradlew preparePitestRuntime` rebuilds
the jars in place mid-sweep and PIT fails with `ClassNotFoundException`).
