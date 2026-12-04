# Contract P1.5 — one operator, end to end: `Stream.filter` removal

**Status:** approved 2026-12-03 by the maintainer at S2, with a recorded reservation: later discoveries
may change the obligation table. Any such change is a new S2, logged under *Amendments* with its reason,
so the tests that were written from the old table are re-derived rather than quietly invalidated.
**Work item:** P1.5 · **Pipeline:** FULL · **Phase:** 1 (the pipeline's dry run, so expect this
template to be amended after it is used)
**Written by:** contract author, before any test and before any implementation.

## Surface

A PIT mutator, addressable by one stable identifier from PIT's configuration:

- **id:** `bradley.REMOVE_STREAM_FILTER` — the id belongs to the *mutator*, not to the operator family,
  because one operator emits several mutators (see the resolved question below). A user writes this in
  `mutators=`, or writes the group alias `bradley.REMOVE_STREAM_STAGE` to select the family once it has
  more than one member. The globally unique form derives from the implementing class plus a variant
  suffix, as PIT's own mutators do.
- **matched call site:** an interface call to `java.util.stream.Stream.filter` taking a
  `java.util.function.Predicate` and returning `Stream` — matched by descriptor, never by name alone
- **effect:** the call is deleted and its receiver is left on the stack in its place
- **one mutant per matched site**, reported at the call's source line

A user sees exactly three things: the id appears in the mutator list, one extra mutant appears per
matched call site in the existing PIT report, and their tests either kill it or don't.

## Invariants

1. **Same-shape result.** Wherever the call left a value, the mutant leaves a value of the same type,
   so every instruction after the site observes an unchanged stack. *Prevents:* mutations that
   verify but shift types, turning a killed mutant into a `NoSuchMethodError` at an unrelated line.
2. **Verifiable bytecode.** Every emitted class passes the JVM verifier. A mutant that fails
   verification is an operator defect, never a test finding, and must never reach the report.
3. **Honest position.** The mutant's reported source position is the line of the `filter` call, and
   two mutants on one line are distinguished by a stable ordinal. *Prevents:* baselines that flap
   because two mutants share a key.
4. **Silent on mismatch.** Any other call — same name, different owner, different descriptor — is
   left untouched with no diagnostic. The operator visits every instruction in the program, so
   complaining about non-matches would be noise proportional to program size.
5. **Frames are computed, never assumed.** A site is mutated only when the stack shape at it has been
   established by analysis of the whole method — including branch merges, exception handlers and dead
   code. *Prevents:* an operator that is correct on straight-line code and silently wrong at every
   join, which is where real methods live.
6. **Removal, not substitution.** The predicate is never evaluated and the stage never runs; the
   mutant is not "the predicate always returns true". *Prevents:* a mutant that is behaviourally
   equivalent to a different operator's mutant, which makes subsumption and equivalence clustering
   wrong later.

## Obligations

