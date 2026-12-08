# corpus

Fixture projects whose PIT output is captured as sorted text and committed. The capture is the
regression net: any change in mutant count, status or position must be explained.

## Verified invocation paths (PIT 1.30.2, Gradle 9.9.3, Temurin 25)

| path | works | notes |
|---|---|---|
| `info.solidsoft.pitest` 1.19.0 via `plugins {}` | yes — 3 mutants, 3 killed | configuration-cache compatible (added in 1.19.0-rc.2); resolves **only from the Gradle Plugin Portal** — absent from Maven Central, which stops at 1.15.0, so a `buildscript { classpath }` with only `mavenCentral()` cannot see it |
| `pitest-command-line` 1.30.2 via plain `java -cp` | yes — 3 mutants, 3 killed | needs `commons-text`, `commons-lang3`, the junit5 plugin and junit-platform on the classpath; `--classPath` takes **one path per flag**, a `:`-joined string is parsed as one nonexistent element and reports "Created 0 mutation test units" |
| `pitest-maven` | not yet tried | the Maven fixture needs it |

## Using it

```
./gradlew preparePitestRuntime      # resolve the CLI runtime into build/pitest-runtime
python3 scripts/corpus.py capture fixture-modern   # (re)write expected.txt — a deliberate change
python3 scripts/corpus.py check   fixture-modern fixture-shaped   # what ./gradlew verify runs
```

Captures are sorted text: `status <TAB> class.method <TAB> line <TAB> mutator <TAB> description`.
Sorted so that output order cannot create phantom drift; positional churn is *not* hidden — adding a
method above another moves its `size` mutant from line 32 to 36, and the diff says so.

Three ways it goes red, all exercised:

| change | result |
|---|---|
| fixture source gains a method | `DRIFT (9 expected, 11 captured)` + the two new `NO_COVERAGE` lines and the shifted line numbers |
| fixture source changes arithmetic | PIT refuses first: *"Mutation testing requires a green suite"* — the suite is the fixture's own, and it is checked before a baseline exists |
| `expected.txt` edited by hand | diff, exit 1 |

## The trap that caught both paths

A fixture whose classes sit in the **default package** yields `2 tests examined` → `Ran 0 tests` →
every mutant `NO_COVERAGE` → "Generated 3 Killed 0" **and exit code 0**. It looks like a fixture with
no test coverage, not like a broken invocation. Package your fixtures.

Second trap, same family: in `mutations.xml`, `status` is an **attribute**
(`<mutation detected="true" status="KILLED">`), not an element. Reading it with `findtext("status")`
returns `None` for every mutant, which serialises as an empty-status baseline that validates cleanly.

Third trap, found while wiring this: `--targetClasses '*'` is rejected — PIT decides the filter would
match its own jars and refuses to mutate itself. The filter must be the fixture's own package prefix,
which `corpus.py` derives from the sources rather than hard-coding.

Capture rules, therefore: fail the capture if any status is `NO_COVERAGE` unless the fixture declares
that it has uncovered code, and fail if a status is empty.

## Why the Gradle plugin is used as-is, and never forked

The plugin is build-time plumbing, not product surface: nothing we ship depends on it, and it is one of
several ways a user invokes PIT. Forking it would mean owning Gradle-internals compatibility for ever
in exchange for no product benefit — and the compatibility treadmill is real (it took until 1.19.0-rc.2
to get configuration-cache support).

What it can do is enough for our matrix, verified in its README:

- any PIT plugin joins PIT's classpath with `dependencies { pitest 'group:artifact:version' }` — so a
  fixture can load *our* jar and prove our mutator id appears;
- `pitestVersion` overrides the PIT version the plugin defaults to;
- `features`, `outputFormats`, `timestampedReports = false` give a deterministic report path.

Where it is deliberately **not** used: this repository's own `build.gradle`. It resolves only from the
Gradle Plugin Portal, so a mirror-only or `--offline` build of the product would fail on a dependency
that has nothing to do with the product. Our own build drives PIT directly; the fixtures use the plugin,
because that is the path a user takes.

## Our own operators in the corpus

Two fixtures run our operators through PIT's command line, one id each:
`fixture-operator` (`bradley.REMOVE_STREAM_FILTER`) and `fixture-operator-strict`
(`bradley.REMOVE_STREAM_FILTER_STRICT`). The id is chosen in the fixture's `pitest.conf`
(`mutators=`), and `preparePitestRuntime` copies the plugin jar into `build/pitest-runtime` so both
the tool classpath and the minion `--classPath` can see it. The permutation operators follow the same
pattern in `fixture-swap-params` (`bradley.SWAP_PARAMS`) and `fixture-swap-all-match`
(`bradley.SWAP_ALL_MATCH`), and the chained-call operator in `fixture-chained-call`
(`bradley.REMOVE_CHAINED_CALL`) whose `StringBuilder.append` is owner-typed. The chained operator
shares the removal family's swap/strict split: the swap id streams, `REMOVE_CHAINED_CALL_STRICT`
buffers to delete the argument expression.

**One id per fixture.** Each fixture selects a single operator, so its baseline records exactly that
operator's mutants. Buffering operators — the `_STRICT` removals (which delete the argument expression)
and `SWAP_PARAMS` (which compares the two argument expressions for the `f(x, x)` no-op refusal) — once
could not share a run: PIT decorates each mutator with its own instruction counter, and a buffering
mutator's method replay was counted again, so the id recorded at discovery no longer matched at
rewrite. The self-counted instruction index (`AbstractFrameMutator.register`) removed that limit —
every mutator registers at its own index, so buffering operators now share a run. Fixtures stay
one-id-per-fixture purely to keep each baseline attributable to a single operator.

The family alias `bradley.REMOVE_STREAM_STAGE` selects only the swap forms because the `_STRICT` forms
are a different, opt-in semantic (they also delete the argument expression), not because they cannot
share a run.

The argument-count operators (`REMOVE_LAST_VARARG`, `ADD_LAST_VARARG`) are two fixtures —
`fixture-vararg-remove` and `fixture-vararg-add`, one id each — rather than one shared fixture. Each
baseline is three KILLED mutants (reference varargs, primitive varargs, an explicit trailing array
literal) with the scalar and by-reference noise sites absent.
