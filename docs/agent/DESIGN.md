# Mutation testing plugin suite — design

**Status:** design, pre-implementation
**Working directory:** repository root of the new project (path deliberately omitted; the
product name is undecided and no naming is committed in this document)
**Author:** Project maintainer
**Last updated:** 2026-12-03

---

## 1. Premise

A commercial mutation-testing product for the JVM exists as a set of closed-source plugins
over the open-source PIT engine. It adds operator coverage for modern Java, framework
awareness, incremental analysis and CI integration, priced per seat.

This project reimplements the *capability* from a different starting point:

- **Public sources only:** the open-source PIT project (Apache-2.0), its published plugin
  API, and the academic literature on mutation testing. No licence, no vendor contact, no
  inspection of vendor binaries or source.
- **No engine is written.** PIT already is the engine. The work is a plugin suite against
  PIT's extension points, which is structurally how the commercial product is built too.
- **Independent derivation.** Operator semantics are derived from published fault-model
  research, not from vendor documentation. Vendor feature lists were used only to establish
  *what capabilities exist*, not *how they behave internally*.

Clean-room posture: separate the capability list (public, observed) from the
implementation (derived from PIT's SPI and the literature). Use our own taxonomy, naming
and configuration vocabulary. Do not reproduce vendor documentation text. If this becomes
commercial, have counsel review the derivation trail.

## 2. Non-goals

- Writing or forking a mutation engine.
- Writing Maven/Gradle build plugins. PIT's own build plugins already load tool-classpath
  and project-classpath plugin jars.
- Baseline support for PIT versions before 1.22 (the release where PIT's plugin packaging
  and history relocation settled).
- Android/Robolectric support.
- Cloning vendor-specific output formats (`gitci`). See §7.4 for the replacement.

## 2.5 Repository conventions

- **Standard layout.** The project is a flat single-module build: the operators live in the root
  `src/main/java` and `src/test/java`, and `corpus/` is a fixtures directory (each `fixture-*` a
  source tree compiled by `scripts/corpus.py`), not a Gradle module. The only `.java` files outside
  this layout are the gate-spec fixtures under `scripts/fixtures/spec/`, which are string inputs
  to `check_spec.py`, not compiled source.
- **No vendored reference code.** PIT's source (or any third-party implementation) is never copied
  into the repo; it is read from the pinned sources jar, extracted once to `~/.cache/pit-src/<ver>`
  (see §10). The only committed binary is `gradle/wrapper/gradle-wrapper.jar`.

## 3. Core thesis

The commercial product's feature list is not a list of features; it is three cost levers:

1. **Fewer mutants** — don't generate or don't report useless ones.
2. **Fewer test executions** — select, order, group.
3. **Cheaper executions** — strip framework and engine overhead.

The second thesis is about fault models. PIT's default operators model **substitution**
faults: `a+b` → `a-b`, `<` → `<=`. Those are the bug classes of imperative Java 5. Modern
code's defects are mostly **omission** (a pipeline stage never happens, a builder call is
never made) and **permutation** (the wrong higher-order function, two same-typed arguments
swapped). Those cannot be expressed by mutating an arithmetic instruction, which is why
"extended operators" exist as a category at all.

The third thesis is that the durable asset is not the report. It is the **mutant→test
matrix over time**. Both existing products persist mutation results only as a cache, so the
only question they answer is "can I skip this work?". Everything in §8 follows from keeping
that matrix and querying it.

---

## 4. Concepts

Each concept below is stated as a mechanism, not a feature. The vendor's version of the
capability is noted where it clarifies the boundary of what is being replaced.

### C1 — Contract mutation

An operator is not a rule about opcodes; it is a claim about the **semantic role** of a call
site. `Stream.filter`, `Mono.filter` and a hand-rolled `IterableUtils.filtered` share a
role: predicate selection. Removing the call removes the stage.

Implementation: a **role catalogue** held as data, with operator families generated from
roles rather than written per API. (The catalogue is not yet materialised as data; today each
operator is a hand-written factory, and the shipped set is listed in
[`operators.md`](operators.md), generated from the factories so it cannot drift.)

```java
enum Role { SELECT, TRANSFORM, ORDER, DISTINCT, LIMIT, SKIP, ASSEMBLE,
            FAIL_FAST, MATERIALISE, REDUCE, MERGE, TEE, SANITISE, AUTHORISE }

record RoleEntry(String owner, String method, Role role, Set<String> arities) {}
```

Consequences:

- Adding Guava, Vavr, Reactor, RxJava, Kafka Streams or JPA coverage is a data edit.

**Reactive framework coverage (decided 2026-12-05).** The JVM reactive frameworks are few and
stable — Project Reactor, RxJava 3, Akka Streams, SmallRye Mutiny, and (coroutine-based) Kotlin
Flow. Support them *per framework*, not through one forced universal abstraction: the
owner/method/descriptor surface differs per framework, so each is a role-catalogue row plus, where
the fault model is reactive-specific (the flattening-combinator swap, P2.10), a per-framework
operator table. Each framework's tests live in their own package and evolve independently. The
*mutation* side is a data edit; the *killing* side — testing reactive streams — is the difficult
half and needs its own analysis using each framework's test tooling (StepVerifier, TestObserver,
TestSink, AssertSubscriber).
- **Users can register their own roles.** This is the headline differentiator: the operator
  set becomes extensible input rather than shipped code, which a closed product structurally
  cannot offer.

**Validity rule, stated once instead of per operator:** a removal is legal iff the resulting
instruction sequence is stack- and type-correct. Removing a call that returns the receiver's
own type is safe after popping receiver and arguments. This is also why "builder chains"
mutations must be restricted to methods returning the owner type — that restriction is a
correctness condition, not a heuristic.

### C2 — Type and stack model

To decide "is this call's result assignable where its receiver was", the operator needs a
source-level type shadow of the operand stack, including generic signatures. Erasure is
insufficient for argument swapping (`List<A>, List<B>` erase to `List, List`) and for
self-typed builders.

