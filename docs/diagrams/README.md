# Diagrams

A diagram is committed here as a bare `.svg`, never an `.html` wrapper, and never introduces a fact
that is not also stated in an ADR or the plan. The table below is the update mechanism: the
*invalidated by* column names the change that makes each picture stale, so the next editor knows
whether to redraw or just relink.

| Diagram | Depicts | Invalidated by |
|---|---|---|
| [`modules.svg`](modules.svg) | module map after deleting `api`/`core`: `pit-adapter` carries the operators and the single frame model, `corpus` is the regression net, `cli` a placeholder, and the PIT boundary. Claims: `pit-adapter` is the only module PIT runs; there is exactly one frame model (`FilterMutatorBase`); exactly one buffering id per run. | a second operator family; a `cli` module existing; re-extracting a shared substrate |

Claims, restated in prose so they survive the picture:

- `pit-adapter` implements `MethodMutatorFactory` and is discovered by PIT through a services file;
  it carries the one frame model (`FilterMutatorBase`), a hand-rolled depth+shape stack simulation
  that handles control-flow joins.
- `api` (`Site`, `TypeRef`) and `core` (`FrameModel`, `TypeHierarchy`) were deleted as speculative
  substrate under the YAGNI directive — nothing depended on them.
- `corpus` drives PIT from the command line and commits sorted-text mutant baselines for four
  fixtures, two of which run our own operator ids.
- PIT's relocated ASM omits `tree.analysis`, so there is no in-repo verifier; mutant legality is the
  JVM's, via a throwaway class loader in the tests.
