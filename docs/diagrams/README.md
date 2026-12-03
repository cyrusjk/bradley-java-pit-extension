# Diagrams

A diagram is committed here as a bare `.svg`, never an `.html` wrapper, and never introduces a fact
that is not also stated in an ADR or the plan. The table below is the update mechanism: the
*invalidated by* column names the change that makes each picture stale, so the next editor knows
whether to redraw or just relink.

| Diagram | Depicts | Invalidated by |
|---|---|---|
| [`modules.svg`](modules.svg) | module map at end of Phase 1: `api`/`core` orphaned, `pit-adapter` carries the operators, `corpus` is the regression net, `cli` a placeholder, and the PIT boundary. Claims: `pit-adapter` is the only module PIT runs; there are two frame models and `core`'s is unused; exactly one buffering id per run. | deciding evolve-vs-delete for `core`/`api`; a second operator family; a `cli` module existing |

Claims, restated in prose so they survive the picture:

- `api` (`Site`, `TypeRef`) and `core` (`FrameModel`, `TypeHierarchy`) exist but are referenced only
  by each other and their own tests — no operator uses them.
- `pit-adapter` implements `MethodMutatorFactory` and is discovered by PIT through a services file;
  it carries its own depth+shape stack simulation that handles control-flow joins.
- `corpus` drives PIT from the command line and commits sorted-text mutant baselines for four
  fixtures, two of which run our own operator ids.
- PIT's relocated ASM omits `tree.analysis`, so there is no in-repo verifier; mutant legality is the
  JVM's, via a throwaway class loader in the tests.
