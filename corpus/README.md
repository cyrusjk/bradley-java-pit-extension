# corpus

Fixture projects whose PIT output is captured as sorted text and committed. The capture is the
regression net: any change in mutant count, status or position must be explained.

## Verified invocation paths (PIT 1.30.2, Gradle 9.9.3, Temurin 25)

| path | works | notes |
|---|---|---|
| `info.solidsoft.pitest` 1.19.0 via `plugins {}` | yes — 3 mutants, 3 killed | configuration-cache compatible (added in 1.19.0-rc.2); resolves **only from the Gradle Plugin Portal** — absent from Maven Central, which stops at 1.15.0, so a `buildscript { classpath }` with only `mavenCentral()` cannot see it |
| `pitest-command-line` 1.30.2 via plain `java -cp` | yes — 3 mutants, 3 killed | needs `commons-text`, `commons-lang3`, the junit5 plugin and junit-platform on the classpath; `--classPath` takes **one path per flag**, a `:`-joined string is parsed as one nonexistent element and reports "Created 0 mutation test units" |
| `pitest-maven` | not yet tried | the Maven fixture needs it |

## The trap that caught both paths

A fixture whose classes sit in the **default package** yields `2 tests examined` → `Ran 0 tests` →
every mutant `NO_COVERAGE` → "Generated 3 Killed 0" **and exit code 0**. It looks like a fixture with
no test coverage, not like a broken invocation. Package your fixtures.

Second trap, same family: in `mutations.xml`, `status` is an **attribute**
(`<mutation detected="true" status="KILLED">`), not an element. Reading it with `findtext("status")`
returns `None` for every mutant, which serialises as an empty-status baseline that validates cleanly.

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
