# Project plan and roadmap

**Status:** plan, pre-implementation
**Companion:** `docs/agent/DESIGN.md` (concepts, kill list, SPI map, spike backlog) — the source of truth
for *what* and *why*. This document covers *in what order* and *under what controls*.
**Author:** Project maintainer
**Last updated:** 2026-12-08

---

## 1. Context and scope

**This is not a commercial venture.** It starts as private use. It may later be published as an
open-source project. Consequences, decided now because they shape the repo from day one:

- **No licence checking, no telemetry, no activation.** Not "deferred" — out of scope. If the
  project ever goes public, telemetry would be a separately-configured, off-by-default concern
  for a different project decision, not a dormant hook in this code.
- **Apache-2.0 from the first commit**, with headers on every file and a `NOTICE` for the forked
  history plugin. Relicensing later is politically expensive; doing it at the start is free.
- **Public-ready hygiene while private**: no secrets, no local paths, no names in docs or commit
  messages, no vendor documentation text. The rule is cheap to follow now and impossible to
  retrofit into a git history.
- **No compliance framing.** The CWE mapping may exist as an operator attribute because it is
  useful diagnostic vocabulary; it must not be presented as a security assurance, and no output
  may claim otherwise.

**Authored by AI, supervised by a human.** That changes the plan more than the scope does:

- Work is decomposed into items an agent can complete **and prove** in one sitting, with a
  command as evidence. Anything that cannot be proven by a command gets a human gate.
- The plan assumes the agent will produce plausible-looking wrong code, especially at the
  bytecode layer, where wrong code compiles and silently does nothing.
- Effort is measured in **sessions** (one supervised sitting, ~2–4 h of agent tool time) plus
  **human review minutes**, not in developer-weeks.

---

## 2. Working agreement

### 2.1 Definition of done

Every work item ends with all of these, pasted into the change description as an evidence block:

1. **The command that proves it** and its real output — a build, a test run, a diff, a count.
2. **What was not verified**, stated plainly. "Untested on Kotlin" is acceptable; silence is not.
3. **The doc delta** — which section of `docs/agent/DESIGN.md` this changed, or "none".
4. **The blast radius** — files touched, and whether any of them is a decision record.

### 2.2 The verification ladder — and what tests do not fix

Tests written by the same author as the code, in the same session, from the same misreading, are
not independent evidence: they encode the same wrong model and pass together. So "the agent also
wrote tests" is worth little on its own. What makes tests evidence is where the expected value came
from. Ordered by trust:

1. **Oracle from outside the session.** PIT's own mutant list; `javap` output; the verifier's
   verdict; the SPI source; a golden file captured from the previous working build; a spec table
   written before the code existed.
2. **Behavioural tests derived from that spec table**, not from observing the implementation.
3. **Unit tests on the mechanism's contract**, stated independently of the implementation
   ("`RemoveStreamStageBase.push` then `pop` on an empty stack returns empty, not throws").
4. **Property tests** wherever the artefact is structural: a rewrite must either verify or be
   rejected — never pass and produce a broken class.
5. **Dogfood.** The tool runs on its own suite; its surviving mutants are the test gaps.

Rules that follow:

- **Every behavioural test cites its spec** — one line: "expected because <source>". If the source
  is "what the code just printed", it is a screenshot, not a test.
- **Red first.** The evidence block contains the failing run before the fix. Without it, "the test
  passes" is indistinguishable from "the test asserts nothing" — the exact defect this project
  exists to find in other people's code.
- **Assert the artefact, not just the run.** The deliverable is a mutant, so the assertion is about
  the mutant: valid bytecode, one intended difference at the intended offset, killed by the
  intended test for the intended reason — not "12 mutants were produced".

### 2.3 Rules for the agent

- **YAGNI is a directive, not a suggestion.** Build only what a demonstrated need requires. Code no
  current use depends on — a class, module, abstraction or option — is debt to delete, not an asset
  to keep: a future need will have a different shape, and the stale guess taints the real extraction.
  Substrate is extracted from a second concrete use, never built from a predicted one. (This is the
  rule `FrameModel` was built against and the reason it was later deleted.)
- **Read the interface before coding against it.** No call to a PIT SPI, ASM API or JDK API that
  was not read from source or from the jar's signatures in this session.
- **One capability per change.** A change that adds two things cannot be bisected when one of
  them is wrong.
- **Compile early, compile often.** A file that has not been compiled is not written.
- **Golden corpora are the regression net.** Any change in mutant counts or statuses must be
  explained in the evidence block, not absorbed silently.
- **No new dependency without the human.** Applies to ASM replacements, CLI parsers, TOML
  libraries, git libraries. Prefer stdlib and what PIT already relocates.
- **Never touch**: version pins, licence headers, release publishing, the git history. Those are
  human-only operations in this project.

### 2.4 Rules for the human

Personal attention, not delegate-able, because the failure mode is silent wrongness:

- **Bytecode correctness** at the end of Phase 1 and after every new operator family — read one
  generated class by hand against the verifier's verdict.
- **Semantics of suppression** whenever a rule can hide a survivor. A wrong classifier that
  suppresses is worse than a noisy one that reports.
- **Scope discipline** — refuse features that are not in the phase, including ones the agent
  proposes well.
- **Four gates only** (§4), so this stays a project and not a review treadmill.

### 2.5 PR shape

One phase = one branch = one change, revertable in isolation. Each phase's first commit is the
golden-corpus baseline; its last commit is the evidence block. If a phase needs more than three
sessions, it is mis-scoped and gets split before work continues.

