# Annotations — requirements working draft

**Status:** design draft, not yet contracted. The annotation set, targets, and
precedence are settled (@MustKill shelved 2026-12-11; @Survive → @Survivable). The
feedback-class reading seam is proven by the shipped @Stake wiring; the control-class
seam is still open and gates whether control annotations are a first tranche or a
later one. This is the consolidation point before any contract (FULL pipeline)
is written.
**Author:** Project maintainer
**Last updated:** 2026-12-11

Bradley annotations are **test-side only**. None live in production code — a
test-tooling dependency in prod code is a code smell and a security risk, and
the earlier "policy on the code under test" idea is abandoned. Everything
below applies to test classes, test packages, and test methods.

---

## 1. The annotation set

Four annotations, all `@Retention(CLASS)`, all `@Repeatable` (the single
`mutators`/`level` form covers the common case; repeatability is for the rare
"two levels or two texts on one element" and is a backward-compatible add).

| Annotation | `@Target` | Purpose | Parameters |
|---|---|---|---|
| `@Domain` | `PACKAGE, TYPE, METHOD` | Name a capability this element covers (DB access, payments, service, critical); scope mutation to it; multiple domains may apply to one element | `name`, `include`, `exclude` |
| `@Mutate` | `PACKAGE, TYPE` | Narrow/widen operators within a domain | `include`, `exclude` |
| `@Stake` | `TYPE, METHOD` | Weight the significance of an outcome involving this test | `level`, `mutators?`, `text?` |
| `@Survivable` | `TYPE, METHOD` | Declare these mutations survivable here: a survivor is acknowledged and excluded from the score; `text` surfaces downstream | `mutators`, `text?` |

**`mutators`-array convention (ruled 2026-12-11):** the array is typed with an enum of
operators, not strings (maintainer ruling, per the 2026-12-10 design discussion: a string-typed
member carries a runtime `IllegalArgumentException` edge for unparseable values; an enum-typed
member is compile-time validated — the only residual is version skew, which `valueOf` throws on).
The enum mirrors the operator registry (its name is a contract-time detail); constants match
operators by bare name — the shipped matching rule. A closed enum cannot name third-party plugin
operators: a noted limitation.
Omitted = ALL (the annotation applies to
every operator — the blanket form, no warning); an explicitly empty array = NONE (applies to no
operator — inert, treated as absent; `@Stake` logs a warning, because an empty array where
operators were meant is almost always a mistake). The distinction is bytecode-visible: ASM's
`visitArray` never fires for an omitted pair and fires with zero values for `mutators={}`
(probe-verified). Fixed in the shipped `@Stake` reader — see §5.6. The shipped `@Stake` still
declares `String[] mutators()`; migrating it is a breaking pre-1.0 API change — it lands with
the `@Survivable` build unless ruled sooner.

`@Domain` and `@Mutate` are partners — together they read "for this domain,
apply only these operators". Domains extend to methods (ruled 2026-12-11):
multiple domains may apply to the same package, class, or method (DB access,
payments, service, critical, …), and a per-domain fail threshold is a
config-policy requirement for the control tranche (`package-info.java` remains
the natural home for package-level domains). `@Stake`/`@Survivable` are facts
*about the test*, so they live at method/class level.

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
inert when absent (`@Stake` = `NORMAL`, `@Mutate` = all operators,
`@Survivable` = no declarations, `@Domain` = unscoped). Every annotation needs a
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

**Resolved for the feedback class (2026-12-11):** the shipped `@Stake` wiring
proves the report-time read — `StakeResolver` reads test bytecode from the
classpath at report time, `checkStake` green end to end — so the
`getMutationClassPaths()` spike is moot for feedback annotations. The control
class (`@Domain`/`@Mutate`, discovery/engine time) still needs its own seam
check before that tranche.

---

## 4. Score interaction

@Survivable = run the mutation, capture the actual verdict, and keep the
results of **in-scope** mutants out of the score totals: for a mutant the
annotation covers (a listed operator, or any operator when the list is
null/omitted = blanket), any verdict — killed, survived, timed out — belongs
to the survivable section, not the totals (ruled 2026-12-11, superseding the
earlier "exclude a survivor; a kill helps the score" reading). Unlisted
mutations stay in the totals as if the annotation did not exist (maintainer
clarification, same day). Running beats skipping: the verdict is captured
either way. A TIMED_OUT under an in-scope annotation is an acknowledged
could-survive outcome — never a regression, never in the totals, and gray on
the history bar: it is an ambiguous signal, neither pass nor fail (vocabulary
below).

**Parameter semantics (ruled 2026-12-11):** `mutators` omitted = blanket —
every mutation that survives at this element is acknowledged. `mutators={}`
(explicitly empty) = inert — same effect as if the annotation were absent.
An explicit list acknowledges only those operators. The distinction is
bytecode-visible and probe-verified: javac writes no `mutators` pair when
omitted and a `mutators=[]` pair when explicitly empty, so the reader tracks
pair presence ("never visited" = blanket, "visited but empty" = inert). The
shipped `@Stake` reader conflated the two (empty set = blanket); it was
fixed to track pair presence — see §5.6 and §1's convention note.

**Report space (ruled 2026-12-11):** in-scope annotated mutants — any verdict,
per the totals ruling above — live in their own report section: per test
class/domain/method, a line item of Survivable mutations killed/survived
(domain grouping waits for the `@Domain` tranche; package/class until then).
They cannot be included in the totals. A
once-survivable mutation that is no longer survivable is the engineer's to
adjust: the report makes it visible, the tool never fails on it.

