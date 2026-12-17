# Getting started

## What Bradley is for

Bradley makes mutation testing with [PIT](https://pitest.org) answer the questions a developer,
engineer or tester actually has about their test suite:

- **Where is the suite thin?** 35 mutators in 11 families (stream, chain, swap,
  screening, env, predicate, vararg, reactive, field, akka, mutiny), the kinds of change that
  break real code but that common PIT mutators do not generate. See
  [`docs/mutators.md`](../mutators.md).
- **What should I do about a survivor?** Every finding carries a derived reviewer action (write a
  test, delete the code, mark equivalent, or nothing — not assertable in a unit test), computed
  from the mutant's status and an access-path classification of the code it mutates.
- **Is my suite getting better or worse?** A delta log and a coverage series over runs: what
  changed since the last run, what regressed, what was fixed, and trends against targets.
- **How does my team record intent?** Test-side annotations (`@Stake`, `@Survivable`, `@Domain`,
  `@Mutate`) and a closed TOML config surface, with one precedence chain for everything.

The product is the plugin suite; PIT remains the mutation engine. A run writes Bradley's own
report, data files and SARIF alongside whatever PIT output formats you ask for.

## Requirements

- **PIT 1.30.2** (the version Bradley pins; 1.29.10 is also tested in CI).
- **Java 11+** for the code being mutated — Bradley's bytecode targets Java 11.
- **JUnit 5** tests (via `pitest-junit5-plugin`). JUnit 3 suites are a known gap: the JUnit 5
  runtime plugin does not execute them, so those results read as zero or low coverage. See
  [`docs/research/G4-evaluation.md`](../research/G4-evaluation.md).
- For a Gradle build of Bradley itself: JDK 17+ to run Gradle 9 (see
  [`CONTRIBUTING.md`](../../CONTRIBUTING.md)).

## Adding Bradley to a project

Put the Bradley plugin jar on PIT's classpath and select the `bradley` output format. How you
add the jar depends on how you invoke PIT.

### Gradle (`info.solidsoft.pitest`)

The Gradle PIT plugin (1.19.0) gives you a `pitest` configuration; anything in it joins PIT's
classpath, so Bradley's mutators, features and listener are discovered by PIT with no other
wiring.

```groovy
plugins {
    id 'info.solidsoft.pitest' version '1.19.0'
}

dependencies {
    pitest 'io.github.cyrusjk:bradley:0.1.0-beta.1'  // the Bradley plugin jar
}

pitest {
    pitestVersion = '1.30.2'
    targetClasses = ['com.example.*']
    sourceDirs = ['src/main/java']
    outputFormats = ['bradley']             // selects Bradley's listener (and artifact set)
    timestampedReports = false              // deterministic report directory
    features = ['+bradley']                 // the bradley feature is on by default; pass params here
    mutators = ['bradley.SCREENING_ZERO']   // Bradley mutator ids; see docs/mutators.md
}
```

- Bradley is published to Maven Central as `io.github.cyrusjk:bradley`; the `info.solidsoft.pitest`
  Gradle plugin itself resolves only from the Gradle Plugin Portal.
- Parameters to a feature go inside its parentheses, space-separated: PIT splits `--features` on
  commas, so a comma between parameters breaks the parse.
  Example: `features = ['+bradley(configPath[bradley.toml] historyPath[build/bradley/history.jsonl])']`.
- The `features` list is also where you enable or disable Bradley's other features
  (`+bradley-reuse`, `-bradley-scope`); see [Usage](usage.md).

### PIT command line

On the PIT command line, pass Bradley's jar once on the tool classpath (`-cp`, with
`pitest-command-line`) and again on the minion classpath (one `--classPath` flag per path — a
`:`-joined string is parsed as one path and finds nothing), plus PIT's runtime dependencies
(`commons-text`, `commons-lang3`, the JUnit 5 plugin and JUnit Platform, `slf4j-api`).

```bash
java -cp "pitest-command-line.jar:bradley-<version>.jar:commons-text.jar:commons-lang3.jar:pitest-junit5-plugin.jar:junit-platform-launcher.jar:junit-jupiter-api.jar:junit-jupiter-engine.jar:junit-platform-engine.jar:slf4j-api.jar" \
  org.pitest.mutationtest.commandline.MutationCoverageReport \
  --reportDir build/reports/pitest \
  --targetClasses 'com.example.*' \
  --targetTests 'com.example.*Test' \
  --sourceDirs src/main/java \
  --outputFormats bradley \
  --timestampedReports false \
  --features '+bradley' \
  --mutators 'bradley.SCREENING_ZERO' \
  --classPath build/classes/java/main \
  --classPath build/classes/java/test \
  --classPath bradley-<version>.jar
```

`--outputFormats bradley` is what selects Bradley's listener. (`bradley,HTML` or `bradley,XML`
writes PIT's formats too — Bradley's own artifacts are written either way.)

### Building Bradley from source

To build and try Bradley from source:

```bash
git clone https://github.com/cyrusjk/bradley-java-pit-extension.git bradley && cd bradley
./gradlew build verify          # compile, unit tests, static analysis, gates
./gradlew preparePitestRuntime  # PIT runtime + the bradley jar in build/pitest-runtime
bash scripts/check_dogfood.sh   # Bradley's own mutators over its own leaf packages
```

## A first run

A run with no configuration at all is valid: the defaults are "absent = default", and the tests
run normally. When the `bradley` listener is selected, the run writes into PIT's report directory
(or `report.output.path` if configured):

| File | What it is |
|---|---|
| `bradley-report.html` | The human report: totals, Coverage / Deltas / Trends tabs, survivor taxonomy, exclusions, survivable section. |
| `findings.jsonl` | One JSON line per mutant, killed included: location, description, domains, acknowledgement, remediation. |
| `baseline.jsonl` | One JSON line per mutant (`h`, `op`, `d`, `s`, `t`, `l`, `ack`) plus per-class coverage fingerprints. |
| `bradley.sarif` | SARIF 2.1.0 for code-scanning tools: one result per non-killed mutant. |

Optional series files (`historyPath`, `coveragePath`, `metricsPath`) are off until a path is
given; the `--explain` trace file is off until `explainPath` is set.

Open `bradley-report.html` in a browser and start with [Interpreting the
report](interpreting-the-report.md). To add configuration, annotations or exclusions, see
[Usage](usage.md).