### 2.6 Review protocol

Four review types. They catch different things; none of them substitutes for another.

| Type | Who | When | Looks for |
|---|---|---|---|
| **Self-review** | a fresh agent session with no authorship context, given only the diff and the spec | every change | invented APIs, swallowed exceptions, guards that cannot fire, `TODO`-as-done, tests that assert nothing, comments that describe intent the code does not have |
| **Adversarial** | a separate agent told to break it, not to approve it | each operator family, each identity/history change | "what input makes this silently wrong?" Must produce a failing case, or state that it tried and could not |
| **Human gate** | maintainer | G1–G4 (§4) | bytecode read by hand, suppression semantics, scope discipline |
| **Release** | maintainer | publish | licence headers, secret/path scan, `NOTICE`, dependency pins |

Rules:

- **Diff budget: ~400 changed lines of code per review.** Past that, review quality collapses and
  the reviewer starts approving structure rather than behaviour. Split the change instead.
- **Review the test as hard as the code.** Would it fail if the feature were deleted? Does it cite
  an oracle? Does it assert intent or observed output?
- **Review the failure path.** For every error branch, ask for the command that triggers it. A
  branch nobody can trigger is either dead code or an untested path; say which.
- **No self-approval across a phase.** The agent that wrote a phase does not perform its
  self-review; a fresh session does, with no memory of the reasoning that produced the code.
- **Review findings are recorded**, in the change description: what was found, what was accepted as
  a known risk, and what was not looked at. Silence reads as "nothing found", which is rarely true.
- **Project blind spots** to check by name, because they are this codebase's specific failure modes:
  bytecode validity, source-line attribution, ordinal stability within a line, history key stability,
  config determinism, and whether a suppression is recorded where a reviewer can see it.

### 2.7 Raising the agent's test quality

Instructions are the weakest lever. Published evidence on agent-authored tests is consistent about
where the weakness actually is: not test *volume*, but oracle strength, and it does not improve with
prompting strategy.

| Finding | Source |
|---|---|
| **80.2%** of 86,156 agent-authored test-file patches (5 agents, 2,807 repos) contain weak or no explicit oracle signal; strong oracles raise merge odds (OR 1.28) | *All Smoke, No Alarm*, arXiv 2606.18168 |
| **8–17%** of LLM-generated regression tests are *fault-enforcing* — they lock in an existing bug — against **2.4–4.8%** that reveal one; the human suite catches only 14–30% of them | *On the Risks of using LLM-Generated Tests*, arXiv 2610.11835 |
| Incorrect assertions are 15.6% of failures; null/negative/empty arguments reach 34.8/23.8/38.8% coverage vs >93% for booleans, across 4 LLMs and 4 prompting strategies | *BlindSpotEval / ObligBench*, arXiv 2610.32548 |
| Industrial acceptance filters stop at *builds, passes, increases coverage*; mutation coverage is named as the likely best next criterion and left as future work | Meta TestGen-LLM, arXiv 2402.09171 |

So the levers, in order of effect:

1. **Make acceptance depend on a mutation kill.** A generated test is accepted only if it kills at
   least one mutant of the code under test and passes on the unmutated code. This is the filter the
   industrial state of the art names and has not shipped. We own the engine, so it costs one script.
2. **Detect fault-enforcing tests mechanically.** The cheap version that needs no mutation run:
   revert (or stub) the implementation and require the new test to fail. A test that still passes was
   never testing anything. Twenty lines, and it catches the 8–17% class that is actively harmful.
3. **Obligations, not adjectives.** "Write thorough tests" does not survive four prompting
   strategies. Each feature carries a checklist derived from its own semantics — null, empty,
   negative, boundary, error path, default branch — written into `docs/agent/DESIGN.md` beside the feature.
4. **Cite the spec** per test, as in §2.2. Reviewable, greppable, and it makes a weak oracle
   visible in the diff rather than in production.
5. **A corpus of red-first pairs** in-repo (bug → failing test → fix), retrieved as context.
   Examples are imitated; prose is paraphrased.

**Mechanism, in Hermes terms:** a **skill** carries the procedure (and is the right place for it);
**repo scripts plus CI** carry the enforcement, because they also protect a contributor using a
different agent; a **plugin** is only justified if a hook is needed inside this session. Prefer the
scripts — enforcement that lives in the repo is versioned with the code and cannot be forgotten.

### 2.8 Delegation: a separate agent for test-building

Yes — conditional on an **information barrier**. Independence comes from what the second agent
cannot see, not from there being a second agent. Two agents reading the same implementation share
its bugs and produce the same fault-enforcing tests, at twice the cost.

- **Blind the test author to the implementation body.** It receives the contract — public signatures
  (`javap` output), the spec table, the fixtures — and not the code under test. A test author who
  reads the implementation writes tests that agree with it, including where it is wrong (8–17%,
  §2.7). Fixtures are input, not the system under test, so they are not blinded.
- **Never let the two agents negotiate.** A disagreement between test author and implementer is a
  spec ambiguity, and it goes to `docs/agent/DESIGN.md` or the human. Left to reconcile, they converge on the
  implementation's behaviour — which is exactly what the barrier exists to prevent.
- **Model choice is secondary but not free.** A different model family for adversarial review,
  because shared biases are the thing being tested for. For test *generation*, a cheaper model is
  safe precisely because acceptance is mechanical: it kills a mutant or it does not.
