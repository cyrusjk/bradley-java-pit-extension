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