Each row is a situation the blind test author must be able to construct a case for without seeing the
operator. See [`TEMPLATE.md`](TEMPLATE.md#the-four-trap-kinds) for the kinds and how the table is used
at S3.

| id | given | then | trap | discriminator |
|---|---|---|---|---|
| O1 | a stream of three elements where the predicate rejects one | the count differs by one | `passing-but-wrong: the stage is kept and the predicate swapped for one that returns true, so the count changes while nothing is actually removed` | a predicate with an observable effect (it records the elements it saw): a removal records none, a substitution records all three |
| O2 | a stream where the predicate rejects nothing | the mutant survives | `equivalent: no element is removed, so no test can distinguish the mutant from the original` | none: recorded as ineffective at capture time, never chased |
| O3 | an empty stream | the mutant survives | `equivalent: nothing to filter, so the stage is unobservable by construction` | none: recorded as ineffective |
| O4 | two `filter` calls in one method, in lambdas on different lines | each mutant is reported at the line of its own call | `misreported: both mutants are attributed to the enclosing method's first line, which is indistinguishable from correct until a baseline keyed on position moves` | two lambdas on different lines: the reported lines must differ and must be the call sites, not the method's |
| O5 | an `Optional.filter` and an `IntStream.filter` in the same fixture | neither produces a mutant | `noise: matching on method name and arity alone emits mutants for both, and removing `Optional.filter` changes the stack while removing `IntStream.filter` changes the element type` | a fixture containing all three call shapes: the mutant count must be one |
| O6 | `filter(this::keep)` in a chain | one mutant, same shape as for `filter(x -> keep(x))` | `passing-but-wrong: a method reference is treated as having no inline predicate body, so the operator emits a mutant that carries no predicate information and never fires` | both call forms in one fixture: each must yield exactly one mutant |
| O7 | a `filter` call inside a synthetic or bridge method | no mutant | `must be visible: emitting for synthetic code creates mutants the user cannot edit, inflating the surviving count and diluting the score` | a fixture with a bridge method (a generic subclass): the mutant count must exclude it |
| O8 | the receiver of a `filter` call comes from either branch of an `if` | one mutant at that call site | `passing-but-wrong: the stack after the join is assumed empty, so no mutant is emitted and no skip is reported — the site silently disappears` | one fixture, two branches assigning different streams, then one `filter`: the mutant count must be 1, not 0 |
| O9 | a class whose bytecode cannot be analysed (a deliberately truncated class file in the corpus) | no mutant for that class, one log line naming the class and the underlying error, and the run summary counts it | `misreported: the class is reported with zero mutants and no marker, which reads as "analysed, nothing found" rather than "not examined"` | the fixture class plus a comparable complete class: the log must name one and not the other, and the summary count must be 1 |

## Failure behaviour

- **Unsupported call site** → no mutation, no exception, no log entry.
- **Analysis failure** (the class or method cannot be analysed) → the class is skipped as a unit, one
  log line names it and the underlying error, and a run summary reports how many classes were skipped.
  Skipped is a *class* outcome, never a per-site one: a half-mutated class would report a partial
  answer as if it were complete.
- **Emission that would not verify** → throw at analysis time naming the class and site. Never emit a
  class that must be discarded later, because by then the mutation has been counted.

## Non-goals

None of these is impossible — every one is buildable in this codebase. They are all `deferred`, and
the tag names the work item that owns them, so this reads as sequencing rather than as a closed door.

- `deferred: P2.1` — `IntStream`/`LongStream`/`DoubleStream.filter`, `Optional.filter`, Reactor,
  Guava, Vavr. The operator generalises by owner type — removing `Optional.filter` is the same edit —
  but each owner brings its own stack shape and its own obligation rows, and matching more shapes than
  are tested is how an operator acquires silent gaps. One owner per contract until the catalogue exists.
- `deferred: Phase 4` — equivalence and subsumption, including "does this mutant subsume a
  `Predicate → always true` sibling". The operator must not guess; delta signatures belong to C5.
- `deferred: Phase 5` — reporting, SARIF, gating. Mutants appear in PIT's existing report only.
- `deferred: Phase 3` — configuration, annotations, exclusions. The id is fixed here; it is not yet
  selectable from a config file.
- `rejected:` a new mutant status ("skipped", "not analysed") so that unexamined classes appear in the
  score. It would be indistinguishable from a real finding in every report that consumes PIT's statuses,
  and would corrupt history baselines. Skipped classes go to the log and the run summary instead.

## Acceptance

| Command | Must show |
|---|---|
| `./gradlew build verify` | green; both architectural guards clean |
| `python3 scripts/check_spec.py` | 0 violations |
| `./gradlew test` | the new operator's tests, including the verifier check |
| `scripts/check_mutation.sh` | first real use: the killing test kills this mutant and passes on unmutated code |
| `scripts/check_corpus.sh <baseline> <capture>` | exactly the new mutants appear; nothing else moves |
| `scripts/check_corpus.sh` on the branch-merge fixture | one mutant where the receiver comes from either branch; an operator that walks without dataflow emits zero |

## Open questions

1. ~~**Does the id belong to the operator or the mutator?**~~ **Resolved — the mutator.** PIT's own
   convention, read from the 1.30.2 jar: `RemoveConditionalMutator` is one operator that registers four
   mutators — `REMOVE_CONDITIONALS_EQUAL_IF`, `REMOVE_CONDITIONALS_EQUAL_ELSE`,
   `REMOVE_CONDITIONALS_ORDER_IF`, `REMOVE_CONDITIONALS_ORDER_ELSE` — parameterised by comparison and
   jump target. `getGloballyUniqueId()` is `getClass().getName()` + the parameters, so the identity is
   per-mutator; `getName()` is the same string without the class prefix. Selection is one map keyed by
   ids, short names *and* group names (`DEFAULTS`, `STRONGER`), and `Mutator.byName` is a plain lookup
   with no fallback — so a group alias is just another key. Naming with the stage in it
   (`REMOVE_STREAM_FILTER`) rather than the role alone (`SELECT_REMOVE`) avoids a breaking rename the
   moment `filter` gains a sibling like `map` or `distinct`, since baselines key on the id.
2. ~~**What does "partially analysed" look like in the report?**~~ **Dissolved.** The premise was wrong:
   per-site skips existed only because the first design walked instructions without doing dataflow, so
   every branch merge was an unknown. Frames are now computed per method over buffered instructions,
   which is what ASM's `Analyzer` is for, and the residual failure is a class that cannot be analysed at
   all. That is loud — a log line and a run summary — and deliberately not a mutant status.

## Amendments

None. Rows added or retagged after approval are appended here with their reason and the date, and the
blind tests are re-derived from the amended table before S4.