Implementation (as shipped in P1.5): the operative model is `RemoveStreamStageBase` in the root
`src/main/java` — a
hand-rolled simulation over the buffered method that tracks operand-stack **depth and erased shape**
(character kinds: `I`, `J`, `F`, `D`, `R`) per instruction, and records the stack at each jump target
so a join whose predecessors disagree is refused rather than guessed. This is the model the operators
actually use. An earlier `core.FrameModel` (straight-line, `TypeRef`-based, no joins) was built
speculatively and deleted under the YAGNI directive once it proved unused — see the Phase 1 checkpoint
in `docs/agent/PLAN.md`. There is exactly one frame model now: this one.

**Generic signatures — not implemented (deferred).** The generic-signature half of this model is not
built: the operators track erased shape only, so `SWAP_PARAMS`'s generic-type check (P2.2 O4/I2) is
deferred to a type-inference subsystem. The reason it cannot be a small fix, and the trigger to
revisit, are recorded in `docs/history/decisions.md` (2026-12-04). Erased shape satisfies every operator
shipped so far — removal and frame-neutral name swaps need no generic reasoning.

Testability rule: operators are unit-testable by driving them through PIT's own `GregorMutationEngine`
over fixture classes and loading each generated mutant in a throwaway class loader so the JVM's
verifier — not a hand-rolled check — decides legality. The `Site`/`Rewrite`/`Operator` abstraction was
**not** built: the two Stream operators are direct `MethodMutatorFactory` implementations, and a shared
substrate will be extracted only when a second operator family shows the common shape.

**What the pinned jar actually ships (verified 1.30.2, `pitest-1.30.2.jar`).** Available under
`org.pitest.reloc.asm`: core (`ClassReader`, `ClassWriter`, `Frame`, `MethodWriter`, `Type`),
`commons` (`AnalyzerAdapter`, `GeneratorAdapter`, `InstructionAdapter`), `tree`, `signature`.
**Absent**: `tree.analysis` (`Analyzer`, `SimpleVerifier`) and `util` (`CheckClassAdapter`). So the
original plan — "validate with `Analyzer`/`CheckClassAdapter`" — was not buildable against the
artifact we consume, and `FrameModel` cannot be an ASM `Analyzer` subclass.

Revised mechanism (as shipped): simulate the stack by hand over the buffered method, and verify a
generated mutant by loading it in a throwaway class loader — the JVM's own verifier is the authority,
and it needs no ASM utility classes. `AnalyzerAdapter` is available but was not used: it reports
depth, not shape, and the operators needed shape to refuse a join whose branches disagree. Frame
recomputation is already PIT's own path: `GregorMutater` writes through `ComputeClassWriter` with
`COMPUTE_FRAMES` (`bytecode/FrameOptions.java`), so a frame-neutral rewrite (the call-swap operator)
needs no frame work at all, and the strict operator deletes whole instructions before the writer
recomputes.

### C3 — Location and identity

Every user-facing operation — report, exclusion, change scoping, PR annotation, history
reuse — is addressed by *source position*. Therefore mutant identity is:

```
(class, method, sourceLine, operatorKind, ordinalWithinLine)
```

extended in C3b with a semantic anchor for cases where a line is not meaningful.

Four site kinds:

| Kind | Source of position | Used by |
|---|---|---|
| direct | `LineNumberTable` | ordinary instruction mutants |
| synthetic | anchored to the annotated element's first line, with anchor kind recorded | annotation/declaration mutants (C10) |
| relocated | mapped from a copied instruction back to the defining function | inline functions (C12) |
| semantic | `(class, method, operatorKind, occurrence)` — no line at all | suppressions that must survive reformatting |

`ordinalWithinLine` exists to resolve "two mutants on line 42", which otherwise makes
baselines flap.

**C3b — Identity must survive refactoring.** Line-number identity invalidates all history on
an extract-method or a rename, and turns a PR baseline diff into hundreds of false "new"
mutants. Identity is keyed on *method content hash + delta signature* (C5), matched across
refactors. This must be designed in from the start; retrofitting identity is a migration.

### C4 — Access paths and mutant relocation

Noise is not a property of an operator; it is a property of the **access path** of the code
being mutated. `FIELD_WRITES` is only noisy when the mutated state is read through a path
bytecode cannot see.

| Access path | Detection | Fate |
|---|---|---|
| direct bytecode read/write | field get/put present in analysed code | mutate in place |
| reflective / container-mediated | field never read directly, but the type carries a framework contract: `@ConfigurationProperties`, `@Entity`/`@Column`, Jackson property annotations, `@Bean`-produced objects accessed by injection, records at a serialisation boundary | **relocate**: mutate the declaration that defines the behaviour (rename the binding prefix, change the column mapping, drop the annotation) |
| framework-generated | Lombok `@Data`/`@EqualsAndHashCode`, Kotlin synthetics, bridges, `access$` | **relocate** to the generating annotation, or drop with a recorded reason if inexpressible |

The vendor and PIT both *filter* these cases (Lombok filters, Kotlin null filters). Filtering
deletes the signal. Relocation gets it from the place where it is real.

Worked example — a `@ConfigurationProperties` holder with setters:

- `FIELD_WRITES` on `setTimeout` survives, because nothing in the analysed bytecode reads the
  field; binding is reflective and consumers are elsewhere. The mutant is **unfalsifiable**,
  not a test gap.
- Relocated mutant: `prefix = "server"` → `prefix = "serveX"`. Binding stops applying;
  any test asserting a configured value fails. One mutant, real signal, replacing N
  surviving setter mutants.

Worked example — `@Bean`:

- annotation dropped → bean not registered → context or injection fails → killed by any test
  that boots the context.
- setters on the returned object → reflective path, suppress with reason.
- the `@Bean` method's own body → direct code, mutate normally.

### C5 — Constants, delta signatures, equivalence and subsumption

Two mutants can be redundant in two ways — **equivalent by construction** (a `filter` removed
and a predicate returning `true` are the same no-op) or **subsuming by kill set** (killing A
always kills B) — and a third, stronger way that is the one an operator must actually earn its
place against:

