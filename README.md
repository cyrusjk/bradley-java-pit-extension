# bradley

**Working name, provisional.** Naming candidates and any decision on the final name live outside this
repo; nothing here should be read as a commitment to the name.

A suite of PIT plugins: operators, framework awareness, scoping, storage, reporting. No engine is
written or forked — the engine is PIT, and the product is what plugs into it. Design and rationale
live in [`docs/DESIGN.md`](docs/DESIGN.md), sequencing and gates in [`docs/PLAN.md`](docs/PLAN.md),
and how one work item is executed in [`docs/PIPELINE.md`](docs/PIPELINE.md).

## Status

Scaffolding only. Nothing mutates anything yet.

| Module | Contents | Real? |
|---|---|---|
| `api` | PIT-free value types (`Site`) | yes, 3 tests |
| `core` | `FrameModel`, verifier, operator algebra | empty — lands in P1.2/P1.3 |
| `pit-adapter` | the only package that sees PIT types | classpath pins only, 4 tests |
| `corpus` | fixture projects + captured mutant lists | empty — P1.4 |
| `cli` | entry point | prints a version string |

## Build

Needs a JDK 11+ (built and tested here on Temurin 25, targeting release 11) and no network beyond
Maven Central.

```bash
./gradlew build verify      # compile, test, architectural guards
./gradlew test --rerun-tasks # force execution rather than a cached result
```

## Guards

| Command | Fails when |
|---|---|
| `:assertNoUnrelocatedAsm` | any compiled class references `org.objectweb.asm` (PIT relocates ASM to `org.pitest.reloc.asm`) |
| `:core:assertNoPitDependency` | `core` picks up a PIT jar — it must stay testable without the engine |
| `scripts/check_oracle.py` | a `@Test` carries no `oracle:` line stating where its expectation came from |
| `scripts/check_red_first.sh --expect ...` | the suite is green before an implementation exists, or red for the wrong reason |
| `scripts/check_revert.sh <main-paths>` | tests still pass with the implementation stashed — they assert nothing |
| `scripts/check_corpus.sh <a> <b>` | the captured mutant list changed without being explained |
| `scripts/check_mutation.sh` | refuses to run until P1.5; a gate that cannot fail must not report success |
| `scripts/check_dogfood.sh` | ditto |

## Licence

Apache-2.0. Every source file carries an SPDX header.