- **Delegate only when** the output is script-verifiable, the input fits in a contract, and the task
  is bigger than a unit of work. Otherwise inline, because the round-trip costs more than the work.

| Task | Delegate? | Why |
|---|---|---|
| Behavioural tests from a spec table | yes, blinded | the only way to get an independent oracle |
| Adversarial review of a phase | yes, different model family | breaks shared blind spots |
| Unit tests for `FrameModel` / the verifier | no | needs the design's rationale; transfer cost exceeds value |
| Tight red-green loop on a small change | no | delegation latency destroys the rhythm |
| Corpus expansion for an operator family | yes | output is a mutant count, verifiable by script |

Side effect worth keeping: **the delegation boundary is a documentation test.** Anything that cannot
be briefed to a fresh agent in one page is under-specified in `docs/agent/DESIGN.md` — and that is a defect
worth fixing in the doc rather than in the brief.

### 2.9 Operating topology

One orchestrator, two producers, one mechanical gate. The orchestrator sequences and collects
evidence; it does not judge semantics.

```
docs/agent/DESIGN.md §spec table ──► brief (verbatim, archived) ──┬──► B: behavioural tests (blind to impl)
                                                        │
contract: signatures + javap dump ──────────────────────┘
                                                        └──► A: implementation (may read the tests)

            gate: build · red-first · revert-check · mutation-kill · spec-citation
                        │ pass                │ fail / ambiguous
                        ▼                     ▼
                    record              escalate to the spec — never re-brief to green
```

**The barrier is directional.** B may not read the implementation; A may read the tests. That
asymmetry is deliberate: the hazard is the oracle fitting the implementation, not the reverse. An
implementation fitted to a test is just code written to spec.

**Three artifacts, in order.** The *contract* (interfaces, method signatures, a `javap` dump of the
skeleton) is small, produced once per work item, and is the only object both producers share. Then
tests. Then bodies. This is ordinary TDD with the chicken-and-egg resolved, and it means red-first is
provable: the tests exist and fail before the implementation exists.

**The orchestrator has three duties and three prohibitions.**

| Does | Never does |
|---|---|
| Builds each brief by copying the spec section and the `javap` output verbatim | Paraphrases the implementation into a brief |
| Runs the gate and reports raw output | Retries a failed gate with a friendlier brief — that is oracle-fitting with extra steps |
| Escalates an ambiguous failure to the spec, or to the human | Edits the spec to make a test pass; spec changes are human/gate events |
| Archives each brief under `docs/history/briefs/<phase>-<item>.md` | Holds design rationale that exists only in its context — it is lost at session end |

**Briefs are committed.** The barrier is a claim of independence, so it has to be auditable: the
archived brief plus the diff show exactly what the test author was allowed to know.

**Per-section briefs need one cross-section step.** Tests written per spec section mirror the
document and duplicate each other (the same null case asserted five times). After each phase, dedupe
by **kill set** from the mutant matrix — tests with identical kill sets are redundant, which is the
Tier A analysis arriving early and for free.

**Not applicable to Phase 1.** The substrate is one mental model (frame model, verifier, location
addressing); splitting it across producers costs more than it catches. Single agent, human review,
adversarial pass at the gate.

**Executed per work item by `docs/agent/PIPELINE.md`** — the contract template, the three briefs, stages S0–S8,
the named checks, and the classification of every work item as FULL (contract required), INLINE or
MECHANICAL. P1.5 is that pipeline's dry run.

---

## 3. Decisions

### 3.1 Taken

| Decision | Value | Why |
|---|---|---|
| Licence | Apache-2.0, headers from commit one | free now, expensive later |
| Commercial features | none; no licence check, no telemetry | explicitly not a commercial venture |
| Engine | PIT, never forked | DESIGN §1, §9 |
| Build | Gradle, Kotlin DSL, multi-module | matches PIT ecosystem |
| Own source level | Java 11 | matches PIT 1.30's floor; a plugin requiring 17 breaks 11 builds |
| Config format | TOML, generated sorted | supports comments, diffs cleanly, no anchors |
| Store topology | one JSONL log per project + optional CI artifact | no service until there is a second consumer |
| Reporting | SARIF | one writer, three CI platforms |
| Attribution | `NOTICE` naming the forked history plugin | Apache-2.0 obligation |

### 3.2 Still open (non-blocking)

| Decision | Default if unresolved | Unblocks |
|---|---|---|
| Name, domain, `groupId` | placeholder package, rename in one mechanical step later | publishing only |
| PIT version range | 1.29–1.30.x, CI on 1.30.2 + one older | Phase 2 CI |
| `@Scenario` survival | assume it needs a custom test plugin | Phase 3 scope |

---

## 4. Gates

Four human review points. Everything else is machine-checked.

| Gate | At | Question the human answers |
|---|---|---|
| **G1** | end of Phase 0 | Are the six spike answers real, or did the agent answer from expectation? |
| **G2** | end of Phase 1 | Does one operator work end to end, with bytecode a human has read? |
| **G3** | end of Phase 2 | Are the operators fix-distinct — each demanding a fix no other operator demands? |
| **G4** | end of Phase 5 | Would I use this on my own repository tomorrow? |

---

## 5. Phases

Estimates: **S** = sessions, **R** = human review minutes at the gate.

Every phase runs the same review cadence (§2.6): fresh-session self-review per change, adversarial
review at the milestone-carrying item, human review at its gate. A phase does not close until its
adversarial review has produced either a failing case or a written "could not break it".

