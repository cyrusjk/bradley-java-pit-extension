# bradley

**Working name, provisional.** Naming candidates and any decision on the final name live outside this
repo; nothing here should be read as a commitment to the name.

A suite of PIT plugins: operators, framework awareness, scoping, storage, reporting. No engine is
written or forked — the engine is PIT, and the product is what plugs into it. Design and rationale
live in [`docs/DESIGN.md`](docs/DESIGN.md), sequencing and gates in [`docs/PLAN.md`](docs/PLAN.md),
and how one work item is executed in [`docs/PIPELINE.md`](docs/PIPELINE.md).

## Status

Phase 6 in progress. Eleven operator families (35 operators) are shipped and regression-locked by the
corpus; identity, history, and incremental reuse — dependency-closure keys, coverage fingerprints,
cross-JDK stability, and statistical self-verification — are done. One flat single-module build; one
package per operator family. The operator list is generated, not hand-written: see `docs/operators.md`.

| Package | Contents |
|---|---|
| `bradley.pit` | package overview only — nothing outside `bradley.pit.*` may reference a PIT type |
| `bradley.pit.frame` | the call-rewrite bases every operator builds on (`RemoveCallBase`, `SwapParamsBase`, `RemoveFieldWriteBase`, `VarargMutatorBase`) |
| `bradley.pit.stream` / `chain` / `swap` / `screening` / `env` / `predicate` / `vararg` / `reactive` / `field` | one package per operator family (reactive incl. `.akka` / `.mutiny`) |
| `bradley.pit.identity` | the C3 mutant identity — semantic anchors, ordinal-within-line |
| `bradley.pit.bytecode` | the instruction stream and the dependency-closure hash |
| `bradley.pit.history` / `baseline` | the delta log, transition computation, analyses |
| `bradley.pit.reuse` | incremental reuse — keys, coverage fingerprints, self-verification |
| `bradley.pit.run` / `scope` / `collect` / `report` / `annotation` | class-path index, change scope, result collection, annotation resolution, reporting |
| `corpus/` | fixture projects + captured mutant lists (a fixtures directory, not a module) |

466 tests. Everything below is graded by a gate that is proven to fail when it should.

## Build

Needs a JDK 11+ (built and tested here on Temurin 25, targeting release 11).

```bash
./gradlew build verify       # compile, test, architectural guards
./gradlew test --rerun-tasks # force execution rather than a cached result
```

## Guards

| Command | Fails when |
|---|---|
| `:assertNoUnrelocatedAsm` | any compiled class references `org.objectweb.asm` (PIT relocates ASM to `org.pitest.reloc.asm`) |
| `:checkContracts` (`scripts/check_contract.py`) | a contract is missing a section, has an untagged trap, or a row with no discriminator |
| `:checkSpec` (`scripts/check_spec.py`) | a `@Test` carries no `spec:` line stating where its expectation came from |
| `:checkCorpus` (`scripts/corpus.py`) | a committed mutant baseline no longer matches what PIT produces |
| `:checkReuse` (`scripts/check_reuse.py`) | reuse skips no unchanged mutant, or a test edit does not re-run |
| `:checkCrossJdk` (`scripts/check_crossjdk.py`) | a fixture is not byte-identical across two JDK majors under `--release 17` |
| `:checkOperatorTable` | `docs/operators.md` has drifted from the registered operators |
| `:checkGates` (`scripts/selftest_gates.sh`) | a guard fails to fire on a planted violation (the guards are themselves tested) |
| `:build` (errorprone `-Werror`, PMD, spotbugs) | static-analysis violations |

Development-time scripts — `check_red_first.sh`, `check_revert.sh`, `check_dogfood.sh` — are run
during a work item, not in the default `verify` gate.

## Licence

Apache-2.0. Every source file carries an SPDX header.
