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

| given | then | why it can go wrong |
|---|---|---|

The table the blind tests are written from. Rows are behaviours, not test names, and each row's third
column says what class of bug the row exists to catch.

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