### Phase 0 — Ground truth (5–8 S, G1)

Throwaway code. The only deliverable is written answers in `docs/agent/DESIGN.md §11`.

| Spike | Question | Why it gates everything |
|---|---|---|
| P0.1 | Can a plugin read **test-class** bytecode without a custom `TestPlugin`? | decides whether `@Scenario` is cheap or the most expensive feature in the plan |
| P0.2 | Does a frame model survive real bytecode — wildcards, self-typed builders, `invokedynamic`? | decides operator feasibility and the size of C2 |
| P0.3 | Do `CLASS`-retained and `TYPE_USE` annotations survive `ClassByteArraySource`? | decides whether relocation (C4/C10) reads at mutation time or needs a source scan |
| P0.4 | Can a mutation be registered with no instruction behind it? | decides whether annotation mutants get honest source positions |
| P0.5 | Memory cost of project-scoped interception on a large codebase | decides whether subsumption and scoping must stream |
| P0.6 | Can a boundary be intercepted inside PIT's per-test JVM? | decides whether resilience mutants (the biggest capability gap) are buildable |

Method: each spike is a single file plus a PIT run against a small fixture, deleted afterwards
except for its recorded answer. No spike may exceed two sessions; if it does, the answer is
"needs design" and the dependent feature moves to a later phase.

**DoD:** six answers in `docs/agent/DESIGN.md`, each stating what was observed, not what was expected, plus
the command that produced the observation.

### Phase 1 — Substrate and one vertical slice (6–10 S, G2)

The riskiest phase, and the one that decides whether the rest is buildable.

| Work item | Deliverable |
|---|---|
| P1.1 | Module layout: `api`, `core`, `pit-adapter`, `corpus`, `cli`; Gradle wiring; Apache headers; CI skeleton |
| P1.2 | `Site`, `Rewrite`, `Operator` abstractions; adaptor to PIT's visitor callbacks |
| P1.3 | `FrameModel` (C2) and the bytecode verifier (ASM `Analyzer` + `CheckClassAdapter`) |
| P1.4 | Golden corpus harness: two fixtures (modern-Java service; Spring-shaped app), mutant list captured as sorted text |
| P1.7 | Test-quality gates (§2.7): spec-citation check, revert-the-implementation check, mutation-acceptance script; each proven to fail on a planted bad test — **runs before P1.5** |
| P1.6 | Property test: random rewrites must either verify or be rejected — never pass and produce a broken class |
| P1.5 | **One operator, end to end**: `SELECT` removal on `java.util.stream.Stream` (graded by P1.7) |

**DoD:** `./gradlew build` green; the operator mutates a fixture, PIT kills it, the corpus diff shows
exactly the intended mutants and nothing else; the property test has run ≥10k cases; the verifier
rejects a deliberately broken rewrite (proof it is wired, not decorative). Additionally the
**artefact assertions** of §2.2 hold: every generated mutant is decoded back and asserted to differ
from the original exactly once, at the intended offset, and the test that kills it fails for the
intended reason — with the red run pasted into the evidence block.

**Review:** adversarial pass on the operator and on `FrameModel`. The question it must answer: *what
fixture makes this produce a mutant that is valid bytecode but not the mutation it claims to be?*

**Diagram:** [`docs/diagrams/modules.svg`](diagrams/modules.svg) — module map at this checkpoint.

### Phase 1 — checkpoint (2026-12-03)

Where the phase landed against this table. The table above is the plan; this block is the outcome,
and the divergences are decisions, not omissions.

**P1.1 — shipped as planned.** Five modules, Gradle wiring, Apache headers, CI skeleton, JDK 25
toolchain, `--release 11` floor enforced (unexercised on a real JDK 11).

**P1.2 — partially shipped, deliberately smaller.** `Site` and `TypeRef` value types exist in `api`.
`Rewrite` and `Operator` were **not** built: the two operators are direct `MethodMutatorFactory`
implementations. Reason: one operator family does not yet justify an abstraction layer; the adapter
pattern would be speculative code with one caller.

**P1.3 — shipped, then superseded.** `core` carries `FrameModel` and `TypeHierarchy`, but the operator
does not use them. `FrameModel` models straight-line code only and explicitly defers control-flow
joins to "the adapter's problem" — then the adapter (`RemoveStreamStageBase` in `src/main/java`) needed join
handling and built its own char-based depth+shape simulation. Net result today: **two frame models,
and the `core` one is orphaned** (referenced only by its own tests). ASM's `Analyzer` and
`CheckClassAdapter` are **not shipped** in PIT's relocated jar (`org.pitest.reloc.asm.tree.analysis`
is absent), so there is no in-repo verifier; mutant legality is decided by the JVM, via a child class
loader in the tests. That is the correct authority — a hand-rolled verifier would be a second,
weaker JVM.

**P1.4 — shipped as planned**, plus two extra fixtures (see P1.5).

**P1.5 — shipped as two operators, not one.** Per the "do both" decision, the stage-removal operator
is a pair: `bradley.REMOVE_STREAM_FILTER` (call-swap, streams, needs no lookbehind) and
`bradley.REMOVE_STREAM_FILTER_STRICT` (deletes the argument expression, buffers the method). Both are
verified end to end in the corpus (`fixture-operator`, `fixture-operator-strict`). The limit found
along the way — exactly one buffering id per run — is recorded in `contracts/P1.5.md` Amendment 3.

