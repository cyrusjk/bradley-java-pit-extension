# bradley

**Working name, provisional.** Naming candidates and any decision on the final name live outside this
repo; nothing here should be read as a commitment to the name.

A suite of PIT plugins: operators, framework awareness, scoping, storage, reporting. No engine is
written or forked — the engine is PIT, and the product is what plugs into it. Design and rationale
live in [`docs/DESIGN.md`](docs/DESIGN.md), sequencing and gates in [`docs/PLAN.md`](docs/PLAN.md),
and how one work item is executed in [`docs/PIPELINE.md`](docs/PIPELINE.md).

## Status

Phase 2 in progress: four operator families are shipped and regression-locked by the corpus. One
flat single-module build; the code is split by family, one package per mutator id family.

| Package | Contents |
|---|---|
| `bradley.pit` | package overview only — nothing outside `bradley.pit.*` may reference a PIT type |
| `bradley.pit.frame` | the C2 operand-stack model and the two call-rewrite bases every operator builds on |
| `bradley.pit.stream` | `REMOVE_STREAM_*` — drop one `Stream` stage, swap and strict forms |
| `bradley.pit.chain` | `REMOVE_CHAINED_CALL` — drop a call whose descriptor returns its own owner type |
| `bradley.pit.swap` | `SWAP_PARAMS`, `SWAP_ALL_MATCH` — frame-neutral permutation |
| `bradley.pit.screening` | `SCREENING_*` — replace a whole body with the type-correct constant |
| `corpus/` | fixture projects + captured mutant lists (a fixtures directory, not a module) |

15 tests, ~0.2s. Everything below is graded by a gate that is proven to fail when it should.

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
| `:core:assertNoPitDependency` | `core` picks up a PIT jar — it must stay testable without the engine |
| `scripts/check_spec.py` | a `@Test` carries no `spec:` line stating where its expectation came from |
| `scripts/check_red_first.sh --expect ...` | the suite is green before an implementation exists, or red for the wrong reason |
| `scripts/check_revert.sh <main-paths>` | tests still pass with the implementation stashed; reports **inconclusive** rather than ok when removal breaks compilation |
| `scripts/check_corpus.sh <a> <b>` | the captured mutant list changed without being explained |
| `:checkContracts` (`scripts/check_contract.py`) | a contract is missing a section, has an untagged trap, or a row with no discriminator |
| `scripts/check_mutation.sh` | refuses to run until P1.5; a gate that cannot fail must not report success |
| `scripts/check_dogfood.sh` | ditto |

## Licence

Apache-2.0. Every source file carries an SPDX header.
