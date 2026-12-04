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

---

## 2026-12-04 — `SWAP_ALL_MATCH` is symmetric, diverging from Arcmutate

**Decision.** `SWAP_ALL_MATCH` rewrites in both directions — `allMatch` → `anyMatch` *and*
`anyMatch` → `allMatch` — in one id. Arcmutate's operator is one-directional (`allMatch` →
`anyMatch` only; there is no `SWAP_ANY_MATCH` in their list).

**Why.** The fault model is "the wrong quantifier", which is symmetric: either direction is the same
class of bug, and a single id reads naturally in `mutators=` and the report. Arcmutate's own
convention is one operator per direction — evidenced by `SWAP_PREDICATE_OR`/`_AND` (the two
directions of the same pair) and the six `REACTIVE_*_TO_*` operators (all six directions of the
three-way map swap) — so faithful alignment would split this into two ids.

**The alternative that lost.** One-directional `allMatch` → `anyMatch`, matching Arcmutate exactly.

**Cost of diverging.** A user porting Arcmutate config that expects only `allMatch` → `anyMatch`
also gets `anyMatch` → `allMatch` — one extra mutant, same fault model, negligible noise.

**Revisit when.** Faithfulness to Arcmutate's exact mutant set becomes a requirement (parity testing
or drop-in migration) — then split into two ids.

---

## 2026-12-04 — Operator names are scope-honest, not Arcmutate-aligned

**Decision.** Operator ids carry a scope qualifier — `REMOVE_STREAM_FILTER`, not `REMOVE_FILTER` —
and the builder operator keeps an action prefix — `REMOVE_CHAINED_CALL`, not `CHAINED_CALLS`.

**Why.** The name states the current scope honestly. Arcmutate's `REMOVE_FILTER` covers `Stream`
*and* `Flux`/`Mono`/`Observable`/`Flowable`/`Maybe`; ours mutates only `Stream`, so naming it
`REMOVE_FILTER` would claim reactive coverage it does not have. `CHAINED_CALLS` names the pattern,
not the action, and the action verb is what our other removal ids share.

**The alternative that lost.** Align to Arcmutate's names now.

**Revisit when.** Reactive owners land — then `REMOVE_STREAM_*` → `REMOVE_*` is one mechanical
rename (the scope qualifier becomes false), and the `bradley.` namespace already prevents collision
with Arcmutate's ids.