**P1.6 — reduced, not skipped.** The property test is a 49-line `@Test` (`FrameModelPropertyTest`),
not the ≥10k-case rewrite property the plan named. Because there is no separate verifier to
property-test (the JVM is the verifier), "a rewrite must either verify or be rejected" is expressed as
the blind test `everyEmittedMutantPassesTheJvmVerifier` plus the strict operator's refusal tests. The
10k random-rewrite property is deferred until a second operator family motivates a real in-repo
verifier.

**P1.7 — shipped in full.** All five scripted gates are real and each proven against a planted
violation via `selftest_gates.sh` (13 cases). `check_dogfood` remains a stub by design: it runs mutation testing on our own
operators, which needs a second operator family to make the dogfooding meaningful rather than
self-referential.

**Resolved for G2 — delete.** The `core` substrate (`FrameModel`, `TypeHierarchy`) and `api`'s
`TypeRef`/`Site` were dead code, and under the YAGNI directive (now §2.3) dead code is debt to delete,
not an asset to keep. They are removed: the operators keep their `RemoveStreamStageBase` simulation in `src/main/java`, the `assertNoPitDependency` guard goes with the module it guarded, and a shared substrate
will be extracted only when a second operator family shows the common shape. No PIT-free layering is
required — this is an enhancement to PIT and is coupled to its SPI by design.

**Resolved — flatten to a single module (2026-12-03).** A project with one submodule is a parent
wrapper with nothing to orchestrate. `pit-adapter` was dissolved into the root `src/main`/`src/test`,
`cli` deleted (a placeholder for P3.2 with no behaviour), and `corpus/` demoted from a Gradle module
to a plain fixtures directory driven by `scripts/corpus.py`. The build is now a flat single-module
`java-library` project; `settings.gradle` includes nothing.

**S7 — adversarial review (2026-12-03), verdict: could not break it.** A fresh-eyes review drove both
operators through real fixtures and attacked every Obligations-table invariant plus Amendment 2:
chained and nested stages, method-reference vs lambda vs field-read vs constructor predicates,
duplicate `aload` instructions, `Optional<Stream>` receivers, `try/finally`, `try`-with-resources,
`synchronized`, loops, switches, ternaries and lambdas with captures. Every invariant held — no
valid-but-wrong mutant, no false refusal, correct line/ordinal positions, and a clean refusal
(named, reason "jump target") where the argument spans a jump. Findings recorded as
`docs/history/contracts/P1.5.md`-adjacent evidence in the review transcript; no contract changes were forced.

**Why this phase is the real risk:** it is the first place where wrong code compiles, produces no
mutants, and reports success.

### Phase 2 — Operator families (10–16 S, G3)

Derived from the role catalogue, in dependency order. Each family is one change with its own
corpus delta.

| Order | Family | Notes |
|---|---|---|
| P2.1 | Removal roles: `SELECT`, `ORDER`, `DISTINCT`, `LIMIT`, `SKIP` | the bulk of the value; catalogue-driven, so coverage grows by data |
| P2.2 | Permutation: `SWAP_PARAMS`, `SWAP_ALL_MATCH`, reactive combinator swaps | needs C2's generic resolution; three distinct deltas, one template |
| P2.3 | Construction: `ASSEMBLE`/builder chains | restricted to return-type == owner-type, which is a correctness condition |
| P2.4 | Screening mutation (C6) with the constant lattice | also the screening tier |
| P2.5 | Environment mutants: clock, locale, charset, env | small, high signal, finds real bugs |
| P2.6 | ~~Declarative/annotation mutants (C10) + relocation (C4) + the applicability matrix~~ | **dropped 2026-12-05** — reader-not-in-test, batch-not-per-annotation; see `contracts/P2.6.md` |
| P2.7 | Operator table generated from the catalogue | docs cannot drift from code |
| P2.8 | Predicate operators: `REMOVE_PREDICATE_NEGATION`/`_AND`/`_OR`, `SWAP_PREDICATE_OR`/`_AND` | owner `java.util.function.Predicate`; picks up P2.2's `SWAP_PREDICATE` deferral |
| P2.9 | Argument-count mutation: `VARARGS`, `ONE_LESS_PARAM` | drop the last varargs argument; swap to the one-fewer-argument overload |
| P2.10 | Reactive operators: `SWAP_MAP` (concatMap ↔ flatMap ↔ switchMap) | owner Reactor `Flux` + RxJava 3 `Observable`/`Flowable`; picks up P2.2's `SWAP_MAP` deferral. `REACTIVE_RETURNS` dropped (DESIGN §9 — C6 lattice supersedes it) |
| P2.11 | `FIELD_WRITES` — remove writes to non-static fields | Arcmutate marks it outside `EXTENDED`; setter noise handled by `excludedMethods` |
| P2.12 | Reactive two-way flattening swap: `SWAP_MAP_MUTINY` (`flatMap` ⇄ `concatMap`), `SWAP_MAP_AKKA` (`flatMapConcat` ⇄ `flatMapMerge`) | owner `io.smallrye.mutiny.Multi` / `akka.stream.javadsl.Source`+`Flow`; Akka is arity-changing. Isolation is a first-class invariant |

**DoD:** for each family — corpus delta explained; no invalid bytecode (verifier runs in CI over
every generated class); kill counts on both fixtures recorded; `docs/agent/DESIGN.md` operator table
regenerated rather than hand-edited.

