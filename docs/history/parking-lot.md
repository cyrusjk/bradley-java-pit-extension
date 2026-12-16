# Parking lot

Ideas that were considered and set aside — not on the roadmap, not rejected. Each entry records
what the idea would do, why it could be useful, why it was shelved, and what would bring it back.
The bar for un-shelving is a demonstrated need, never a prediction (see `docs/agent/PLAN.md` §1, YAGNI).

Relationship to the other registers: `decisions.md` holds decisions *made* (some with a deferred
part and a revisit trigger); a contract's `deferred:` tag holds a scoping decision with a home work
item, `rejected:` a scoping decision with no home. This document is the third case — an idea with
neither a home nor a rejection, parked so a contributor can pick it up or see the reason not to.

---

## `@Forget` — test-side "always re-run" for non-deterministic code

**What it would do.** A test-level annotation, `@Forget(glob)`, that disables mutation-result reuse
for the mutants the glob names: "run this test against mutants as normal, but never trust a cached
verdict for a mutant in `**/Randomizer.maybe*` — re-run those." The glob names the code under test
(class/method), reusing the same include/exclude pattern vocabulary as `@Mutate`. One pattern
language covers all granularities (class, class.method, wildcard).

**Why it could be useful.** The reuse engine assumes "code and tests unchanged ⇒ verdict unchanged,"
which is false for non-deterministic code (time-of-day, `Random`, thread scheduling, wall-clock):
its verdict can flip between runs without the code changing. `@Forget` gives a targeted, guaranteed
re-run for known-flaky paths — the only annotation in the set that would address this, and a real
soundness lever for the one failure mode reuse cannot see.

**Why shelved.**

1. **No demonstrated need.** No concrete project has reported flaky reuse verdicts. It is a solution
   hunting for a problem.
2. **`verifyRate` already covers the risk coarsely.** P6.5 re-runs a deterministic sample of reused
   mutants and fails on a mismatch, so a broad non-determinism safety net exists without any new
   surface.
3. **No existing marker to honor.** A thesaurus sweep for a standard annotation to read — `stochastic`,
   `unstable`, `intermittent`, `unreliable`, `inconsistent`, `erratic`, `nondeterministic`, `flaky` —
   came up empty as a typed marker. JUnit issue #1558 *proposed* `@Flaky(rerun=3)` and was rejected
   in favour of `@Tag("flaky")`; the only prod-side proxy is JCIP's `@NotThreadSafe` (concurrency
   non-determinism only, class-level, dormant since 2008, niche adoption). So "honor an existing
   marker" has no candidate, and a Bradley-owned typed annotation would carry the whole cost.
4. **The fact it marks lives in the wrong place.** "This code is non-deterministic" is a property of
   the code under test, not of any one test. A test-side annotation scatters that fact across every
   test that happens to reach the non-deterministic method; the fact's natural homes are config
   (`nonDeterministic = ["**/Randomizer.maybe*"]`) or a prod-side marker — which is ruled out, since
   a test-tooling dependency in production code is a code smell and a security surface.
5. **YAGNI.** Fine-grained per-glob re-run is a knob nobody has asked to turn.

**Revisit when.** A concrete project reports a reuse verdict that flips between runs and `verifyRate`
sampling does not catch it. The cheap first answer is config, not an annotation; `@Tag("flaky")` is
the existing test-side convention to read if the need materialises before a Bradley-owned annotation.

**Maintainer clarification (2026-12-11).** The idea's value was always in *calling out*
non-deterministic areas of the user's system — to encourage documentation or further refinement —
and the re-run mechanism does not do that. The `@Survivable` history bar (`annotations.md` §4) is
now the calling-out mechanism for annotated mutations: a red/green flip pattern is visible
non-determinism. Whether *unannotated* non-determinism needs its own surface is the open question
this entry still parks.

---

## `@Remember` — reuse pin beyond the retention window

**What it would do.** The inverse of `@Forget`: pin a mutant's verdict so it is reused even after it
falls out of the retention window (currently 10 runs).

**Why it could be useful.** Generated or frozen code whose verdicts are stable and re-running them is
pure waste.

