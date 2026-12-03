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
author reads only `Surface`, `Invariants` and this table — and must be able to derive a situation for
every row without knowing how the item is built.

Obligations are not test names and not acceptance criteria. One row may need several tests (a boundary
row usually does) and one test may cover several rows. What a row guarantees is that a *class of
situation* was thought about by someone who was not writing the code.

| column | contains | must not contain |
|---|---|---|
| **given** | the smallest world in which the behaviour is observable: input, context, preconditions | steps to get there, or any internal state |
| **then** | an observable that follows — a value, a status, a report line, an exit code | an assertion about an internal component |
| **why it can go wrong** | the *specific* wrong implementation that would still satisfy `then` | a restatement of `then`, or "because it should" |

The third column is what makes the table worth its cost. `then` tells the test author what to assert;
the third column tells them **what to vary**. A row without it produces a test that passes against the
first implementation anyone writes, including a broken one.

Example, with the third column doing its job:

| given | then | why it can go wrong |
|---|---|---|
| a stream of three elements where the predicate rejects one | the count differs by one | a mutant that removes the stage but keeps evaluating the predicate satisfies `then` too; only a predicate with an observable side effect tells them apart |

**How the table is used at S3.** Every row yields at least one test that fails against an empty
implementation. A row that yields no test is a finding at S3: either it is unobservable (contract
defect, back to S1) or the behaviour is out of scope (scope defect). A test that no row requires is a
finding at S4: the contract does not describe the behaviour being asserted, so nobody can say whether
the assertion is right.

**Rows are behaviours, not examples.** "Rejects malformed input" is a row; `""` and `"L;"` are the
tests the author writes from it. Enumerating the examples would turn the contract into a test plan and
hand the answers to the implementer.

**Invariants or obligations?** An invariant holds for everything the item produces, everywhere, and is
checked continuously. An obligation holds in some stated situation and is checked once, by example. A
claim that is true of every output belongs under `Invariants`; one that is true of some inputs and not
others belongs here.

## Failure behaviour

What happens on an input the surface does not cover: refuse, degrade, or fail loudly — pick one per
case and say which. Silence is only acceptable when it is chosen.

## Non-goals

Adjacent things a reader will reasonably expect and will not get. Without this, "did you consider…"
becomes a scope argument at S6.

## Acceptance

The commands, and what each must print. Any gate from `docs/PIPELINE.md` §2 that this item activates
goes here, named.

## Open questions

Put them here rather than in the brief. An open question in a contract has an owner and a deadline;
an open question in a chat message has neither.