**G3 question**: does each operator family demand a fix no other family demands — does every
family point at a code change the others do not? A family whose fix is always entailed by a
sibling's (the same test, guard or handled case closes both) adds volume, not signal; if any
family is fix-redundant the catalogue is wrong and this is where to stop and rethink. Evidence
is the kill-set data — the computable proxy — informing a human fix-distinctness audit: read
which tests kill which mutants per family, and judge whether any two families point at the same
change. Not a survivor count, not a clustering step, and not "does it find things PIT's defaults
miss" (that is the premise, not the gate).

### Phase 2 — checkpoint (2026-12-06)

Where the phase landed against the table, and the G3 outcome.

**Shipped as planned.** All operator families (P2.1 removal roles, P2.2 permutation, P2.3
chained-call, P2.4 screening, P2.5 environment, P2.8 predicate, P2.9 argument-count, P2.10
reactive, P2.11 field writes, P2.12 reactive two-way) are implemented, corpus-covered, and the
full gate is green. P2.6 (declarative/annotation mutants) was dropped on its own merits
(`contracts/P2.6.md`); P2.7 (generated operator table) shipped as `docs/operators.md`.

**G3 — signed.** The fix-distinctness audit read the catalogue in *fix* terms (what code change
does each surviving mutant demand). Three candidates examined and accepted:

