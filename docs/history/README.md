# History

This directory is the historical record of how Bradley's design got here: the phase checkpoints,
contract records, dated reviews and decision log that drove the work. It is **not** current usage
documentation — for how to use or work on the project see the docs in `docs/` root (e.g.
`reporting.md`, `annotations.md`, `logging.md`, `execution-economy.md`, `operators.md`) and the
project `README.md`.

## The rule: historical vs current

- **Historical record** (lives here): documents tied to a past phase, a dated review, a contract
  for an already-implemented item, or a running log of decisions and deferred ideas. They are kept
  because they explain *why* the design is what it is, not because they describe how to use it
  today. They are not updated when behaviour changes; the current docs, code and tests are.
- **Current usage / current register** (stays in `docs/`): documents you read to use, build or
  operate the project today, and live gate-enforced registers such as `docs/claims.md`, which
  `:checkClaims` verifies on every run and which is audited at each gate.

Paths to moved files were updated across the repo (scripts, `build.gradle`, source comments and
links) to point into `docs/history/`.

## Contents

| Path | What it is |
|---|---|
| `contracts/` (45 files) | Phase and item contracts (`P*`, `C*`, `R2`, `TEMPLATE.md`): the specification, surface, invariants and obligations each work item was built against. The machine-check gate `:checkContracts` still validates them. |
| `briefs/` (5 files) | Archival briefs used in the staged contract → test → implementation pipeline. |
| `reviews/` (4 files) | Dated contract test-review findings for individual items. |
| `decisions.md` | Append-only log of non-obvious design decisions and alternatives that lost. |
| `parking-lot.md` | Ideas considered and set aside, with the reason and a revisit trigger. |
| `dogfood-backlog.md` | Triaged survivors of the self-mutation ("dogfood") gate, with reasons they stay un-killed. |
| `design-review-2026-12-11.md` | Dated design review. |
| `review-findings-2026-12-10.md` | Dated review findings. |

The `docs/history/contracts/TEMPLATE.md` file is the contract template; `CONTRIBUTING.md` still
refers to it when writing a new contract.
