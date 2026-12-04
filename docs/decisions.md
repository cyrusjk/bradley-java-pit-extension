# Decisions

One-paragraph records for decisions that were not obvious, appended at the moment of the decision,
with the alternative that lost. No ADR ceremony. See `PLAN.md` §8.

---

## 2026-12-04 — Generic type resolution (C2) deferred

**Decision.** `SWAP_PARAMS` compares the last two arguments by *erased* type; the *generic*-type
check (`List<A>` vs `List<B>` → no mutant, contract P2.2 O4/I2) is **deferred**, not built. Recorded
as P2.2 Amendment A1.

**Why.** Enforcing generic-type equality needs C2's generic resolution — a source-level type shadow
including generic signatures — which P1.5 did not build (`RemoveStreamStageBase` tracks only erased
shape `I/J/F/D/R`). It cannot be added as a single-pass check: PIT's `registerMutation` fires during
`visitMethodInsn` and snapshots the instruction index, line *and* coverage block, while the
local-variable generic types arrive via ASM's `visitLocalVariable` after the instruction stream, and
`MethodInfo`/`MutationContext` expose no body or bytes for a pre-pass. The only clean mechanism is
single-pass type inference (read called methods' generic signatures, unify type variables) — a
type-inference subsystem, weeks of work. The reflection alternative (buffer, register at `visitEnd`
with an explicit index) was rejected because the coverage block is private and not reconstructible at
a call site, so every mutant would be mis-attributed in real runs.

**The alternative that lost.** Build the type-inference subsystem now, and enforce O4/I2.

**Cost of deferring.** A type-unsound swap (`List<String>` ⇄ `List<Integer>`) is still
bytecode-valid, still runs, still killed by a test that checks argument order — the generic check is
noise reduction, not correctness, and erased-type equality already matches PIT's own operators.

**Revisit when.** A second concrete operator genuinely needs generic types (a type-mutation family,
type-aware scoping) — the shared substrate is then justified by real use, not a prediction. Until
then the erased check stands.
