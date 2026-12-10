# Annotations — requirements working draft

**Status:** design draft, not yet contracted. The annotation set, targets, and
precedence are settled; the reading seam is the one load-bearing technical
unknown, and it gates whether control annotations are a first tranche or a
later one. This is the consolidation point before any contract (FULL pipeline)
is written.
**Author:** Project maintainer
**Last updated:** 2026-12-10

Bradley annotations are **test-side only**. None live in production code — a
test-tooling dependency in prod code is a code smell and a security risk, and
the earlier "policy on the code under test" idea is abandoned. Everything
below applies to test classes, test packages, and test methods.

---

## 1. The annotation set

Five annotations, all `@Retention(CLASS)`, all `@Repeatable` (the single
`mutators`/`level` form covers the common case; repeatability is for the rare
"two levels or two texts on one element" and is a backward-compatible add).

| Annotation | `@Target` | Purpose | Parameters |
|---|---|---|---|
| `@Domain` | `PACKAGE, TYPE` | Name the capability a test package/class covers; scope mutation to it | `name`, `include`, `exclude` |
| `@Mutate` | `PACKAGE, TYPE` | Narrow/widen operators within a domain | `include`, `exclude` |
| `@Stake` | `TYPE, METHOD` | Weight the significance of an outcome involving this test | `level`, `mutators?`, `text?` |
| `@Survive` | `TYPE, METHOD` | Declare mutators expected to survive here (acknowledged, excluded from score) | `mutators`, `text` |
| `@MustKill` | `TYPE, METHOD` | Assert this test must kill these mutators (surviving is a hard failure) | `mutators`, `text` |

`@Domain` and `@Mutate` are partners — together they read "for this domain,
apply only these operators" — and belong at package/class level because a
domain is a package/class-sized concept (`package-info.java` is the natural
home). `@Stake`/`@Survive`/`@MustKill` are facts *about the test*, so they live
at method/class level.

### The `text` field

`text` (not `reason`) contextualizes a finding; it never replaces the
mutation's own description. A finding carries two distinct fields, rendered
together: the operator's description ("`SWAP_PARAMS` swapped the last two
arguments") and the author's `text` ("covered in integration tests", "ignore
until ABC-123 is fixed"). The javadoc on the parameter carries the
"contextualizes, doesn't replace" contract.

---

## 2. Precedence

`config > annotation > default`.

Config wins because it is the per-developer, no-recompile override; the
annotation is the committed intent that travels with code. Every annotation is
inert when absent (`@Stake` = `NORMAL`, `@Mutate` = all operators, `@Survive`/
`@MustKill` = no declarations, `@Domain` = unscoped). Every annotation needs a
config equivalent (third-party/generated code cannot be annotated) — same
config-section question as the parked P3.3.

---

## 3. Reading seam — the gate

Split by *when* the annotation must be read:

- **Feedback** (`@Stake`, `@Survive`, `@MustKill`) are needed at **report
  time**. The report listener can reach the test classpath via
  `ListenerArguments.data()` → `ReportOptions` →
  `getMutationClassPaths().test()` (test class names) + `getClassPath()`
  (bytecode read). No `TestPlugin`, no engine hook, no extra config.
- **Control** (`@Domain`, `@Mutate`) are needed at **discovery/engine time**
  (operator narrowing before mutation, scope before running). These need the
  test-plugin seam (`TestPluginFactory`, a ServiceLoader SPI — verified
  auto-discovered, no build config) or a config-first expression.

Verified bytecode facts: package annotations land in
`package-info.class` as a class-level `RuntimeInvisibleAnnotations` attribute
(CLASS retention → invisible to reflection, visible to ASM), read identically
to a class-level annotation on any test class; only the target name differs
(`<package>.package-info`). `ClassReader` reads invisible annotations by
default.

**Open:** the spike — confirm `ListenerArguments.data().getMutationClassPaths()`
is actually populated (`.test()` and the test `ClassPath`) under the CLI flow,
and that Bradley's existing `ClassReader` path does not drop invisible
annotations via a `SKIP_*` flag. This one check settles whether the
report-time read is real or falls back to a `TestPlugin`.

---

## 4. Score interaction

`@Survive` = run the mutation, capture the actual verdict, exclude it from the
score totals, and report it (with the contradiction "marked survives but
killed" surfaced prominently). Running beats skipping: a `@Survive(SWAP_PARAMS)`
claim that turns out killed is a signal the suppression is stale.

Bradley computes its own score from its own `MutantStatus` model (where
`EQUIVALENT` is already a distinct, excluded status), so this is a Bradley-side
concern with no PIT-model obstacle. PIT's own HTML score has no post-hoc
exclusion switch (denominator = all results), and is out of scope — it stays
the unfiltered floor; Bradley's report is where the nuance lives.

---

## 5. Open questions

1. **Reading-seam spike** (§3) — the load-bearing check before any contract.
2. **Control annotations config-first?** `@Domain`/`@Mutate` carry the
   coverage ambiguity (`@Mutate` on a test is a proxy for "the code this test
   reaches", which breaks when two tests cover the same mutant). They may be
   better as config (named code) with the annotations as a thin convenience.
3. **`@Stake` level set** — ordered enum, provisional `IGNORABLE / NORMAL /
   IMPORTANT / CRITICAL` (the scale runs both directions).
4. **First tranche** — recommendation: feedback (`@Stake` first, then
   `@Survive`/`@MustKill`) because it is report-time, unambiguous, and
   highest-value; control (`@Domain`/`@Mutate`) second.

*Parked:* `@Forget`/`@Remember` (reuse override) — see `parking-lot.md`.
*Related:* `reporting.md` §1 (remediation), §2 (`--explain`), `decisions.md`
P3.3 (config file), `parking-lot.md`.