**Why shelved.** Retention is already generous (10 runs by run count, not bytes), and `@Remember` is
the "trust the cache *more* than default" case — more speculative than `@Forget`, which itself was
shelved for lack of demonstrated need. It only becomes meaningful when retention is actually evicting
verdicts someone wants kept.

**Revisit when.** Retention eviction (P6.6) lands and a project with generated/frozen code reports
unnecessary re-runs.

---

## `@MustKill` — per-mutant hard-fail requirement

**What it would do.** A test-side assertion that named mutators must be killed: a survivor of
any named mutant fails the build.

**Why it could be useful.** Pinning that specific mutations are actually killed — a vacuity
check on the suite for safety-critical code.

**Why shelved.** It collapses into the shipped `@Stake(CRITICAL, mutators=…)`: same test-side
placement, same trigger (a named mutator survives), same outcome (a CRITICAL finding fails the
run, P7.1 O7). No distinct use case was found — the maintainer's call: "a solution in search
of a problem." The one semantics that could distinguish it — a suite-level "must be killed
somewhere" requirement not tied to any test's stake — belongs in config policy (P3.3
territory), not a test-side annotation, since a test-side requirement dies with its test.

**Revisit when.** A concrete trigger distinct from `@Stake(CRITICAL, mutators=…)` is
demonstrated, or config policy grows an operator-kill requirement.

---

## Runtime annotation mutation — per-dependency operator packs

**What it would do.** Mutate the *values* of runtime-evaluated annotations — drop `@Transactional`,
flip `@Transactional(readOnly=true)`, shift `@Min`/`@Max` bounds, change `@RolesAllowed("admin")`,
alter `@Scheduled(cron=…)`, `@Cacheable(cacheNames=…)`, `@JsonProperty("name")` — as opt-in operator
packs (`+bradley.spring`, `+bradley.jpa`, `+bradley.validation`), one per dependency.

**Why it could be useful.** It reveals whether an annotation is *load-bearing*: removing
`@Transactional` and having every test still pass means either the annotation is redundant (defaults
or a separate config file carry the behaviour) or no test exercises the path where it matters. Either
way it is a real soundness signal for declarative config that is widely unverified.

**Why shelved.** It is an adjacent-but-different domain: annotation values live in the constant pool
and the `RuntimeVisibleAnnotations`/`RuntimeInvisibleAnnotations` attribute, not the instruction
stream the existing mutators walk, so it needs a separate mutation substrate. Observing it requires
a framework re-init per mutant (slow — CI-only, never the local loop), and the curation of which
annotations are mutation-meaningful is per-framework and rots as frameworks change. Viability
(possible/practical/maintainable) is unproven, and it would never belong in the default set.

**Revisit when.** A concrete dependency whose annotation config is a known untested risk; prove the
generic ASM annotation read+rewrite with one pack (e.g. Spring) before committing to the pack model.

---

## Deferred elsewhere (index, not duplicated)

These are shelved with their reasoning in another register; listed here so this is a single entry
point.

| Idea | Where the reasoning lives |
|---|---|
| Generic type resolution for `SWAP_PARAMS` (C2) | `decisions.md` — "Generic type resolution (C2) deferred" |
| Author attribution / blame report | `decisions.md` — "Author attribution resolved at report time" |
| ~~`[history]` config file (P3.3)~~ | unparked 2026-12-15 — build (FULL), `decisions.md` |
| ~~`--explain` / per-mutant provenance (P3.2)~~ | unparked 2026-12-15 — build (FULL), `decisions.md` |
| ~~Exclusions — glob (P3.5)~~ | unparked 2026-12-15 — build (FULL), glob only, `decisions.md` |
| Remediation text per status (R2) | `reporting.md` §1, §5 |
| SARIF full-status preservation / status-as-`taxa` (R1) | `reporting.md` §1, §5 |
| Aggregate run metrics — score/coverage/duration/commit (P6.6) | `reporting.md` §3; `docs/agent/PLAN.md` |
| Human-facing report render (R5, "better than PIT's HTML") | `reporting.md` §3, §5 |
| Test-level annotation-driven policy (`@Mutate`, `@Domain`, `@Survivable`, `@Stake`) | in design, not shelved — see the reporting thread |
