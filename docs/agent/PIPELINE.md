# Work pipeline: contract → tests → implementation

How a feature goes from "identified" to "merged", with the independence of §2.9 and the evidence
rules of §2.2 made mechanical. `docs/agent/PLAN.md` owns *when*; this document owns *how a single work item is
executed*.

Read `docs/agent/DESIGN.md` for the concepts. Nothing here re-derives them.

---

## 1. Pipeline types

Not every feature deserves a contract. A contract pays where there is an externally observable
behaviour to describe and a real risk of the oracle fitting the implementation. Where there is
neither, the ceremony is pure cost.

| Type | Shape | Use when |
|---|---|---|
| **FULL** | contract → blind tests → implementation → gate | Externally observable behaviour; wrongness would be silent; a rule exists that a user could disagree with |
| **INLINE** | single agent, red-first, human review | Internal mechanism, or the design rationale is the requirement (frame model, attribution, performance work) |
| **MECHANICAL** | fixture + script, no agent | Generated tables, docs derived from code, corpus capture |
| **SPIKE** | throwaway code, written answer | Phase 0 unknowns: the deliverable is an answer, not code |

The default is INLINE. Promotion to FULL must be argued: *what would the blind test author catch that
the implementer would assert wrongly about their own work?* If that sentence is hard to write, stay
INLINE.

---

## 2. The contract

One file per work item: `docs/history/contracts/<ID>.md`. It is the only artifact both producers may read.
The template is [`history/contracts/TEMPLATE.md`](history/contracts/TEMPLATE.md); the first real one is
[`history/contracts/P1.5.md`](history/contracts/P1.5.md).

A contract is **not** a design document and **not** a test plan. It states what must be true, never
how it is achieved and never the exact expected values (except where a value *is* the specification —
the constant lattice, the transition table).

```markdown
# <ID> — <feature name>

## Specification
docs/agent/DESIGN.md §<section>, quoted. One paragraph of intent, in the user's terms.

## Surface
Interfaces and method signatures. Skeleton compiles; bodies throw UnsupportedOperationException.
`javap -p` output of the skeleton pasted below. No implementation notes, no hints about structure.

## Invariants
What is always true, stated so that a violation is observable. Each numbered: I1, I2, …

## Obligations
The cases that must be distinguished, as a table. These are inputs and *kinds* of outcome, not
literals:

| # | Given | Then | Why it can go wrong |
|---|---|---|---|
| O1 | an empty selection | every element passes | the removal is applied to the wrong slot |
| O2 | a predicate that never matches | one mutant, not two | ...

## Failure behaviour
Throws / returns empty / reports a diagnostic — one choice, stated. Silence is never acceptable
unless it is stated as the requirement.

## Non-goals
Explicitly excluded, so scope creep is a review finding rather than a debate.

## Acceptance
The commands that must pass, and by what oracle (PIT's list, javap, the schema, the corpus diff).
```

Rules:

- **If you cannot state how it could be violated, it is not a contract.** An invariant with no
  imaginable counterexample is decoration.
- **No implementation nouns.** "The visitor" / "the frame" / "the cache" belong to the implementation.
  A contract that names them has leaked the solution and the barrier is gone.
- **Values belong in the spec table, obligations in the contract.** The test author derives literals;
  that derivation is where an independent mind is worth paying for.
- **Approved in batch, per phase.** All FULL contracts for a phase are reviewed together at that
  phase's first checkpoint. Per-item approval is the review treadmill §2.3 rules out.

---

## 3. The three agent briefs

Each brief is committed: `docs/history/briefs/<ID>.{contract,test,impl}.md`. The archived brief is the
auditable evidence of what each agent was allowed to know.

### 3.1 Contract author

**Sees:** the DESIGN section, the PIT SPI source for anything it names, existing contracts for
sibling items, the current module layout.
**Produces:** `docs/history/contracts/<ID>.md`, and the compiling skeleton.
**Must not:** write a test, write a body, or reference the implementation of anything it defines.

### 3.2 Test author (blind)

