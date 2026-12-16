# Usage

Everything Bradley configures is a **closed surface**: a parameter, config key or annotation
member that is not listed here does not exist, and an unknown key or parameter fails the run
loudly rather than being ignored.

## Precedence

- **Feature parameters vs config vs defaults:** feature parameter > selected profile >
  `configPath` file > shipped default.
- **Annotations:** config > annotation > default. Every annotation is inert when absent.

The `bradley` feature is **on by default** when the `bradley` output format is selected. Most of
its parameters are optional paths or switches; a run with none of them is valid.

## Feature parameters (`+bradley(...)`)

Parameters are passed as `name[value]` pairs inside the feature's parentheses, **space-separated**
— PIT splits `--features` on commas, so do not put commas between parameters:

```bash
--features '+bradley(configPath[bradley.toml] historyPath[build/bradley/history.jsonl])'
```

| Parameter | Value | Default | Effect |
|---|---|---|---|
| `configPath` | path | none | TOML config file (see below). A missing or malformed file fails the run. |
| `explainConsole` | `true`/`false` | `true` | Print the effective-policy block (every switch and report key with its origin) to the console. |
| `explainPath` | path | unset | Write the JSONL explain trace (policy record + per-mutant provenance) here. |
| `explainDisabled` | `true`/`false` | `false` | Skip writing the trace file, leaving a previous file untouched, without removing `explainPath`. |
| `historyPath` | path | unset | Append-only delta log — the single source of truth for results across runs; enables the Deltas tab and history bars. |
| `metricsPath` | path | unset | Append-only mutation-metrics file: one aggregate JSON line per run (score, per-status counts, duration, commit). |
| `metricsRetention` | `"N"` or `"Nd"` | unbounded | Keep the last N events or N days of the metrics series. |
| `coveragePath` | path | unset | Append-only per-class coverage series (one line per covered class per run). |
| `coverageRetention` | `"N"` or `"Nd"` | unbounded | Keep the last N events or N days of the coverage series. |
| `domainFailThreshold` | `domain=count[,domain=count]` | unset | Fail the run when a `@Domain`'s survivor count exceeds its threshold. |
| `excludeGlobs` | comma-separated globs | unset | Exclude matching mutation targets from every derived record (see [Exclusions](#exclusions)). |

Booleans must be exactly `true` or `false`; paths must not be blank. An invalid value fails when
the listener is created, before any mutation work.

## The `bradley.toml` config file

Point a run at it with `configPath`; absent keys take their shipped defaults (a key-with-defaults
model), so a one-key file changes only that key. Both `[section]` table headers and dotted keys
are accepted; `#` comments, booleans and quoted strings are supported. The parser refuses unknown
keys or tables, duplicates, wrong value types, negative integers and blank/unusable paths before
any mutation work, naming the key or line.

This is the **whole** config surface:

| Key | Type | Default | Effect |
|---|---|---|---|
| `report.sections.totals` | bool | `true` | Render `<section id="totals">` in `bradley-report.html`. |
| `report.sections.survivable` | bool | `true` | Render `<section id="survivable">` (acknowledged mutants, history bars). |
| `report.sections.history_bars` | bool | `true` | Render the per-run history-bar cells in the survivable section. |
| `report.output.path` | path | the run's `reportDir` | Directory for `baseline.jsonl`, `findings.jsonl`, `bradley.sarif`, `bradley-report.html`. Created if absent. |
| `report.output.sarif` | bool | `true` | Write `bradley.sarif`. |
| `report.output.report_file` | file name | `bradley-report.html` | HTML report file name (no directory). |
| `report.output.baseline_file` | file name | `baseline.jsonl` | Baseline file name. |
| `report.output.findings_file` | file name | `findings.jsonl` | Findings file name. |
| `report.output.sarif_file` | file name | `bradley.sarif` | SARIF file name. |
| `report.explain.console` | bool | `true` | Explain policy block on the console. |
| `report.explain.path` | path | unset — trace off | Explain trace output path. |
| `report.explain.disabled` | bool | `false` | Skip writing the trace file. |
| `history.path` | path | unset — no delta log | The `historyPath` parameter. |
| `metrics.path` | path | unset — no metrics series | The `metricsPath` parameter. |
| `metrics.retention` | `"N"` / `"Nd"` | unbounded | The `metricsRetention` parameter. |
| `coverage.path` | path | unset — no coverage series | The `coveragePath` parameter. |
| `coverage.retention` | `"N"` / `"Nd"` | unbounded | The `coverageRetention` parameter. |
| `domain.fail_threshold` | `domain=count[,domain=count]` | unset — no domain gating | The `domainFailThreshold` parameter. |
| `exclusions.globs` | comma-separated globs | unset — no exclusions | The `excludeGlobs` parameter. |
| `trends.score_target` | string | unset | Bradley-score target line on the Trends tab (a number written as a string, e.g. `"80"`). |
| `trends.coverage_target` | string | unset | Line-coverage target line on the Trends tab (e.g. `"75"`). |

Example:

```toml
# bradley.toml — --features +bradley(configPath[path/to/bradley.toml])

[report.sections]
totals = true
survivable = true
history_bars = true

[report.output]
path = "build/bradley"
sarif = true

[history]
path = "build/bradley/history.jsonl"

[coverage]
path = "build/bradley/coverage.jsonl"
retention = "30"

[exclusions]
globs = "com.example.Legacy*,com.example.Bar#toString"

[trends]
score_target = "80"
coverage_target = "75"
```

`trends.score_target` and `trends.coverage_target` must be non-blank strings — quote the number.

## Annotations

Bradley annotations are **test-side only** (test packages, test classes, test methods); none
belong in production code. All are `@Retention(CLASS)` (read from bytecode, not reflection).
Written on a test class and a method, the method's annotation overrides the class's.

| Annotation | Targets | Purpose | Members |
|---|---|---|---|
| `@Stake` | test class, test method | Weight the significance of an outcome involving this test. `CRITICAL` findings fail the run; `IGNORABLE` findings are excluded from the score; the level also sets the SARIF severity. | `level` (`IGNORABLE`/`NORMAL`/`IMPORTANT`/`CRITICAL`, default `NORMAL`), `mutators` (string ids), `text` |
| `@Survivable` | test class, test method | Acknowledge these mutations: their results (killed, survived or timed out) leave the run's totals and appear in the survivable report section instead. Never fails the run. | `mutators` (string ids), `text` |
| `@Domain` | test package, test class, test method (repeatable) | Label the capability the element covers (e.g. `"payments"`). A grouping fact: it does not scope discovery or exclude mutants. A mutant's domains are the union of its owning tests' labels. | `value` (open string) |
| `@Mutate` | test class, test method | **Experimental** (feature `bradley-scope`, on by default; disable with `--features -bradley-scope`). Narrow or widen the operators applied to the code the test covers. Policies from overlapping tests combine by union. | `operators` (string ids), `scope` (`NARROW` default, `WIDEN`) |

`mutators`/`operators` name operators by id as in [`docs/operators.md`](../operators.md) (e.g.
`bradley.SCREENING_ZERO`, `MATH`), validated against the run's configured operator set before any
mutation work; an unknown name fails the run naming the element and the valid set.

- `mutators`/`operators` **omitted** = applies to all operators; **explicitly empty** (`{}`) = applies
  to none (inert, and a warning is logged). For `@Stake` an explicitly empty list falls through
  to the class stake.
- `text` contextualises a finding; it never replaces the mutation's own description.

```java
@Domain("payments")
class PaymentFeeTest {

    @Test
    @Stake(level = StakeLevel.CRITICAL, mutators = {"bradley.SCREENING_ZERO"})
    @Survivable(text = "covered by the integration suite")
    void feeRoundsDown() {
        ...
    }
}
```

## Exclusions

`excludeGlobs` (or `exclusions.globs`) takes a comma-separated list of PIT `Glob` patterns — the
same vocabulary as PIT's `targetClasses`/`excludedClasses` (e.g. `*` wildcard, literal `$`,
leading `~` for a raw regex). A pattern matches the mutant's dotted class name (`com.example.Foo`)
or its `ClassName#methodName` address (`com.example.Foo#bar`).

An excluded mutant leaves **every** derived record — findings, results, baseline, delta log,
SARIF, totals, the domain threshold and the `CRITICAL` stake gate — and the reason (the first
matched pattern) is kept. The report's Exclusions section lists every configured pattern with its
match count, including zero-match patterns marked `matched nothing` (the stale-glob signal), then
the excluded mutants per pattern. An invalid pattern fails at listener creation naming the
pattern.

This is Bradley's per-mutant exclusion, with a recorded reason and visible counts. PIT's own
`excludedClasses`/`excludedMethods` remain the engine-level selection flags (those mutants are
never generated, and PIT's own totals stay unfiltered).

## `--explain`

`--explain` is the verbosity/explain surface on the `bradley` feature:

- **Console (on by default):** prints a `bradley explain — effective policy` block listing every
  explain switch and report key with its value and origin (`default`, `config <key>`,
  `parameter <name>`), then a trace line (`not configured` / `written` / `disabled`). Disable with
  `explainConsole[false]` or `report.explain.console = false`.
- **Trace file (off until a path is set):** `explainPath[path]` or `report.explain.path` writes a
  JSONL file. Its first line (`kind: "policy"`) repeats the policy record with origins; each
  following `kind: "mutant"` record carries the mutant key, location, description, status,
  killing test, access-path facts and classification (when present), `remediation:{action,reason}`,
  and the rules that decided its handling (`stake`, `acknowledgement`, `domain` — with the
  annotation origin and declaring element). Mutants excluded by glob are appended as
  `kind: "exclusion"` records naming the pattern and channel.
  Use `explainDisabled[true]` (or `report.explain.disabled = true`) to skip writing the file
  while keeping the configured path.
- Generation-time skip reasons (why a mutant was not produced) are not in the trace — they go to
  the run log on the SLF4J `bradley.pit.*` channels (the plugin ships the facade only; put a
  binding such as `slf4j-jdk14` on PIT's classpath to see them).

## Other features

| Feature | Default | Parameters | What it does |
|---|---|---|---|
| `bradley-reuse` | **off** | `verifyRate` in `0..1`, default `0` (off) | Incremental reuse: reuses unchanged mutants from PIT's history (`--historyInputLocation` / `--historyOutputLocation`), keyed on Bradley's content-addressed mutant identity. `verifyRate` re-runs that fraction of reused mutants and reports verdict changes on stderr; a bound of `1.0` re-runs everything. A missing or malformed prior degrades to "reuse nothing", never a wrong result. |
| `bradley-scope` | **on** | none | The experimental `@Mutate` engine-time seam. Disable with `--features -bradley-scope`. |

### Named mutation sets (`-Dbradley.mutatorSets`)

A sets file lets you name your own operator combinations and select them through PIT's own
`--mutators`:

```toml
# bradley-mutator-sets.toml — named by -Dbradley.mutatorSets=<path>
[sets]
FAST = "MATH,INVERT_NEGS"                 # PIT's own mutators
VETTING = "bradley.SCREENING,DEFAULTS"    # a Bradley family alias and a PIT group compose
```

A member can be any name in PIT's mutator registry — a mutator id, a PIT group
(`DEFAULTS`/`STRONGER`/`ALL`), a Bradley family alias (`bradley.SCREENING`,
`bradley.ENVIRONMENT`, `bradley.REMOVE_STREAM_STAGE`) or another set. Unknown members and cycles
fail loudly. The path is a JVM system property because `--mutators` resolves before the listener
exists.

### Environment profiles (`-Dbradley.profiles`)

A profiles file names complete run profiles (for a developer, pre-merge, CI, staging): a mutation
set plus the report/history/explain keys, selected by using the profile name in `--mutators`:

```toml
# bradley-profiles.toml — named by -Dbradley.profiles=<path>
[profiles.dev]
mutators = "FAST"
report.sections.totals = false
history.path = "build/bradley/dev-history.jsonl"

[profiles.ci]
mutators = "FAST,bradley.SCREENING"
report.output.path = "build/bradley/ci"
report.output.sarif_file = "ci.sarif"
```

Select with `--mutators ci`. At most one profile may be selected; precedence is
params > profile > `configPath` > default. The design record for sets and profiles is
[`docs/reporting.md`](../reporting.md) §4.1.
