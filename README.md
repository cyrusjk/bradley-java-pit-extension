# Bradley Java PIT extension

[![ci](https://github.com/cyrusjk/bradley-java-pit-extension/actions/workflows/ci.yml/badge.svg)](https://github.com/cyrusjk/bradley-java-pit-extension/actions/workflows/ci.yml)
[![License: Apache-2.0](https://img.shields.io/badge/license-Apache--2.0-blue.svg)](LICENSE)

A suite of [PIT](https://github.com/hcoles/pitest) plugins: mutators, framework awareness, scoping,
storage, reporting. No engine is written or forked — the engine is PIT, and the product is what
plugs into it. Design and rationale
live in [`docs/agent/DESIGN.md`](docs/agent/DESIGN.md), sequencing and gates in [`docs/agent/PLAN.md`](docs/agent/PLAN.md),
and how one work item is executed in [`docs/agent/PIPELINE.md`](docs/agent/PIPELINE.md).

**User documentation** — what Bradley is for, how to add it to a project and run it, and how to
read its report: [`docs/user/`](docs/user/README.md) —
[Getting started](docs/user/getting-started.md) ·
[How a run tests mutations](docs/user/how-mutation-testing-works.md) ·
[Usage](docs/user/usage.md) ·
[Interpreting the report](docs/user/interpreting-the-report.md).

## Capability — what works, what is partial, what is planned

| Capability | State | Evidence / notes |
|---|---|---|
| 35 mutators in 11 families (`stream`, `chain`, `swap`, `screening`, `env`, `predicate`, `vararg`, `reactive`, `field`, `akka`, `mutiny`) | **Shipped** | [`docs/mutators.md`](docs/mutators.md) (generated); each family regression-locked by a corpus fixture and committed mutant list |
| Mutant identity: semantic anchors, ordinal-within-line, reformatting-stable | **Shipped** | `bradley.pit.identity`; `:checkCorpus`, `:checkReuse` |
| History — delta log, transition computation, structural analyses (orphan tests, equivalence clusters, mutator-role matrix) | **Shipped** | `bradley.pit.history` / `baseline` |
| Incremental reuse on the C3 identity — dependency-closure keys, test fingerprints, coverage fingerprints, statistical self-verification (`verifyRate`) | **Shipped** | PIT `History`/`HistoryFactory` SPI; `:checkReuse`, `:checkCrossJdk` |
| Annotation-scoped policy — `@Mutate` (experimental, P7.4), `@Stake`, `@Survivable`, `@Domain` | **Shipped** (`@Mutate` experimental) | [`docs/annotations.md`](docs/annotations.md), [`docs/history/contracts/P7.4.md`](docs/history/contracts/P7.4.md) |
| Configuration — TOML `bradley.toml` (closed key set) and `--explain` (effective policy with origins) | **Shipped** | [`docs/reporting.md`](docs/reporting.md) §4.1; `:checkConfig`, `:checkExplain` |
| Reporting — `baseline.jsonl`, `findings.jsonl`, `bradley.sarif`, `bradley-report.html` | **Shipped** | `:checkReport`, `:checkConfig` |
| Long-term metrics series (per-run mutation line, per-class coverage line, separate retention) | **Shipped** | `:checkMetrics`, `:checkHistory` |
| PIT compatibility | **Shipped** — pinned 1.30.2, tested on 1.29.10 | CI matrix in [`.github/workflows/ci.yml`](.github/workflows/ci.yml); PIT 1.29.10 compiles, unit-tests and passes the gates |
| Java baseline | **Shipped** — bytecode targets Java 11 (`--release 11`), built and tested on Temurin 25 with a JDK 11 matrix leg | CI matrix |
| Equivalent-mutant precision | **Partial** — ~15% on jsoup, ≥54% on math-heavy code before the commutative skip list; the configurable `META-INF/bradley/commutative.txt` list shipped, user-defined commutative methods remain the gap | [`docs/research/G4-evaluation.md`](docs/research/G4-evaluation.md) |
| JUnit 3 test suites | **Partial** — the JUnit 5 runtime plugin does not execute JUnit 3 tests; 11 Defects4J Math bugs therefore show zero or low coverage | [`docs/research/G4-evaluation.md`](docs/research/G4-evaluation.md) |
| Kotlin and source attribution (SMAP rewriting, synthetic classification, name reconstruction) | **Planned, not started** — Phase 8, gated on the project being used on Kotlin code | [`docs/agent/PLAN.md`](docs/agent/PLAN.md) §5 |
| Named mutation sets — user sets files (`-Dbradley.mutatorSets`), selected through PIT's `--mutators` | **Shipped** (P8.4) | [`docs/reporting.md`](docs/reporting.md) §4.1; `:checkSets` |
| Per-environment profiles — profiles file (`-Dbradley.profiles`), selected through PIT's `--mutators` | **Shipped** (P8.5) | [`docs/reporting.md`](docs/reporting.md) §4.1; `:checkProfiles` |
| Accelerated runner / test prioritisation | **Not planned** — built only if measurement shows test execution dominating | [`docs/agent/PLAN.md`](docs/agent/PLAN.md) §5 (Phase 7) |
| Mutation engine | **Not a goal** — the engine is PIT | [`docs/agent/DESIGN.md`](docs/agent/DESIGN.md) §1 |

The unit-test count, mutator count and package count are declared in
[`docs/claims.md`](docs/claims.md) and enforced by `:checkClaims`. Eleven mutator families, 35
mutators; the mutator list is generated, not hand-written: see `docs/mutators.md`.

## Quick start

Requires a JDK 17+ to run Gradle 9 (tested on Temurin 25) and a JDK 11+ for the code being mutated
(the plugin's own bytecode targets Java 11).

```bash
git clone https://github.com/cyrusjk/bradley-java-pit-extension.git bradley && cd bradley
./gradlew build verify          # compile, unit tests, static analysis, guards
./gradlew test --rerun-tasks    # force execution rather than a cached result
./gradlew preparePitestRuntime  # PIT runtime + the bradley jar, in build/pitest-runtime
```

To mutate a project locally before any release is published, put the jars in
`build/pitest-runtime` (PIT command line, JUnit 5 plugin, `bradley-*.jar`) on PIT's plugin
classpath, then select Bradley mutators with `mutators=` and the features with
`--features +bradley(...)` / `+bradley-reuse(...)`:

```bash
# Bradley's own dogfood: its mutators over its own leaf packages
bash scripts/check_dogfood.sh
```

Feature parameters, the TOML configuration file, annotations and exclusions are documented for
users in [`docs/user/usage.md`](docs/user/usage.md) (design record:
[`docs/reporting.md`](docs/reporting.md) §4.1); annotations in
[`docs/annotations.md`](docs/annotations.md); reading the report in
[`docs/user/interpreting-the-report.md`](docs/user/interpreting-the-report.md).

## Evaluation

Accuracy on real code — viability, precision (equivalent-mutant rate) and comparison with stock
PIT — is recorded in [`docs/research/G4-evaluation.md`](docs/research/G4-evaluation.md), covering jsoup,
commons-lang3, jimfs and the Defects4J `Math` project (106/106 bugs, 56,727 mutants, viability
99.79%, per-bug data in [`docs/results-math.json`](docs/results-math.json)).

## Guards

Everything above is graded by a gate that is proven to fail when it should (`:checkGates` runs each
guard against a planted violation). `verify` wires the architectural and guard checks below;
`:checkDogfood` runs only on the pinned-PIT, JDK-25 leg. `:build` adds Error Prone `-Werror`,
NullAway, PMD, SpotBugs and forbidden-APIs.

| Command | Fails when |
|---|---|
| `:assertNoUnrelocatedAsm` | any compiled class references `org.objectweb.asm` (PIT relocates ASM to `org.pitest.reloc.asm`) |
| `:checkContracts` (`scripts/check_contract.py`) | a contract is missing a section, has an untagged trap, or a row with no discriminator |
| `:checkSpec` (`scripts/check_spec.py`) | a `@Test` carries no `spec:` line stating where its expectation came from |
| `:checkCorpus` (`scripts/corpus.py`) | a committed mutant baseline no longer matches what PIT produces |
| `:checkReuse` (`scripts/check_reuse.py`) | reuse skips no unchanged mutant, or a test edit does not re-run |
| `:checkCrossJdk` (`scripts/check_crossjdk.py`) | a fixture is not byte-identical across two JDK majors under `--release 17` |
| `:checkOperatorTable` | `docs/mutators.md` has drifted from the registered mutators |
| `:checkClaims` (`scripts/check_claims.py`) | a machine-checkable claim in `docs/claims.md` has drifted, or a `src/**/*.java` file has no SPDX header |
| `:checkDogfood` (`scripts/check_dogfood.sh`) | Bradley's own mutators gain a survivor not in the committed baseline (pinned-PIT runs only) |
| `:checkStake` / `:checkSurvivable` / `:checkDomain` / `:checkMutate` / `:checkReport` / `:checkConfig` / `:checkSets` / `:checkExplain` / `:checkHistory` / `:checkMetrics` | the corresponding annotation, report, config, mutation-set or history behaviour changes end to end |
| `:checkGates` (`scripts/selftest_gates.sh`) | a guard fails to fire on a planted violation (the guards are themselves tested) |
| `:build` (errorprone `-Werror`, PMD, spotbugs) | static-analysis violations |

Development-time scripts — `check_red_first.sh`, `check_revert.sh`, `check_dogfood.sh` — are run
during a work item, not in the default `verify` gate.

## Contributing and licence

See [`CONTRIBUTING.md`](CONTRIBUTING.md) for tests, the gates, the contract process and commit
style. Licences and third-party attribution are in [`LICENSE`](LICENSE) and [`NOTICE`](NOTICE) —
Apache-2.0; every source file under `src/` carries an SPDX header.

## Authorship

Large parts of this repository were authored by Hermes (Nous Research) using DeepSeek 4.1 Pro,
DeepSeek 4.1 Flash and Qwen4 35B A3B, with human direction and review.