- **Subsuming by fix.** The *fix* for B is entailed by the fix for A — the same test, the same
  guard, the same handled case. If two operators each point at a gap but the code change that
  closes it is identical, one of them is redundant: a codebase that trips B but not A is one
  where A's fix was never applied, and the "never applied" case is already covered. The product
  is not how many mutants die but what *change* each surviving mutant points at that no other
  mutant points at — so redundancy is measured at the fix, not at the detection or the kill set.
  Kill-set subsumption is a proxy for this; fix-subsumption is the thing itself, and it is the
  criterion an operator family is audited against at G3.

Give every mutant a canonical **behavioural delta signature** and dedupe on equality:

```
delta("filter removed @42")      = SELECT-ALWAYS-TRUE(stream@42)
delta("lambda returns true @45") = SELECT-ALWAYS-TRUE(stream@42)   -> collapse
delta("skip removed @50")        = OFFSET-ZERO(stream@50)
```

Resolve lambdas and method references across classes via the constant pool — the vendor's
implementation stops at class boundaries.

Classical subsumption (drop a mutant whose killer set is a superset of another's) is computed
from the persisted mutant→killing-test map; the data exists once §8 lands. Both mechanisms
are behind flags and always report suppressed mutants with a reason, so they stay auditable.

### C6 — Screening mutation as a screening tier

Replace a whole method body with a type-correct constant ("screening" mutation). The vendor
positions this as an on-ramp for first adoption; the better use is as a **cheap screening
pass**: rank methods by test strength, then spend line-level mutation only where the screen
says it matters. Whole-body mutants are near-uniformly killed or uniformly survived, which is
what makes them a good filter.

Constant lattice per type: primitive zero/false; `null` for references **except** where the
convention is an empty instance — `String` → `""`, collections → empty immutable,
`Optional`/`Mono`/`Flux`/`Stream` → empty. Generating `null` for a reactive return is the
mutant everyone filters out, and is the reason the vendor needed a separate "reactive returns"
stabiliser operator. Folding the lattice in deletes that operator.

### C7 — Incremental analysis

Three distinct problems: identity that survives recompilation (C3b), invalidation, and test
selection.

**The vendor's documented pitfall:** history is keyed on bytecode hashes, so results produced
by a different javac version or platform are not reusable, and shared history silently rots.

Our design:

- Key on source-addressed identity plus the **source text hash of the enclosing method**. A
  different JDK recompiling identical source produces identical keys. Bytecode never enters
  the identity.
- **Invalidation by dependency closure**: collect referenced types from the constant pool and
  invalidate transitively. PIT tracks only super and outer classes and documents that its
  assumption is unproven.
  - Virtual dispatch is **CHA by default** — fold every subtype of a virtual call, instantiated or
    not — because dependency injection and reflection can supply a subtype with no static `new`, and
    folding only instantiated subtypes would silently miss an impl change.
  - **RTA is opt-in** via an `RtaPolicy`: a glob list of RTA-safe declared types (`rtaSafeTypes`) or
    a global closed-world flag (`rtaClosedWorld`). A closed-world type is one whose concrete
    receivers are known to be `new`-ed in code, so only instantiated subtypes are folded — a precision
    optimisation, never the default. Asserting closed-world wrongly is a silent soundness hole.
- **Test fingerprints** over test class, its method bodies and fixtures.
- **Stated confidence contract**, surfaced in the report: `history: reused 1203, verified 12,
  invalidated 87`.
- **Statistical self-verification**: re-run a random ~1% of reused results each build; if the
  sampled mismatch rate exceeds a threshold, fail rather than trust the cache. This converts
  an unquantified assumption into a measured one.

Starting point: fork `pitest/pitest-history` (Apache-2.0, explicitly seeking a maintainer).
Inherit a working store, replace its key function and file format. Keep the `NOTICE`.

### C8 — Change scope as an algebra

The vendor ships three hardcoded modes (changed code, changed tests, both). Generalise to
composable selectors — `changedLines ∪ changedClasses`, `∩ notGenerated`,
`∪ newlyCoveredByTests`, `− baselineStatus` — with the three modes as presets. Selector chains
make things the vendor cannot express trivial, e.g. "lines changed since the last successful
mutation run" rather than "since origin/main".

**Status-diff gating** is the missing decision feature: a review needs "this mutant is *newly
surviving*", not "328 mutants survived". Baseline file plus delta, gate on regressions only.
This is the difference between a report and a usable gate.

### C9 — Test execution economy

Cost is dominated by JVM start and framework initialisation per test, not by test bodies.

- **Killing-test memoisation**: mutants in one method are usually killed by the same test.
  Cache the last killer per `(class, method)` and try it first. Nearly free.
- **Adaptive prioritisation**: learn per-operator kill rates by test from history and order
  candidates accordingly. PIT exposes a prioritiser hook; a learned ordering beats a static one.
- **Accelerated runner** (last, optional): a replacement test plugin that executes the
  supported JUnit 5 subset directly, degrading to the full engine when unsupported features
  appear. Highest maintenance risk on the list; C7+C8 deliver most of the per-PR speedup for
  far less.

**SPI note (verified 2026-12-16, PIT 1.30.2 / 1.29.10).** PIT's `TestPrioritiser` assigns tests to
a mutant once, before any mutant executes, and receives no results (`docs/history/decisions.md`
2026-12-16). Killing-test memoisation is therefore not reachable from a plugin; only static or
prior-run ordering is. A learned per-kill order needs an upstream hook, or the accelerated runner.

### C10 — Declarative surfaces — REJECTED (2026-12-05)

Dropped as a mutation-operator family: annotation mutants are observable only when a test exercises
the *reader*, not when it covers the annotated element, and container-read annotations are verified in
batch (boot once) rather than per annotation. Full rationale in `contracts/P2.6.md`. Kept here as a
record; the separate "annotation testing framework" idea is parked in §8.

In annotation-driven code, behaviour is declared rather than executed: validation constraints,
authorisation, response status, serialisation, persistence mapping, transaction boundaries,
bean wiring. Bytecode mutation cannot see any of it, so the mutant is "delete the annotation".

An **annotation role catalogue** mirrors C1, with an `accessModel` attribute per entry
distinguishing three jobs:

1. **target** — removing it is a mutant (`@Min`, `@PreAuthorize`, `@JsonIgnore`, `@Bean`);
2. **classifier** — it marks a type as reflectively accessed, generated, or a config holder,
   which gates which operators are meaningful there (C4 applicability matrix);
3. **anchor** — where a relocated mutation is placed.

The vendor ships this for Spring only, as three operators. The mechanism is
framework-agnostic: Jackson, JPA, JAX-RS, Micronaut, Quarkus and Jakarta Validation all fit,
and users can register roles.

### C11 — Test isolation as a pluggable quarantine hook

Framework test contexts cache state, so mutants are never executed and survive for the wrong
reason. The vendor's answer is a Spring-specific context clear, equivalent to a
`@DirtiesContext` on every test. The general concept: a `StateResetHook` SPI
(`beforeMutant`, `afterMutant`) with implementations for Spring context and caches, Guice
injectors, static singletons and thread-locals. Same concept, wider coverage, explicit
opt-out where tests genuinely depend on retained state.

### C12 — Source attribution

Not a Kotlin feature; a layer. Bytecode stops mapping 1:1 to source under inlining,
coroutines, default arguments, null intrinsics, bridges and generated members.

- **SMAP / JSR-45 rewriting** for inlined bodies: Kotlin emits `SourceDebugExtension` mapping
  copied instructions back to the defining function. Mutate the copy, re-attribute the mutant
  to the original, merge duplicates by best outcome.
- **Synthetic classification**: classify by signature, metadata and line table; relocate or
  drop before the report.
- **Name reconstruction**: report the enclosing source construct, not `lambda$foo$0`.

Build the interface generically even while only Java is implemented; C3 already requires
relocation for annotations, so the seam exists either way.

### C13 — Reporting as a decision layer

Mutation results must become a pass/fail decision, new-versus-existing deltas, and annotations
on the diff — not a score. SARIF is the output format: GitHub code scanning, GitLab and Azure
DevOps ingest it natively, so one writer replaces four bespoke integrations.

---

## 5. Access paths and the reporting taxonomy

Reporting four distinct non-killed statuses instead of one changes what a reviewer can act on:

| Status | Meaning | Reviewer action |
|---|---|---|
| SURVIVED | test gap | write a test |
| UNFALSIFIABLE | reflectively accessed state; relocated or not assertable in a unit test | none — not a failure |
| INEFFECTIVE | equivalent by construction (C5 delta equality) | none, or mark equivalent |
| DEAD | nothing reads this state at all | delete the code |

DEAD is arguably the most valuable output of the whole system, and it is free once the access
path is modelled.

### Applicability matrix

`(typeRole × operatorRole) → policy`, where policy ∈ {mutate, suppress, relocate}:

| typeRole (inferred) | fieldWrite | contractRemoval | declarative | screening |
|---|---|---|---|---|
| plain service | mutate | mutate | — | mutate |
| framework bean (injected) | suppress if reflective | mutate | mutate | mutate |
| config holder | suppress | — | mutate (relocated) | mutate |
| entity / DTO / serialised record | suppress | suppress | mutate | mutate |
| generated (`@Data`, `@Value`) | relocate to annotation | mutate | — | suppress |
| test double / wiring | suppress | — | mutate | suppress |

Inference is heuristic, so **default to mutate on uncertainty**, require an explicit recorded
reason for every suppression, and count suppressions in the report. A wrong classifier must be
visible, never silent.

---

## 6. History and the longitudinal record

### 6.1 Why

Mutation results are a time series about the test suite. Existing products persist them purely
as a cache. Kept, they answer the question teams actually have: **is my suite getting better or
worse, where, and why?**

Coverage is monotone and therefore blind. A suite can sit at 99% line coverage while its
ability to detect faults decays, because nothing measures the assertion — only the execution.
Mutation score over time is the only metric that drops when tests rot.

### 6.2 Transition table

This table is the product; everything else is plumbing.

| Transition | Diagnosis | Action |
|---|---|---|
| KILLED → SURVIVED | test erosion: assertion weakened or deleted, or code moved under a weaker test | headline regression; fail the PR |
| NO_COVERAGE → SURVIVED | a test now reaches the line and still cannot kill it | most actionable message the tool can emit |
| KILLED → NO_COVERAGE | test or path removed | usually intentional; confirm |
| SURVIVED, stable over N runs | known survivor / mutation debt | suppress from PR noise, keep in the debt ledger with age |
| KILLED by A → KILLED by B | which test does the work changed | benign, or early order-dependence warning |
| KILLED → TIMED_OUT | performance regression in test or code | separate signal, cheap to surface |
| KILLED → UNSTABLE_KILL | flaky or non-deterministic test | quarantine from the score, name the test |

### 6.3 Trends

- **Changed-code mutation score per commit cohort** — the only honest leading indicator.
- **Mutation debt age** and survival half-life: how long a newly introduced survivor lives
  before someone writes a test.
- **Operator yield over time** — feeds data-driven operator pruning.
- **Test criticality**: mutants that would become surviving if a test were deleted, weighted by
  risk. Answers "can I delete this test?" and "which three tests protect the payment path?".

### 6.4 Relationships

From the bipartite graph (mutants ↔ tests ↔ source ↔ ownership):

- **operator-role × class matrix**: if every ORDER-role mutant in one class survives, the
  finding is not "write more tests" but "nothing checks ordering here" — a writable assertion.
- **test clusters** by identical kill sets → redundancy; **orphan tests** killing nothing.
- **equivalence clusters**: survivors sharing a delta signature are one adjudication, not forty.
- **co-failure clusters**: one test killing everything in a class usually means a single broad
  golden-value assertion is doing all the work.

### 6.5 Storage

Append-only, **delta-encoded**, one record per run — not a snapshot per run:

```jsonl
{"run":"…","commit":"…","base":"…","configHash":"…","schema":1,"tool":"…"}
{"t":"KILLED>SURVIVED","m":"a/b/C#doIt@42:CONTRACT_REMOVE:0","test":"C#doIt_handlesEmpty"}
{"t":"NO_COVERAGE>SURVIVED","m":"a/b/C#doIt@57:CONDITIONALS_BOUNDARY:1"}
{"new":["a/b/D#x@12:CONTRACT_ORDER:0"]}
```

Rules:

- Growth is proportional to *change*, not to mutant count.
- `configHash` **must** cover the mutator set, active feature strings, and the RTA policy (the
  safe-type globs and closed-world flag), since all three change the reuse key. Without it, a config
  change reads as thousands of status transitions and the trend line is a lie. Enforce this in
  the schema, not in documentation.
- No timestamps in generated config; in the log they are required, but the log is append-only
  so it does not churn.
- Queryable by loading into an embedded database; the log remains the source of truth.

---

## 7. Policy in source, policy in config

### 7.1 Principle

Locality of policy. Central config drifts from code silently: a package rename makes an
`excludedClasses` glob match nothing and nobody notices. Annotations travel with the code,
appear in review, and are deleted by the refactor that invalidates them.

**Rule:** annotations are first class but not exclusive. Everything expressible as an
annotation must be expressible in config, because third-party and generated code cannot be
annotated. Precedence: **config > annotation > default** (decisions.md, 2026-12-10; this section
previously said `annotation > config > default`, corrected 2026-12-15). `--explain <element>` prints the
effective policy and the origin of every rule; without it, annotation-driven policy becomes
undiscoverable, which is the standard failure mode of annotation-driven frameworks.

### 7.2 Set

| Annotation | Target side | Retention | Purpose |
|---|---|---|---|
| `@Mutate(mutators, exclude, reason)` | production code | CLASS | narrow the operator set for this element |
| `@Remember(pin)` | production code | CLASS | history may be reused past TTL; pin invalidates only on source change |
| `@Forget(until)` | production code | CLASS | never trust cached results here; always re-analyse |
| `@Equivalent(mutator, occurrence, reason, expires)` | production code | CLASS | inline, expiring baseline of a known survivor |
| `@Boundary(failures)` | production code (port/interface) | CLASS | declares where failure injection is legitimate |
| `@Environment(clock, locale, charset)` | production code | CLASS | enables environment mutants at a specific site |
| `@Scenario("payments")` | tests | CLASS | named test set; mutation scope derived from its coverage |

Retention **must** be `CLASS`, never `RUNTIME`: these must not be visible to Spring, Jackson or
reflection, and must not affect component scanning. They are absent from the loaded class and
present in the class file PIT reads.

`@Equivalent` takes an **operator + occurrence within the annotated element**, not a line
number. Java cannot annotate a line, and a line parameter would bake the fragile anchor into
both the annotation and any migrated config. Operator + ordinal survives reformatting and
movement; extracting the method invalidates it, which is correct.

`@Scenario` is the only entry that requires reading *test* bytecode. Whether PIT exposes test
classes for annotation scanning without a custom `TestPlugin` is unresolved (see §11). If it
requires one, `@Scenario` costs more than the rest of the set combined and should be
re-scoped or designed around an index file.

### 7.3 Putting policy in `src/main` has a cost

These annotations ship in the jar: invisible at runtime, but present in bytecode, visible in
the IDE, and a compile-time dependency on the annotations module. Acceptable for an
application; not acceptable for a published library.

The ladder, cheapest first:

1. **`compileOnly`** the annotations module. Artifact clean, source keeps self-maintaining
   policy. Solves most of the stated problem in minutes.
2. **Build-time artifact strip**: a post-compile transformer removes the annotations from the
   jar only. Source unchanged, artifact clean, deterministic, no repo-wide diff.
3. **Source strip + config** (§7.4): for teams that want policy out of source for
   organisational reasons, or where annotations would leak into an API surface.

Document the ladder. Without it, teams pay a permanent config-maintenance cost to solve a
problem rung 1 already solved.

### 7.4 Migration tool

Extraction reads **bytecode**; stripping edits **source text**. They are deliberately
different inputs:

- Extract from the class files the analyser reads — the ground truth as PIT sees it.
  Source extraction risks generating config for an annotation that never reached bytecode
  (wrong target, wrong retention, unexpanded meta-annotation).
- Strip from source text, because leaving the annotation in `src/main` defeats the purpose.

Run both and assert the two views agree — source set equals bytecode set — before either is
allowed. That single check catches the whole retention/target/meta-annotation class of bug at
the only cheap moment.

Modes:

| Mode | Effect | Notes |
|---|---|---|
| `extract` | source + bytecode → candidate config + divergence report | read-only |
| `strip` | deletes annotation spans from source | byte-range surgery |
| `check` | fails when source annotations and config disagree, or when an annotation remains in strip mode | the CI mode |
| `verify` | runs analysis before and after and diffs effective policy via `--explain` | acceptance gate |

`check` is the same shape as a generated-document drift check: regenerate, compare, fail on
mismatch. Mandatory once a project is half migrated, because half migrated is the worst state —
some policy in source, some in config, no way to tell which won.

`verify` is what makes the tool trustworthy: mutant sets, statuses and per-element effective
policy must be identical before and after. Without it, the tool silently changes what gets
mutated and nobody finds out until a score moves for no reason.

**Strip mechanics.** Do not reprint source. Parse for annotation **character spans** (javac
`Trees` or JavaParser — either is fine for positions), then delete those ranges textually along
with now-unused imports and trailing whitespace. Zero formatting churn; the diff is exactly the
removed annotations plus import cleanup. A codemod that reformats is a codemod nobody reviews.
Skip generated source directories. Handle `@Target(TYPE_USE)` separately: inside a type
expression, deletion must preserve surrounding syntax (`List<@NonNull String>` → `List<String>`),
which positional deletion does not solve — unproven for arrays and nested generics.

**Config format, frozen by this tool.**

- **Semantic keys**: `com.acme.Foo#render(Ljava/util/List;)V` — overloads addressable, no line
  numbers.
- **Deterministic**: sorted, no timestamps, no run counters. A generated file that churns gets
  `git checkout`ed and then ignored. Provenance is a schema/tool version, not a date.
- **Hoist and de-duplicate**: forty classes sharing one rule becomes one package rule plus
  exceptions. Emit the compression ratio and **warn when the config is larger than the
  annotation set** — if it is not smaller, migration is a downgrade.
- **Reasons preserved verbatim**; they are the reviewable part.
- **Package-level annotations** (`package-info.java`) collapse into path globs; handle them
  explicitly or they vanish silently.

**What migration loses.**

- `@Scenario`'s self-maintenance: annotations travel with new tests in a package, config lists
  do not. Mitigate with package-scoped scenario defaults; flag it in the migration report.
- Meta-annotations and `@Inherited` types must be expanded to concrete rules at extraction, and
  the expansion goes stale if someone edits the composed annotation. Either forbid composed
  annotations in strip mode or keep a `check` that re-derives.
- Locality in code review: a config diff is less obviously connected to the changed code than an
  annotation in the changed method. That is the real trade, and it is a team decision.

---

## 8. Enhancements beyond parity

Grouped by where the leverage comes from. Items marked *(matrix)* are nearly free once §6 is
persisted.

**A — from the persisted matrix**

1. **Test-portfolio analysis** *(matrix)*: cluster tests by kill sets; redundant pairs, orphan
   tests, disjoint coverage. Classical test-suite minimisation, data already present.
2. **Operator yield pruning** *(matrix)*: kills per operator family per codebase; emit a
   recommended mutator config from measured yield. An operator at 0.2% kill rate over 40k
   mutants is pure cost; one that is always killed discriminates nothing.
3. **Equivalence triage by cluster** *(matrix)*: one adjudication propagates to structurally
   identical survivors.
4. **Unstable-kill detection** *(matrix)*: a mutation run is the largest repeated-test corpus
   available; resampling kills finds flaky tests for free.

**B — new operator domains (the real capability gap)**

5. **Resilience / failure-path mutants**: make a boundary return 500, throw a transient SQL
   exception, roll back a transaction, return an empty page. Deterministic, in-process. Error
   handling is rarely tested, so its mutants survive forever and drown the report; this is the
   largest blind spot in the field. **Highest value, highest design risk** — needs boundary
   interception that must survive per-test JVM isolation. Spike on one boundary type first.
6. **Environment mutants**: boundary values for clock, locale, timezone, default charset, env
   vars, path separators, `Random`/`UUID`. Catches the class of bug that passes on the
   developer's machine — `toLowerCase()` under a Turkish locale, `new String(bytes)` under a
   non-UTF-8 default, date arithmetic near midnight, `Paths.get` on Windows.
7. **CWE-mapped security operators**: tag each operator with the weakness class it models
   (dropped validation → CWE-20, dropped escaping → CWE-79, concatenated SQL → CWE-89, dropped
   authorisation → CWE-862/863, unnormalised path → CWE-22). The report then says "no test in
   this module detects CWE-89-shaped defects", which is a compliance artifact rather than a
   test metric. Pure mapping on top of C1.
8. **Bean-wiring mutants** (`@Bean` dropped, wrong `@Qualifier`, `@Primary` toggled, prefix
   renamed, `@Order` changed) — **dropped with C10/P2.6 (2026-12-05)**: same reader-not-in-test,
   batch-not-per-annotation problem; kept here as a record of the domain.

**C — identity and scale**

9. **Refactor-stable identity** (C3b): turns a baseline diff from "300 new mutants" into
   "3 regressions". Primary identity is internal (content-addressed) and authoritative; git is
   an *enhancement*, never the key. The history system must be able to **compare against git
   history**: when two commits bracket a refactor (commit → PIT → refactor → commit → PIT), the
   two git diffs corroborate or enhance the PIT conclusion — confirming a mutant flagged "new" is
   a moved copy, or that a "survived" verdict legitimately carried across a rename. Git
   rename/move detection is corroborating evidence only: git-only, and lost under
   squashed/rebased history.
10. **Shared history as an artifact/service**: source-addressed keys make a shared store
    viable; bytecode-hash keys do not. Per-branch CI-cached store, or a small service.
11. **Risk-weighted score**: weight by churn, ownership and criticality. "82% overall, 61% on
    code changed in 90 days, 44% on the payment module" is a decision; one number is vanity.

**D — beyond code mutation**

12. **Contract/spec mutation**: mutate the published OpenAPI/JSON Schema (relax a required
    field, widen an enum, allow null, change a status code) and check whether the app and its
    tests notice. Catches spec/implementation divergence. Few mutants, high signal, a category
    neither existing product occupies.
13. **Killing-assertion attribution**: report which assertion failed for a killed mutant
    (instrument AssertJ/JUnit/Hamcrest in the test JVM), and invert it into "which assertion is
    missing" for survivors.

**E — gates people adopt**

14. **Ratchet + changed-lines gate**: never let the score drop per module (ratchet file), and
    gate strictly on new surviving mutants on changed lines. Global thresholds make teams
    disable the plugin.
15. **Mutant → suggested test** (LLM, opt-in): the delta signature makes the prompt precise
    ("this mutant removed the filter on line 42; the test must distinguish a stream containing
    a non-matching element"). Never auto-committed.

**F — parked: separate annotation testing framework (2026-12-05)**

16. **Annotation consumer/reachability analysis as its own tool.** Independent of PIT: trace who
    reads each annotation (constant-pool reverse-dependency scan — reference as a `Class` literal vs
    an annotation `type_index`), test whether that reader is reachable from the suite, and report
    *declared-behaviour coverage* classified by level (unit gap / integration-only / dead
    declaration). The analysis half of the dropped C10/P2.6 domain, but producing findings, not
    mutants — and it is a static-analysis tool, not a mutation plugin. Parked, not scheduled.

**G — a dedicated mutation set for AI-authored test vetting (2026-12-06)**

17. **Test-discrimination mutations.** A separate operator set whose sole job is to decide whether a
    test actually checks anything, tuned to the failure modes AI-authored tests show at higher rates
    (fault-enforcing tests that lock in a bug, assertions on constants, tests that mirror the
    implementation, missing oracle — PLAN §2.7's 8–17% fault-enforcing finding). Reuses the same
    engine and the mutation-kill acceptance filter §2.7 already names as the unshipped industrial
    best practice, but as a *purpose* distinct from defect-finding: the verdict is "does this test
    discriminate?", not "is this code correct?". Parked, not scheduled.

---

## 9. Kill list, and the criterion for killing

Criterion: **cut for "no generalising concept" or "superseded by a better mechanism", never
for "noisy".** Noise indicates the wrong mutation site, not a bad operator.

| Dropped | Reason |
|---|---|
| `REACTIVE_RETURNS` | a stabiliser patching a bad default; the C6 constant lattice removes the need. Superseded, not noisy. |
| Kotlin `KOTLIN_EXTRA` / `KOTLIN_NO_NULLS` / `KOTLIN_MULTI_NULL` | configuration surface standing in for a theory. One documented default, one loosen toggle. |
| "Test statistics" | undefined in the vendor's docs, no stated consumer; SARIF plus the CI's own view covers it. |
| Android / Robolectric | small audience, disproportionate support cost. |
| Dry-run-requires-git coupling | artificial; a dry-run history is useful to any incremental consumer. |
| `gitci` output format | SARIF replaces it and is ingested natively by three CI platforms. |

**Retained after review** (previously and wrongly cut):

- `FIELD_WRITES` — restored as a classified operator with relocation and the DEAD/UNFALSIFIABLE
  statuses. One of the more valuable operators once the access path is known.
- `ONE_LESS_PARAM` — the concept (arity reduction on fixed-arity factory methods) generalises via
  the role catalogue; the defect was shipping it as a hardcoded list of eight. Data, not code.
  Low priority, not dropped.
- Reactive `concatMap`/`flatMap`/`switchMap` — not one concept: concat preserves order, flatMap
  does not, switchMap cancels. Three deltas, one template.

---

## 10. PIT extension points

Verified against the published `pitest-1.30.2-sources.jar` **and** `pitest-1.30.2.jar` from Maven
Central — the release, not `master`. Both are needed and neither is sufficient: see "Which artefact
answers which question" below.

| Concept | Hook |
|---|---|
| C1 contract operators, C6 screening, C10 annotations | `MethodMutatorFactory`; `MutationInterceptor` → `ClassVisitor` for annotation and body surgery |
| C5 delta dedupe, C8 scope selection, C4 relocation | `ProjectMutationInterceptorFactory` — receives `InterceptorParameters` carrying `CoverageDatabase`, `ClassByteArraySource`, `CodeSource`, `ReportOptions`, `History`, `TestPrioritiser` |
| C7 history | `History` / `HistoryFactory`; fork `pitest/pitest-history` for the store |
| C9 accelerated runner, prioritisation | `TestPluginFactory` (`org.pitest.testapi`), `TestPrioritiserFactory` |
| C13 reporting | `MutationResultListenerFactory` → SARIF |
| configuration surface | `Feature`, `ProvidesFeature`, `ToolClasspathPlugin`, `ClientClasspathPlugin` |

**Mutator discovery** (verified in 1.30.2 sources, `Mutator.java:55`): `Mutator`'s static initialiser
does `ServiceLoader.load(MethodMutatorFactory.class)` and groups results by `getName()`. A services
file — `META-INF/services/org.pitest.mutationtest.engine.gregor.MethodMutatorFactory` — is therefore
sufficient to make an id selectable from `mutators=`; no `MutationEngineFactory` is needed for plain
operators. `getName()` is the user-facing id, `getGloballyUniqueId()` the internal key.

Two constraints that cost a week each if unknown:

1. **PIT relocates ASM to `org.pitest.reloc.asm`.** Plugins must compile against that package,
   not `org.objectweb.asm`. Mixing them fails obscurely (visitor type mismatch, silently
   dropped mutations).
2. **Test plugins have a hard ABI break**: PIT's changelog requires external test plugins to be
   upgraded to the 1.0.0 test-plugin contract. Other SPIs tolerate drift better, but pin a
   tested range and CI against two PIT versions.
3. **A buffering mutator must not inflate a downstream mutator's index.** PIT chains mutators sorted
   by `getGloballyUniqueId()` ascending, smallest innermost (delegate = writer), and keys a mutation by
   (location, instruction index, factory) where the index is a counter shared by the whole chain. A
   buffering mutator that replays its held body only once the shared counter has advanced makes a
   downstream mutator register at a wrong index, and `GregorMutater.getMutation` throws
   `IndexOutOfBoundsException`. Bradley sidesteps this by registering every mutation at a self-counted
   index (`AbstractFrameMutator.register`, `ChainIndex`), so the index is the same whether the mutator
   runs alone or behind a buffering one. Consequence: buffering operators (the Akka `SWAP_MAP_AKKA`
   arity swap, the P2.9 vararg operators) share a run with any other mutator; `MultiMutatorReproTest`
   drives the full operator set through one chain. Grounded in P2.12 S5; see `contracts/P2.12.md`.

### Which artefact answers which question

`pitest-1.30.2-sources.jar` imports `org.objectweb.asm` throughout — 50+ files. The shipped jar
contains `org.pitest.reloc.asm` and no plain ASM at all, because the release build shades and
relocates the package. So the source and the binary disagree about the import you write, and each is
right about a different question:

| question | artefact |
|---|---|
| what does this SPI mean, what are the ids, how are groups registered, why was it built this way | sources jar |
| what package do I import, what is accessible at runtime, what is actually inside the artifact we link against | the jar (`javap`, `unzip -l`) |
| what is the current upstream behaviour | neither — that is `master`, and we do not build against it |

The failure this prevents is already proven here: a class importing `org.objectweb.asm` compiles
cleanly against PIT and then breaks inside PIT at runtime. `:assertNoUnrelocatedAsm` exists because the
source you read will tell you to write exactly that import.

Fetch, per pinned version, once:

```bash
curl -sfLO https://repo1.maven.org/maven2/org/pitest/pitest/1.30.2/pitest-1.30.2-sources.jar
unzip -oq pitest-1.30.2-sources.jar -d ~/.cache/pit-src/1.30.2
```

---

## 11. Unknowns requiring spikes

Ordered by how much downstream design depends on the answer.

1. **Test-class annotation access.** Does PIT expose test class bytecode to a plugin without a
   custom `TestPlugin`? Decides whether `@Scenario` is cheap or expensive. **Prototype first.**
2. **Frame model vs generics.** Wildcards, self-typed builders, `invokedynamic` /
   `StringConcatFactory`. Where argument-swapping and builder-chain operators will break.
3. **Annotation survival through `ClassByteArraySource` — RESOLVED (P0.3, 2026-12-05).**
   Observed, not expected: `ClassPathByteArraySource.getBytes` returns the raw `.class` bytes
   unchanged; `GregorMutater` reads them with `new ClassReader(bytes)` (no skip flags) +
   `EXPAND_FRAMES`, so invisible (CLASS-retained) and type annotations are in the traversal.
   `MutatingClassVisitor.visitAnnotation(desc, visible)` forwards class-level annotations to
   mutators through `skipAnnotation`/`createForAnnotation` with the `visible` flag intact, fields
   through `createForField`, methods through the wrapped method visitor. **`TYPE_USE`/type
   annotations are the gap**: `MutatingClassVisitor` has no `visitTypeAnnotation` override, so they
   pass through to the writer and are never offered to a mutator. Command: `javap -v` on a fixture
   shows `RuntimeVisible/InvisibleAnnotations` and `RuntimeVisible/InvisibleTypeAnnotations` all
   present in the bytes. **Decision:** CLASS-retained declarative annotations (class/method/field)
   are readable at mutation time; `TYPE_USE`-targeted relocation needs a custom `ClassVisitor` or a
   separate source scan, so `TYPE_USE` is not a cheap mutation-time read.
4. **Memory cost of project-scoped interception** on a large codebase. If the whole project's
   mutant list is materialised, subsumption and scope filtering may need to stream.
5. **Registering a mutation with no instruction — RESOLVED (P0.4, 2026-12-05).**
   `registerMutation` never requires an instruction: it captures the current `instructionIndex`
   (0 before any instruction) and `lastLineNumber` (last line registered). At class level,
   `NoMethodContext.registerMutation` hardcodes **line 0, block 1** and takes a caller-built
   `MutationIdentifier` (no instruction counter). At method level, annotations arrive before
   `visitCode`, so `instructionIndex` and `lastLineNumber` are both still 0 there too. Observed
   against PIT 1.30.2 `MethodMutationContext`/`NoMethodContext` source. **Decision:** a mutation
   *can* be registered with no instruction, but the reported position is line 0 / instruction 0 —
   not honest. Annotation mutants must attach to the enclosing element's first line (register the
   line explicitly) or accept line-0 attribution; line-0 is rejected as a silent-wrongness risk.
6. **History growth** against a real monorepo: delta encoding versus retention policy.
7. **PIT SPI drift** between 1.22 and 1.30. A plugin claiming "1.22+" that silently misbehaves is
   worse than one pinning 1.30.
8. **`TYPE_USE` positional deletion** for the strip codemod (arrays, nested generics).
9. **Boundary interception under per-test JVM isolation** — the feasibility question for
   resilience mutants.

---

## 12. Build order

Dependency-driven, not value-driven, because C2 and C3 are the substrate: get them wrong and
every later phase inherits the mistake.

1. **C2 frame model + bytecode verifier + C3 identity.** Nothing else is stable without them.
2. **C1 contract operators** from the role catalogue, with the verifier as the gate.
3. **C10 + C4** declarative surfaces, access paths and relocation — cheap, high visible value.
4. **C5** delta signatures and equivalence/subsumption.
5. **§6 history + C8 scope** — the economics, and the data model that items 1–4 of §8 depend on.
6. **C13 SARIF + ratchet/changed-lines gate.**
7. **C7** incremental analysis (fork-and-replace).
8. **C9** prioritisation and memoisation; accelerated runner last and optional.
9. **C12** source attribution, then Kotlin.

---

## 13. Decisions required before implementation planning

Naming is deliberately excluded — it belongs elsewhere.

1. **Distribution model**: free plugin + paid tier, or fully open source? This decides whether a
   licence check is needed at all, and whether telemetry exists.
2. **Telemetry** (if commercial): separate opt-in channel, off by default, its own config key,
   never bundled into the free plugin.
3. **Supported PIT range** and therefore the compatibility matrix and CI matrix.
4. **Java baseline** for the plugins themselves (11, matching Arcmutate's floor, versus 17).
5. **Which languages in scope at v1**: Java only, or Java + Kotlin, which pulls C12 forward.
6. **Store topology**: per-project file, per-branch CI artifact, or service. Affects C7's design
   and §6.5.
7. **Config format**: ~~which serialisation~~ **decided (2026-12-06)**: both TOML and YAML, as two
   spellings of one intermediate representation (IR). The IR is the contract — one schema, one
   validator, one set of error messages; the formats differ only in spelling. Determinism and
   signing apply to a canonical serialisation of the IR (sorted), never to the source file, so a
   TOML user and a YAML user produce an identically-signed policy.
8. **Whether `@Scenario` survives the spike** in §11.1, and its replacement if not.
9. **Publication**: Maven Central coordinates, group id, licence header — all blocked on naming.

---

## 14. Attribution and sources

- PIT: `hcoles/pitest`, Apache-2.0. Plugin SPI, `org.pitest.reloc.asm` shading, history
  relocation in 1.23.0, and the 1.0.0 test-plugin contract break are all documented in the
  repository and its changelog.
- `pitest/pitest-history`: Apache-2.0, orphaned, explicitly seeking a maintainer. Fork candidate
  for C7; retain `NOTICE`.
- Fault-model and operator literature: Descartes (screening mutation), Offutt and Jia–Harman
  (operator taxonomy and the coupling effect), Papadakis et al. (subsumption and equivalent
  mutants), Andrews et al. (realistic fault classes). Operator semantics in this design derive
  from these, not from vendor documentation.
- Vendor capability and pricing statements are public and were used only to establish the
  capability set. Their behaviour was not inspected.
