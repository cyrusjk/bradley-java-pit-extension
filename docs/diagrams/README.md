# Diagrams

A diagram is committed here as a bare `.svg`, never an `.html` wrapper, and never introduces a fact
that is not also stated in an ADR or the plan. The table below is the update mechanism: the
*invalidated by* column names the change that makes each picture stale, so the next editor knows
whether to redraw or just relink.

| Diagram | Depicts | Invalidated by |
|---|---|---|
| [`modules.svg`](modules.svg) | the flat structure: a single-module project (the operators in root `src/main/java`), `corpus/` as a fixtures directory (not a Gradle module), and the PIT boundary. Claims: there is exactly one frame model (`RemoveStreamStageBase`); exactly one buffering id per run. | a second operator family; a `cli` command existing (re-adds a module); re-extracting a shared substrate |

Claims, restated in prose so they survive the picture:

- The project is a flat single-module `java-library` build — `settings.gradle` includes nothing, and
  the operators (`RemoveStreamFilterMutator`, `StrictRemoveStreamFilterMutator`) implement
  `MethodMutatorFactory`, discovered by PIT through a services file.
- There is one frame model, `RemoveStreamStageBase`, a hand-rolled depth+shape stack simulation that
  handles control-flow joins.
- `api` (`Site`, `TypeRef`), `core` (`FrameModel`, `TypeHierarchy`) and `cli` were deleted as
  speculative — nothing depended on them; `pit-adapter` was dissolved into the root source tree.
- `corpus/` is a fixtures directory driven by `scripts/corpus.py` (javac + PIT CLI): four fixtures
  with committed sorted-text mutant baselines, two of which run our own operator ids.
- PIT's relocated ASM omits `tree.analysis`, so there is no in-repo verifier; mutant legality is the
  JVM's, via a throwaway class loader in the tests.
