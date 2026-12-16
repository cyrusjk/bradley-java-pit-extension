# Contract <ID> — <the behaviour, in one line>

**Status:** proposed | approved (<date, who>) | superseded by <ID>
**Work item:** <ID> · **Pipeline:** FULL · **Phase:** <n>
**Written by:** the contract author, before any test or implementation exists.

A contract is not a summary of the code. It is the thing the blind test author works from and the
reviewer argues with. If it can only be satisfied one way, it is a specification; if it cannot be
violated in a way that matters, it is not a contract.

## Surface

What the user can name, call, configure or observe. Exact identifiers, exact artefacts. No
implementation nouns — if this section mentions a class the implementer will write, it has leaked.

## Invariants

Numbered, falsifiable, each with the failure it prevents. "The output is deterministic" is an
invariant; "the output is sensible" is not.

## Obligations

An obligation is a behaviour that must hold in a stated situation, written so that someone who has
never seen the implementation can construct a case that observes it. This is where the contract carries
knowledge without carrying the solution: the implementer reads the whole file, while the blind test
author reads only `Surface`, `Invariants` and this table — and must be able to derive a case for every
row without knowing how the item is built.

Obligations are not test names and not acceptance criteria. One row may need several tests (a boundary
row usually does) and one test may cover several rows. What a row guarantees is that a *class of
situation* was thought about by someone who was not writing the code.

| column | contains | must not contain |
|---|---|---|
| **id** | a stable `O<n>` key, unique within the contract; amendment rows continue the sequence | a description — the id is a pointer, the meaning lives in `given` |
| **given** | the smallest world in which the behaviour is observable: input, context, preconditions | steps to get there, or any internal state |
| **then** | an observable that follows — a value, a status, a report line, an exit code | an assertion about an internal component |
| **trap** | one kind tag, then the *specific* wrong implementation that would satisfy `then` anyway | advice, a consequence, a restatement of `then` |
| **discriminator** | what the test must vary to tell the two apart — or `none: <why this survives by construction>` | "test it properly"; the discriminator is a variable, not an exhortation |

### The four trap kinds

The tag is not decoration. It tells the test author what sort of case to build, and the reviewer what
sort of defect to look for.

| kind | means | what the test author must produce |
|---|---|---|
| `equivalent:` | the behaviour is indistinguishable from correct, by construction | no test; the row exists so the survivor is recorded as **ineffective**, never chased |
| `passing-but-wrong:` | a plausible wrong implementation satisfies `then` anyway | a test that varies the one thing separating them |
| `misreported:` | the outcome is right but the *record* of it is wrong — position, status, count | an assertion on the report, not on the behaviour |
| `noise:` | it fires where it should not, inflating or hiding real findings | a fixture where the wrong behaviour would show, and a count that must not move |

Example, with the trap and discriminator doing real work:

| id | given | then | trap | discriminator |
|---|---|---|---|---|
| O1 | a stream of three elements where the predicate rejects one | the count differs by one | `passing-but-wrong: the stage is kept and the predicate replaced by one that returns true, so it suppresses nothing while the count still changes` | a predicate with an observable effect (it records what it saw): removal records nothing, substitution records all three |

**Why four kinds and not prose.** Written freely, this column collapses into advice — the first version
of this table had five of eight rows saying "must be visible" or "must not be silent", which tells a
test author nothing about what to vary. Tagging forces the author to name the wrong implementation
rather than gesture at it.

**Enforcement.** `scripts/check_contract.py` validates the structure — sections present and ordered,
five columns, no empty cell, a unique `O<n>` id, trap tagged with one of the four kinds,
discriminator present, no cell over 300 characters. It cannot judge whether a trap is *true*; that
is what S2 approval and S7 adversarial review are for. Structural validity is the floor, not the
standard.

**Tracing a test back to a row.** A test's `spec:` line carries a machine-checkable reference of
the form `NS#O<n>` (obligation) or `NS#I<n>` (invariant), where `NS` is the contract's work-item id
(`P1.5`, `P2.1`) — the namespace. `scripts/check_spec.py` resolves each reference against
`docs/history/contracts/NS.md` and fails if the id does not exist (forward-only; the reverse — every row is
tested — is deliberately not enforced). Prose after the reference — a summary, a section name,
`docs/agent/PLAN.md §2.2` — is for the reader and is not checked.

**How the table is used at S3.** Every `passing-but-wrong`, `misreported` and `noise` row yields at
least one test that fails against an empty implementation. A row that yields no test is a finding at
S3: either it is unobservable (contract defect, back to S1) or the behaviour is out of scope (scope
defect). A test that no row requires is a finding at S4: the contract does not describe the behaviour
being asserted, so nobody can say whether the assertion is right.

**Rows are behaviours, not examples.** "Rejects malformed input" is a row; `""` and `"L;"` are the
tests the author writes from it. Enumerating the examples turns the contract into a test plan and hands
the answers to the implementer.

**Invariants or obligations?** An invariant holds for everything the item produces, everywhere, and is
checked continuously. An obligation holds in some stated situation and is checked once, by example.

## Failure behaviour

What happens on an input the surface does not cover: refuse, degrade, or fail loudly — pick one per
case and say which. Silence is only acceptable when it is chosen.

## Non-goals

Adjacent things a reader will reasonably expect and will not get. Without this, "did you consider…"
becomes a scope argument at S6.

Each entry carries a tag, because "not in this item" is three different statements:

| tag | means | must name |
|---|---|---|
| `deferred:` | buildable now, deliberately sequenced later | the work item that owns it (`P2.1`, `Phase 4`) |
| `impossible:` | the extension point or the artefact forbids it | the mechanism that forbids it |
| `rejected:` | buildable, deliberately never | why, in one clause |

The distinction is not bookkeeping. `deferred` invites a follow-up; `impossible` closes the thread for
good, and must point at the *mechanism* — "the JVM verifier rejects it", "javac inlines it before
bytecode exists" — not at effort. `rejected` is the one that needs an argument, because it is the only
category a later reader can reopen.

If an entry is cheap and on the way, it is `deferred` with a home, not a non-goal. Calling ordinary
next-step work a non-goal is how a scope list turns into an excuse.

A real `impossible:` reads like this: *"mutating a `static final String` constant that javac has
inlined — the value exists in the callee's constant pool and there is no site to mutate."* The
mechanism forbids it. "It would be a lot of work" does not belong in this section at all.

## Acceptance

The commands, and what each must print. Any gate from `docs/agent/PIPELINE.md` §2 that this item activates
goes here, named.

## Open questions

Put them here rather than in the brief. An open question in a contract has an owner and a deadline;
an open question in a chat message has neither.