**Survivability history (ruled 2026-12-11, contract pending):** each annotated
mutation gets a history bar over the delta-log span — in the same table cell
as the mutation name (above or below it) for compactness. **Bar vocabulary (settled 2026-12-11, corrected same
day): green = KILLED; red = SURVIVED — the only fail; gray = every result
that indicates neither pass nor fail** — TIMED_OUT (an ambiguous signal:
"might indicate an infinite loop but we don't know for sure"), EQUIVALENT,
crashes (RUN_ERROR/MEMORY_ERROR/NON_VIABLE), NO_COVERAGE and no-data
iterations (missing data and no data are indistinguishable, both gray). Gray
exists for exactly the ambiguous signals Survivable mutations produce — that
is why the annotation and this section exist. The status model
outside the bar is unchanged: TIMED_OUT stays broken/excluded (PIT counts it
detected; Bradley excludes it as broken). The bar spans the
mutant key's own history
window and never a rebaseline boundary. History is best effort, keyed by
`MutantKey` (ruled 2026-12-11): the key is content-addressed and carries no
class name, method name or line number, so a rename leaves it unchanged —
the report presents the current class & method names (developers navigate by
them) with the matched history. Logic edits and moves that shift the key
restart history; that loss is expected and is not a failure. No coarse
(class, method, operator) aggregation is built — the fine key is the best
effort. A mutation whose annotation went away drops out of the section.

Bradley computes its own score from its own `MutantStatus` model (where
`EQUIVALENT` is already a distinct, excluded status), so this is a Bradley-side
concern with no PIT-model obstacle. PIT's own HTML score has no post-hoc
exclusion switch (denominator = all results), and is out of scope — it stays
the unfiltered floor; Bradley's report is where the nuance lives.

---

## 5. Open questions

1. **Reading seam** — feedback class: resolved (§3, shipped @Stake wiring).
   Control class (`@Domain`/`@Mutate`): open, gates that tranche.
2. **Control annotations config-first?** `@Domain`/`@Mutate` carry the
   coverage ambiguity (`@Mutate` on a test is a proxy for "the code this test
   reaches", which breaks when two tests cover the same mutant). They may be
   better as config (named code) with the annotations as a thin convenience.
3. **`@Stake` level set** — ordered enum, provisional `IGNORABLE / NORMAL /
   IMPORTANT / CRITICAL` (the scale runs both directions).
4. **First tranche** — feedback (`@Stake` shipped, `@Survivable` next) because
   it is report-time, unambiguous, and highest-value; control
   (`@Domain`/`@Mutate`) second. `@MustKill` is shelved — see `parking-lot.md`.
5. **Stale-suppression signal** — resolved (2026-12-11): the dedicated report
   space surfaces the killed/survived line items; the tool never fails on a
   marked mutant being killed; the engineer adjusts the annotation when it
   goes stale.
6. **`@Stake` empty-vs-omitted** — corrected ruling (2026-12-11, superseding the
   earlier note here, which inverted it): **empty array = NONE, omitted = ALL** —
   for `@Stake` as well as `@Survivable`. The shipped reader had conflated them
   (empty = blanket); fixed: the reader tracks bytecode pair presence, discards an
   explicitly empty array as absent (the annotation applies to no operator — an
   inert method-level array falls through to the class stake) and logs a warning;
   omitted stays blanket with no warning. The runtime model is unchanged — its
   empty set only ever means "all", since inert annotations never reach it.
7. **Survivability history** — design ruled 2026-12-11, settled in §4; the
   contract is the next step.
8. **Mutator member type + validation** — the enum ruling (2026-12-11) was
   contested by the maintainer the same day: a Bradley-only closed enum forces
   blanket (omitted) whenever PIT built-ins matter — all-or-nothing control,
   "severely limits the usefulness of the annotation." Direction: **strings +
   validation** (maintainer proposal; verdict pending). Validation-host
   evaluation (2026-12-11): (a) compile-time annotation processor — validates
   the *registry*, not the run's enabled operators, so config-mismatch names
   pass compile and die silently at runtime; needs processor machinery + build
   integration Bradley does not ship (no Gradle plugin — confirmed
   single-module repo). (b) Post-compile gate task — same universe limitation,
   same missing host; in-repo it would only gate Bradley's own fixtures.
   (c) **Run-time listener validation (recommended)** — the PIT run is part of
   the build; the seam is proven: `ListenerArguments` exposes the engine
   (operator universe), `issues()` (PIT's BuildMessage channel), and `data()`
   (classpath → test bytecode; StakeResolver already reads annotations from
   there). Every annotation mutator name must match the run's universe
   (bare-name rule); unmatched → BuildMessage, warn or error (error fails the
   run like a CRITICAL stake). The only host that validates against the
   actual run configuration. Cost: surfaces at run time, one phase later than
   compile — but (a) would validate the wrong universe anyway. Open: host
   verdict; warn vs fail. Optional ergonomic: a constants class of operator
   names recovers IDE completion (annotation members accept compile-time
   String constants).

*Parked:* `@Forget`/`@Remember` (reuse override), `@MustKill` — see
`parking-lot.md`.
*Related:* `reporting.md` §1 (remediation), §2 (`--explain`), `decisions.md`
P3.3 (config file), `parking-lot.md`.