1. **swap vs strict** (stream/chained/field-writes) — fix-distinct, both kept: swap keeps the
   argument evaluated (fix = "test the result"), strict deletes it too (fix = "test that the
   argument is evaluated"). The strict forms' buffering co-selection constraint is operational,
   not a reason to drop the detection.
2. **`SWAP_MAP` / `SWAP_MAP_MUTINY` / `SWAP_MAP_AKKA`** — fix-identical but disjoint by owner; a
   tested codebase uses one reactive implementation, so only one fires per project. Kept; future
   feedback may revisit.
3. **`SCREENING_*`** — the coarsest fix ("is this method's output observed at all"), and that is
   its role: a screening tier flagging unobserved methods (dead code or untested contract), not a
   defect-finder. The family was renamed `extreme` → `screening` so the name states the intent;
   the separate `intent` attribute was therefore redundant and reverted.

### Phase 3 — Identity (5–8 S)

**Re-scoped (2026-12-06).** The policy surface (P3.2/P3.3/P3.4) was deferred: it exists to express
policy that goes beyond what PIT's own config already covers, and that policy — equivalence
baselines, history reuse, resilience scoping, environment scoping — is all later-phase work.
Building annotation/config/explain machinery before any such policy exists is premature; each
annotation will be built with the feature that consumes it.

| Work item | Deliverable |
|---|---|
| P3.1 | Identity (C3) incl. semantic anchors and ordinal-within-line; refactor survival test |
| ~~P3.2~~ | `--explain` — **shipped** (2026-12-15, FULL): report option on the `bradley` feature; two switches (console logging, trace file) + effective policy with origins + per-mutant provenance (`decisions.md`; contract `P3.2.md`) |
| ~~P3.3~~ | Config file — **shipped** (2026-12-15, FULL): the state and gating settings on P8.2's TOML surface — `history`, `coverage` and `domain` tables for `historyPath`/`coveragePath`/`coverageRetention`/`domainFailThreshold`, params > config > default, plus the enumeration of what can be configured (`decisions.md`; contract `P3.3.md`) |
| ~~P3.4~~ | Annotations — **shipped** (`@Stake`, `@Survivable`, `@Domain` on the annotation resolution pipeline); precedence `config > annotation > default`; no live config/annotation overlap today |
| ~~P3.5~~ | Exclusions — **shipped** (2026-12-15, FULL): glob-only exclusion surface (`excludeGlobs` parameter / `exclusions.globs` config key) at the collection seam; every excluded mutant records the matching pattern, surfaced in the report's exclusions section and the explain trace; PIT's `excludedClasses`/`excludedMethods` stay engine-level selection (`decisions.md`; contract `P3.5.md`) |

**DoD:** extract-method a fixture class and mutant identity survives; ordinal-within-line is stable
across two runs and two JDK versions; `check-corpus` stays green.

### Phase 4 — History and the longitudinal record (6–10 S)

| Work item | Deliverable |
|---|---|
| P4.1 | Append-only delta log (DESIGN §6.5), `configHash` enforced by schema |
| P4.2 | Transition computation + the seven-row transition table |
| P4.3 | Query surface: trends, mutation debt age, operator yield |
| P4.4 | Structural analyses: orphan tests, equivalence clusters, operator-role × class matrix (test-cluster redundancy deferred to Phase 5 — needs the full kill matrix) |

(Reuse with statistical self-verification was here as P4.5 and depends on P6.1 — moved to P6.5.)

**DoD:** a fixture where one assertion is deleted produces exactly one `KILLED → SURVIVED`
transition and nothing else; two identical runs produce an empty transition set; the log grows by
change, not by mutant count (measured on both fixtures).

### Phase 5 — Scope and gating (4–6 S, G4)

| Work item | Deliverable |
|---|---|
| P5.1 | Change-scope selectors (C8) over `git diff`, with the three presets |
| P5.2 | SARIF writer, validated against the schema |
| P5.3 | Baseline status diff + ratchet gate files |
| P5.4 | CI recipes for one platform (whichever the project uses) |

**DoD:** a fixture change that flips one boundary produces exactly one annotation on the right
line; a change touching only tests produces none and does not fail; a PR that introduces a survivor
fails, one that leaves the baseline alone passes. **Dogfood gate** (begun in Phase 1, blocking from
here): the tool is run over its own `core` and `api` modules, and every surviving mutant is either
killed by a new test or recorded in the backlog with a reason — no survivors left unexamined,
because they are exactly the blind spots of AI-written tests (this project's own thesis, applied to
itself).

**G4**: would this be used on the maintainer's own repository tomorrow? If no, the gap is named and
becomes Phase 6's first item instead of an unspoken debt.

### Phase 5 — checkpoint (2026-12-08)

**G4 — signed.** The maintainer answered the gate question affirmatively. Evidence behind the
signature, current as of this session:

- **Viability 1.000** on three external codebases (jsoup.nodes, commons-lang3.math, jimfs),
  re-verified against the post-adversarial-review build (`docs/research/G4-evaluation.md`).
- **Zero NON_VIABLE / RUN_ERROR / MEMORY_ERROR** across those runs — the engine fixes did not
  break bytecode generation on real code.
- The **dogfood gate now actually ratchets** (P1#7): it fails on a KILLED→non-KILLED regression,
  proven in both directions.
- The **adversarial review** (P1/P2/P3) findings are fixed and regression-tested.

The Phase 4–5 contracts (P4.1, P4.2, P5.1–P5.6) were flipped to `approved` in the same session.
Phase 6 (incremental analysis) is unblocked.

### Phase 6 — Incremental analysis (5–8 S)

| Work item | Deliverable |
|---|---|
| P6.1 | Fork `pitest/pitest-history`; `NOTICE`; replace the bytecode-hash key with the C3 identity |
| P6.2 | Dependency-closure invalidation from the constant pool |
| P6.3 | Test fingerprints and `run_tests[false]`-equivalent mode |
| P6.4 | Stability: identical keys across two JDK versions on identical sources |
| P6.5 | Reuse with statistical self-verification: sample ~1% of reused results and re-run them; fail the build when the mismatch rate exceeds a threshold (moved from P4) |
| P6.6 | *(optional CI/CD add-on)* Long-term metrics event series — two independent append-only series: one JSON line per run (mutation score, per-status counts, mutant total, duration, timestamp, commit sha when git is present), and one per-class line per run (line coverage), each with its own retention (N events or T days). The aggregate record that survives the reuse cache's N=1 prune. |

**DoD:** two runs on unchanged code reuse everything and take seconds; a change in a transitive
dependency re-analyses the dependent; keys are identical across two JDK versions (the test the
upstream plugin documents itself as failing).

**Follow-up (after P6 lands):** raise an issue + PR against upstream PIT to expand the history SPI
(mutant-level filtering and prioritisation hooks, not just the class-hash `History` SPI), so the
fork's capability feeds back upstream rather than staying a fork. Only after our own impl exists and
is proven — we upstream a working interface, not a proposal.

### Phase 6 — checkpoint (2026-12-10)

**Complete.** All six items shipped and gated:

- **P6.1–P6.5** (incremental reuse) landed earlier: `History` fork, dependency-closure
  invalidation (`ClosureHash`), test fingerprints, cross-JDK key stability, and statistical
  self-verification (`verifyRate`) — proven by `:checkReuse` and `:checkCrossJdk`.
- **P6.6** (long-term metrics event series) shipped this session: two independent append-only JSONL
  series — a mutation line per run (score, per-status counts, mutant total, duration, timestamp,
  commit sha) and a coverage line per covered class (covered/total line counts) — each with its own
  retention, wired through `metricsPath`/`metricsRetention` and `coveragePath`/`coverageRetention`
  features on the bradley listener and proven end-to-end by `:checkMetrics`. Contract `P6.6.md` is
  `approved`.
- The upstream follow-up above remains open (deliberately — it is post-P6, not part of it).

### Phase 7 — Execution economy (3–6 S, conditional)

Prioritisation and killing-test memoisation first; measure. The accelerated runner is built **only**
if the measurement shows test-execution overhead dominating after Phase 6. Default expectation: it
is not worth the maintenance.

### Phase 8 — Source attribution and Kotlin (8–14 S, opportunistic)

Gate: only if the project is being used on Kotlin code. SMAP rewriting, synthetic classification,
name reconstruction. Everything here is an implementation of an interface that already exists.

The config-vision follow-ons ship on this line too: the TOML surface (P8.2, extended by P3.3), the
canned mutation sets (P8.4, 2026-12-15 — user sets files selected through PIT's `--mutators`), and
the env-specific profiles (P8.5, 2026-12-15 — profiles file named by `-Dbradley.profiles`,
selected through PIT's `--mutators`). P8.6 (2026-12-15) ships the DESIGN §5 access-path model —
typeRole inference, the applicability matrix with recorded reasons, relocation targets and the
derived reporting taxonomy (`checkAccessPath`; contract `P8.6.md`) — the substrate D3's
access-path-derived remediation consumes.

### Phase 9 — Open-source readiness (2–4 S, triggered)

Triggered by the decision to publish, not by the roadmap. Licence headers verified, `NOTICE`,
`README` with an honest capability table, `CONTRIBUTING`, CI matrix over two PIT versions and two
JDKs, no secrets or paths in history, name and trademark checked. The naming doc lives outside the
repo.

---

### Dependency order

The phases are ordered by dependency, not by appeal. Stated as edges, because a roadmap bar chart
hides an inversion:

- **The single frame model gates the operators.** `RemoveStreamStageBase` (C2's stack simulation, in the
  root `src/main/java`) has no dependencies and every operator uses it. It already exists, so P2's
  operator families build on it rather than waiting for it.
- **Checks gate the first feature.** P1.5 (the first operator) is graded by the scripts from P1.7,
  so **P1.7 comes before P1.5** — corrected here; the table order was wrong.
- **Spikes gate the expensive families.** P0.6 (resilience) is the remaining gate; P0.3/P0.4 ran and
  their answers did *not* unblock P2.6 — the item was dropped on its own merits after the spikes
  answered (see `contracts/P2.6.md`). A spike that fails deletes a work item rather than delaying it —
  that is its purpose.
- **Identity gates the lie-detection.** P3.1 (C3 identity) gates P4 (history keys), P5.1 (change
  scope) and P6 (reuse). It is why it comes before any reporting: a report keyed on an unstable
  identity is worse than no report.
- **Policy gates the gate.** P3.3 (config) and P3.4 (precedence) are inputs to P3.2 (`--explain`)
  and to P5.3 (baseline + ratchet).
- **Transitions gate the diff.** P4.2 (transition table) gates P5.3: a status diff is meaningless
  before statuses are comparable across runs.
- **Measurement gates the optimisation.** P6 must be merged and measured before P7; the accelerated
  runner is a conditional, not a phase.
- **P8 depends on nothing scheduled and gates nothing.** Correctly last and correctly optional.

**Two corrections this exposed:**

1. **P1.7 before P1.5** (above) — otherwise the first operator is graded by nothing.
2. **P4.5 (reuse with statistical self-verification) moves to Phase 6 as P6.5.** Reuse needs a
   working history store, which is P6.1; it was scheduled two phases before its own dependency.

**One gap this exposed: resilience mutants have a spike (P0.6) and no home.** If P0.6 passes, the
largest capability gap in the design has no phase, and it would otherwise appear as unplanned work
mid-Phase-2. Assigned as **P2.8**, conditional on P0.6, so it is either scheduled or explicitly
dropped at G1.

---

## 6. Roadmap

```
Phase  0  ██                        ground truth                    G1
Phase  1    ████                    substrate + one operator        G2
Phase  2        ████████            operator families               G3
Phase  3                ████        identity, policy, explain
Phase  4                    ██████  history, transitions, trends
Phase  5                          ██ scope, SARIF, gates           G4
Phase  6                            ████ incremental analysis
Phase  7                                ░░ conditional: economy
Phase  8                                  ░░░░ Kotlin (gap-driven)
Phase  9                                      ░░ publish (triggered)
```

| Milestone | Definition                                                        | Phase |
| --------- | ----------------------------------------------------------------- | ----- |
| **M0**    | Six questions answered, scope adjusted to the answers             | 0     |
| **M1**    | One operator mutates, PIT kills it, a human has read the bytecode | 1     |
| **M2** | The operator catalogue is fix-distinct: each family demands a fix no other family demands | 2 |
| **M3**    | Usable daily: policy in source or config, explained               | 3     |
| **M4**    | The tool tells you what changed and why, not just a score         | 4–5   |
| **M5**    | Reuse is correct across machines and JDKs                         | 6     |
| **M6**    | Publishable                                                       | 9     |

Rough shape: M1 is ~15–18 sessions in; M4 is ~35–45; M5 ~45–55. Treat those as order-of-magnitude,
not commitments — the substrate phases are where estimates lose their meaning, and Phases 0 and 1
are deliberately allowed to run long because they are cheap to extend and expensive to get wrong.

---

## 7. Risk register

| Risk | Likelihood | Mitigation |
|---|---|---|
| **Co-authored oracle** — test and implementation born from the same misreading, agreeing with each other | high | expectations fixed before code (§2.2); oracle cited per test; red-first evidence; adversarial review |
| **Review theatre** — a large diff gets skimmed and approved | high | ~400-line diff budget; fresh-session self-review; findings recorded |
| **Hallucinated API** — code compiles against a remembered signature that does not exist | high | read source or jar signatures first; compile before claiming; P0 answers recorded before use |
| **Silent no-op operator** — generates no mutants and reports success | high | corpus delta required per family; property test on the verifier; mutant counts asserted, not eyeballed |
| **Invalid bytecode** — fails later as a mysterious test error | medium | verifier in CI over every generated class; `CheckClassAdapter` as the gate, not a debug tool |
| **Over-engineering** — helpers, options, abstractions nobody asked for | high | DESIGN §9 kill list; one capability per change; G2/G3 scope discipline |
| **Suppression that hides a real gap** | medium | mutate on uncertainty; every suppression carries a reason and is counted in the report |
| **PIT SPI drift** | medium | pin the range, CI against two versions, keep each concept behind our own interface so a change costs an adaptor |
| **Identity migration later** | high if deferred | C3b designed in Phase 3, never retrofitted |
| **History rot** | medium | source-addressed keys; sampled re-verification fails the build |
| **Plan becomes the product** — too much documentation, no code | medium | each phase's first commit is code or a corpus, never a document |
| **Scope creep from a good idea mid-phase** | high | it goes in `docs/agent/DESIGN.md §8`, not in the branch |

---

## 8. Tracking

- One checklist per phase, in the tracker of choice, mirrored from §5.
- `docs/agent/DESIGN.md` is updated at every gate, not continuously — a design doc that changes daily is a
  diary.
- A single `docs/history/decisions.md` holds one-paragraph records for decisions that were not obvious,
  appended at the moment of the decision, with the alternative that lost. No ADR ceremony beyond
  that.
- Anything learned about PIT's behaviour belongs in the skill's reference, not in prose buried in a
  commit message.