**Sees:** the approved contract (specification, surface, invariants, obligations, failure behaviour,
acceptance), the `javap` dump of the skeleton, fixtures, and the build/test commands.
**Does not see:** any implementation body, any `src/main` file other than the skeleton, any other
agent's brief, any stack trace that discloses internals.
**Produces:** tests that fail against the skeleton, each carrying an spec citation, plus a line in
the brief archive naming the contract clause it tests.
**Must not:** modify the contract, the skeleton, or production code; read test output from a run of
someone else's implementation.

### 3.3 Implementer

**Sees:** the contract, the skeleton, **the tests** (deliberately — see §2.9's directional rule), the
design doc, the corpus.
**Produces:** the implementation and unit tests for its internal mechanisms.
**Must not:** edit the tests, weaken an assertion, change the contract, or suppress a gate.

The asymmetry is the point: the oracle is protected from the implementation, not the reverse.

### 3.4 Agent specifications

A role is justified by three axes, not by a prompt: **what is in its window**, **what it may write**,
and **what it is optimising for**. Two roles that share all three should be merged; this set differs
on at least two, which is why the count is three plus a supervisor.

| | Supervisor | Contract author | Test author (blind) | Implementer | Reviewer |
|---|---|---|---|---|---|
| **Optimises for** | order and evidence | a falsifiable contract | distinguishing cases | passing tests, elegantly | finding the way this is silently wrong |
| **Model** | mid-tier — bookkeeping and routing, not Java | strongest reasoning; abstraction and invariants | strong, **different family from the implementer** | strongest coding model | different family again; adversarial framing |
| **Window** | spec, contracts, check output, this doc | DESIGN §, PIT SPI source, sibling contracts, module layout | approved contract, `javap` of the skeleton, fixtures, test commands | contract, tests, DESIGN, corpus | the diff, the contract, the check output — **not** the authoring briefs |
| **Tools** | shell (checks), file write to `docs/` only, no compiler | shell, compiler, javap | compiler and test runner; file write to test paths only | everything | read-only + findings file |
| **May write** | `docs/history/briefs/`, `docs/history/contracts/` (verbatim copies) | contract + skeleton (`… throws UnsupportedOperationException`) | test sources | `src/main`, unit tests, implementation notes | `docs/history/reviews/<ID>.md` |
| **Must not** | paraphrase an implementation; retry a red gate | write a test or a body | see any body, any `src/main` beyond the skeleton | edit a test or a contract | modify code |
| **Output** | stage transition + raw gate output | `docs/history/contracts/<ID>.md`, compiles | failing tests, each citing a clause | green gate + evidence block | findings incl. "tried and could not break it" |

**How the difference is enforced, not asserted.** Instructions are advisory; three structural
controls are not:

1. **The barrier is temporal.** S3 runs before S5, so at the moment the test author works, the
   implementation does not exist anywhere on disk — only the skeleton. Nothing to leak, nothing to
   leak it from. This is the cheapest enforcement available and it is why the stage order is fixed.
2. **Separate worktrees.** The test author works in a worktree that never received the implementation
   branch; the implementer's worktree receives the tests by merge. A child that `cd`s around finds a
   repo whose main sources throw `UnsupportedOperationException`.
3. **Test paths made read-only** for the implementer (`chmod -R a-w src/test`), and `check-revert`
   as the backstop. A permission is checked by the kernel; a prompt is checked by nothing.

**Model family is harness work, not configuration fiction.** Hermes children inherit the parent
model unless `delegation.provider` / `delegation.model` is pinned, so "test author on a different
family" means either two profiles or a per-spawn model override. That override does not exist yet;
it is a small piece of platform work and belongs in Phase 1's scaffolding, before the first FULL item.

**The supervisor is per work item, not long-lived.** One session per item, closed at S8. A persistent
overseer accumulates context that is neither auditable nor reproducible, and starts reasoning about
items it did not sequence.

### 3.5 Which checks each role can run

Only the supervisor runs gate checks, and it reports output verbatim. An implementer that can run its
own gate will eventually run it with the assertion disabled; a test author that can run the gate will
eventually tune a test until it passes.

---

## 4. Stages and checkpoints

| # | Stage | Artifact | Passed when | On failure |
|---|---|---|---|---|
| S0 | **Select** | work item from `docs/agent/PLAN.md`, type assigned | the type is argued in one sentence | back to planning |
| S1 | **Contract** | `docs/history/contracts/<ID>.md` + skeleton | skeleton compiles; `javap` pasted; every invariant falsifiable | rewrite |
| S2 | **Approve** | reviewed contract | human signs the batch at the phase checkpoint | back to S1 |
| S3 | **Tests** | failing tests + brief | tests compile, all fail, every one cites a clause | back to S2 (contract defect) |
| S4 | **Red gate** | gate output | `check-red-first` green: every new test fails, and fails on an assertion, not a missing symbol | back to S3 |
| S5 | **Implement** | bodies + unit tests | gate green | back to S5, same brief |
| S6 | **Green gate** | gate output | `check-green` + `check-revert` + `check-mutation` green | back to S5 |
| S7 | **Review** | findings block | self-review (fresh session) + adversarial pass done | back to S5 or S2 |
| S8 | **Record** | evidence block, corpus update | blast radius and doc delta stated | — |

Checkpoints that involve a human: **S2 (batched per phase)** and **S7 at the phase gate**. Everything
else is scripted or agent-run. That keeps the four-gate rule intact.

---

## 5. Checks

Scripts in `scripts/`, each with a planted-bad-test self-check (P1.7). Named, because a check without
a name gets skipped.

| Script | Proves | Typical red output |
|---|---|---|
| `check-red-first` | the new tests fail before the implementation exists | `new test FooTest#bar passed against the skeleton — it asserts nothing` |
| `check-revert` | each new test fails when the implementation is stubbed | `FooTest#bar still passes with Foo#bar reverted — fault-enforcing` |
| `check-mutation` | each named test appears as a `killingTest` for ≥1 mutant, run against PIT's own operators (never ours — the oracle cannot be the thing under test) | `FooTest#bar kills 0 mutants — accepted on coverage alone` |
| `check-spec` | every test carries a citation naming its contract clause or external source | `FooTest#bar: no spec citation` |
| `check-corpus` | mutant list, statuses and counts match the golden corpus, or the diff is explained in the evidence block | `corpus drift: +3 mutants in Foo (unexplained)` |
| `check-dogfood` | surviving mutants on `core`/`api` are either killed or recorded | `7 survivors unexamined in core` |

`check-mutation` is circular when it uses our own operators, so it must also run PIT's built-in set —
the oracle cannot be the thing under test.

---

## 6. Escalation

Three failure kinds, three destinations. The orchestrator classifies and routes; it does not resolve.

| Failure | Looks like | Destination |
|---|---|---|
| **Spec defect** | tests and implementation disagree about required behaviour | `docs/agent/DESIGN.md`, human, at the next checkpoint. Work on the item stops |
| **Contract defect** | the contract is silent or self-contradictory on a case the tests hit | back to S1, batch re-approval |
| **Implementation defect** | gate red, contract clear | back to S5 with the same brief |

**Re-briefing a failed gate is forbidden.** Iterating the brief until the gate goes green is
oracle-fitting with extra steps; if the brief needs to change, that is a contract change at S2.

---

## 7. Feature inventory

Every work item in `docs/agent/PLAN.md`, classified. `FULL` items need a contract; the rest do not.

| ID | Feature | Type | Why |
|---|---|---|---|
| P0.1 | Test-class bytecode reachable? | SPIKE | answer, not code |
| P0.2 | Frame model vs real bytecode | SPIKE | ditto |
| P0.3 | Annotation retention survives `ClassByteArraySource`? | SPIKE | ditto |
| P0.4 | Mutation with no instruction? | SPIKE | ditto |
| P0.5 | Project-scoped memory cost | SPIKE | measurement |
| P0.6 | Boundary interception inside the test JVM | SPIKE | decides the resilience family |
| P1.1 | Module layout, Gradle, CI skeleton | INLINE | scaffolding |
| P1.2 | `Site` / `Rewrite` / `Operator` + PIT adaptor | INLINE | one mental model with P1.3 |
| P1.3 | `FrameModel` + verifier | INLINE | rationale is the requirement |
| P1.4 | Golden corpus harness | INLINE | infrastructure |
| P1.5 | First operator end to end (`SELECT`) | **FULL** | dry run of this pipeline; the shape everything copies |
| P1.6 | Property test: verify or reject | INLINE | generative, not specifiable as a contract |
| P1.7 | Test-quality gates | INLINE | the checks themselves, proven by planted bad tests |
| P2.1 | Removal roles: `SELECT`, `ORDER`, `DISTINCT`, `LIMIT`, `SKIP` | **FULL** | one contract per role; user-visible |
| P2.2 | Permutation: `SWAP_PARAMS`, `SWAP_ALL_MATCH`, reactive swaps | **FULL** | three deltas, easy to conflate |
| P2.3 | Construction / builder chains | **FULL** | correctness condition (return type == owner type) |
| P2.4 | Screening mutation + constant lattice | **FULL** | lattice is specifiable and easy to get wrong per type |
| P2.5 | Environment mutants (clock, locale, charset, env) | **FULL** | boundary values are the specification |
| P2.6 | Declarative/annotation mutants + relocation + matrix | **FULL** | suppression semantics; the highest-risk rule set |
| P2.7 | Operator table generated from the catalogue | MECHANICAL | docs from code |
| P2.8 | Resilience mutants (boundary failure injection) — **conditional on P0.6** | **FULL** | failure behaviour per port type is specifiable; scheduled or dropped at G1 |
| P3.1 | Identity (C3), semantic anchors, ordinal | **FULL** | silent wrongness if unstable |
| P3.2 | `--explain` effective policy with origins | **FULL** | output format is the product |
| P3.3 | Config file, deterministic | **FULL** | determinism is a contract |
| P3.4 | Annotations + precedence | **FULL** | precedence is a rule users can disagree with |
| P3.5 | Exclusions: comment scan, glob, source-retention | **FULL** | over-matching is silent |
| P4.1 | Append-only delta log | **FULL** | schema is a compatibility promise |
| P4.2 | Transitions | **FULL** | seven-row table is the specification |
| P4.3 | Queries: trends, debt age, yield | **FULL** | numbers users will act on |
| P4.4 | Structural analyses (clusters, orphans, matrix) | **FULL** | ditto |
| P5.1 | Change-scope selectors + presets | **FULL** | off-by-one on a diff range hides real mutants |
| P5.2 | SARIF writer | **FULL** | external oracle: the schema itself |
| P5.3 | Baseline diff + ratchet | **FULL** | gating arithmetic |
| P5.4 | CI recipes | MECHANICAL | YAML, one platform |
| P6.1 | Fork history plugin, replace the key | INLINE | fork surgery |
| P6.2 | Dependency-closure invalidation | **FULL** | completeness is the whole claim |
| P6.3 | Test fingerprints, skip-unchanged mode | **FULL** | ditto |
| P6.4 | Stability across JDKs | INLINE | measurement |
| P6.5 | Reuse with statistical self-verification (moved from P4 — needs P6.1) | **FULL** | a sampling policy is a testable rule |
| P7.* | Prioritisation, memoisation, accelerated runner | INLINE | performance work, judged by measurement |
| P8.* | SMAP, synthetics, name reconstruction | INLINE | rationale-heavy |
| P9.* | Publish readiness | MECHANICAL | checklist + human |

**23 FULL items.** Batched per phase that is 1–6 contracts reviewed at each phase checkpoint, which
is the same four gates as before.

---

## 8. Cost

Per FULL item: one contract (small), one blind test brief, one implementation brief, two gate runs,
one self-review, one adversarial pass. Budget roughly **2–3× the wall-clock of writing it yourself**
and accept that as the price of an oracle you can trust. INLINE items cost what they cost now; the
saving is that they never acquire the ceremony.

If a phase's FULL items exceed five, split the phase rather than the pipeline.
