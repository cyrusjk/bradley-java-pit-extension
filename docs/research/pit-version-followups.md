# PIT version compatibility — follow-ups

**Date:** 2026-12-17. **Coded against:** PIT 1.30.2 (`pinnedPitestVersion`); CI matrix 1.30.2 + 1.29.10.
**Latest available:** PIT 1.31.0 (2026-12-14; requires Java 17 to run).

Open items to check against the PIT version we build and test against (1.30.2), the version we
publish, and the next PIT release (1.31.0). Each item says what was verified, on what evidence,
and what remains.

## 1. Lowest PIT version supported — measured 1.25.2

Measured by running the build with `-PpitestVersion=<v>` on JDK 25 (2026-12-17):

| PIT | `compileJava` | `test` | `verify` | Result |
|---|---|---|---|---|
| ≤ 1.24.1 | fails | — | — | `ResultCollector` switch: `DetectionStatus.EQUIVALENT` absent (added 1.25.0); `HistoryParams.data()` also absent |
| 1.25.0 | fails | — | — | `ReuseHistoryFactory`: `HistoryParams.data()` absent (added 1.25.1) |
| 1.25.1 | ok | ok | fails | `checkConfig` / `checkAccessPath`: `Unknown listener requested in bradley` — `SettingsFactory.matchesOutputFormat` required `provides() == LEGACY_MODE` until 1.25.2 (#1475) |
| **1.25.2** | ok | ok | **ok** (3m 1s) | **lowest supported** |
| 1.30.2 | ok | ok | ok (CI) | pinned default |
| 1.31.0 | ok | ok | ok on JDK 25 (see §3) | Java 17+ runtime only; not valid on the JDK 11 leg |

Notes:

- `verify` at a non-pinned PIT skips `checkDogfood` (gated to `pitestVersion == 1.30.2` and JDK 25
  because the committed baseline is version-bound); the floor was not dogfood-tested.
- 1.29.10 is the mislabelled release named in the 1.30.0 notes: its sources differ from 1.25.9
  only in `FeatureParser` (the comma-separated parameter change, #1494). It is the CI matrix's
  "one older", not the floor.
- To publish the floor: add 1.25.2 to the CI matrix (both JDK legs work; 1.25.2 ships Java 11
  bytecode and runs on JDK 25), update `docs/user/getting-started.md` (Requirements),
  `docs/agent/PLAN.md` §3.2 (`PIT version range`), and the claims register if the range becomes
  a public claim. Do not state a floor in user docs before a CI leg covers it.

## 2. Verifications against the coded-against version (1.30.2)

### 2.1 #1494 — comma-separated feature parameters

PIT 1.30.2's `FeatureParser` accepts parameters separated by whitespace, commas or both
(`FeatureParser.java`: separator pattern `^[\s,]+|[\s,]+$`). But the command-line parser still
splits the `--features` value on commas (`pitest-command-line` `OptionsParser`:
`withValuesSeparatedBy(',')`) before `FeatureParser` sees it.

Verified 2026-12-17 with `info.solidsoft.pitest` 1.19.0 + PIT 1.30.2:
`+bradley(explainConsole[true], explainPath[build/explain.jsonl])` fails with
`RuntimeException: Could not parse explainPath[build/explain.jsonl]) should start with + or -`.

To do: re-check the invocation paths where features arrive as a list instead of a `--features`
string (Maven plugin `<features>` list); the docs warning (`docs/user/usage.md` "Precedence",
`docs/user/getting-started.md`) is still true for the CLI and Gradle plugin. Qualify the wording
per path, and add a smoke test if any path is expected to accept commas.

### 2.2 Output-format selection and feature activation

`SettingsFactory.matchesOutputFormat` drops the `LEGACY_MODE` requirement in 1.25.2 (#1475), and
1.30.2 lets output formats be activated by name and by feature (#1507). Verify under 1.30.2 that
both `--outputFormats bradley` and `+bradley` select the listener, and that the docs statement
("`--outputFormats bradley` is what selects Bradley's listener") is the whole truth for both
invocation paths. Fixtures `checkConfig` / `checkAccessPath` exercise the output-format path.

### 2.3 `DetectionStatus.EQUIVALENT`

`DetectionStatus.EQUIVALENT` exists in 1.30.2 (added 1.25.0) but no core PIT source sets it
(grep of PIT 1.30.2 sources: only the enum constant). The docs say "PIT proved the mutant
behaviourally identical to the original" (`docs/user/interpreting-the-report.md`) and annotations.md
treats it as an existing status. Re-verify who can produce `EQUIVALENT` in 1.30.2 (an external
plugin only?), whether Bradley can ever emit it, and correct the wording if PIT core does not.

### 2.4 History SPI and the DESIGN SPI notes

Bradley implements `History`/`HistoryFactory`/`HistoryParams` (`ReuseHistoryFactory`). 1.23.0
moved default history analysis to a plugin, 1.25.0 made history available to interceptors, and
1.25.1 made report options available to history plugins (the `HistoryParams.data()` we use).
Re-verify under 1.30.2: `data()` semantics, the reuse path when PIT's default history is present
or absent, and the DESIGN §3/§10 notes marked "verified 1.30.2 / 1.29.10" (`TestPrioritiser`,
mutator discovery). No source change in these classes between 1.30.2 and 1.31.0.

### 2.5 `TIMED_OUT` and `numberOfTestsRun`

PIT 1.25.5 changed single-threaded mutant timeout detection. Re-check on 1.30.2 whether a
`TIMED_OUT` result still persists `numberOfTestsRun: 0` (the vetting finding), and whether the
timeout window is recoverable from the run summary, before treating timeout counts as a mutator
signal. Check 1.31.0 for the same property.

### 2.6 PIT declaration in the published POM

`build.gradle` declares `pitest` and `pitest-entry` as `implementation`, so the published POM
carries them at `runtime` scope and pins 1.30.2 into a consumer's `pitest` configuration (verified:
a consumer on `pitestVersion = '1.29.10'` resolved `pitest`/`pitest-entry` 1.30.2 alongside
`pitest-command-line` 1.29.10). Switch both to `compileOnly` (plus `testImplementation`), keep
`slf4j-api` runtime, and cut a new version; a PIT version floor is only meaningful once the POM
does not force PIT at all.

## 3. Aspects to consider against the latest version (1.31.0)

Release notes 1.31.0 + source diff 1.30.2 → 1.31.0 (5 files in `pitest`, 13 in `pitest-entry`,
all outside the classes Bradley imports):

| Aspect | Detail | Why it matters | Action |
|---|---|---|---|
| Java runtime floor | release note: "Java 17 is now the minimum runtime version"; bytecode release 11 → 16 (class major 55 → 60, built with JDK 17); ASM stays 9.11 | the JDK 11 leg cannot run 1.31.0; Bradley's own target stays Java 11 | decide support policy (1.30.2 for Java 11, 1.31+ for Java 17+); make CI legs conditional |
| Unix-domain-socket transport | `MutationTestMinion`, `CoverageMinion`, `MutationTestProcess`, `WrappingProcess`, `SocketFinder`, `CommunicationThread`, `SocketReadingCallable` move from TCP loopback to a UDS path | no Bradley API use, but harness/scripts and any consumer environment must support UDS; check OS coverage (Windows) | verify on 1.31 (jdk 25); check `scripts/eval_external.py` for socket/port assumptions |
| Pluggable coverage generators | new `CoverageGeneratorFactory` / `CoverageGeneratorArguments` SPI; `PluginServices.findCoverageGenerators()`; `SettingsFactory.createCoverageGenerator` selects one via `FeatureSelector` (throws if more than one is enabled) | the default generator path is unchanged; check feature-name collisions and that Bradley's listener still receives the coverage database/`TestInfo` it reads | verify run + a coverage-feature smoke if a second generator exists |
| Defensive-copy filter (#1519) | `UnmodifiableCollections` now filters `Arrays.copyOf` / `List.copyOf` / `Set.copyOf` | PIT's default mutant set changes vs 1.30.2 — comparative baselines must be keyed by PIT version; Bradley's mutators are unaffected | record PIT version beside any PIT-defaults baseline or comparison |
| Jackson CVE-2026-110879 (#1510) | dependency bump in PIT | vetting runtime classpath changes | regenerate the dependency snapshot; no API impact |
| Ant `classPathFile` (#1515) | new Ant task option | not used | none |
| Source compatibility | none of the classes Bradley imports changed source between 1.30.2 and 1.31.0; `FeatureParser`, `FeatureSelector`, `History*`, `ListenerArguments`, `ReportOptions`, `DetectionStatus`, `MutationDetails` unchanged | low risk, but binary compatibility is not the same as service-loader wiring (`PluginServices`/`SettingsFactory` changed) | the 1.31.0 run below is the check |

Local run 2026-12-17: `./gradlew test verify -PpitestVersion=1.31.0 -Pjdk=25` → **green on JDK 25**
(unit tests + all non-dogfood gates). Not run: `-Pjdk=11` (PIT 1.31 requires Java 17), and
`checkDogfood` (skipped at a non-pinned PIT).

## 4. Commands

```bash
export JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
./gradlew test verify -PpitestVersion=1.25.2 -Pjdk=25   # floor probe
./gradlew test verify -PpitestVersion=1.30.2 -Pjdk=25   # pinned default
./gradlew test verify -PpitestVersion=1.31.0 -Pjdk=25   # latest (Java 17+ only)
./gradlew verify -PpitestVersion=1.25.2 -Pjdk=11        # only if a JDK 11 toolchain is installed
```

`checkDogfood` runs only at the pinned PIT (1.30.2) + JDK 25; it is not part of any probe above.
