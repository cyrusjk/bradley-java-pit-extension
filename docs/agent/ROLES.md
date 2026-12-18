# Role register

Who may be asked to do what on this project, and how the same split transfers to future
applications on this harness. Two layers: the **bound roles** of the work pipeline (fixed to this
project's contract → blind-test → implement flow) and the **portable specialists** that carry
craft, not project state.

## 1. Bound roles

Defined in [`PIPELINE.md`](PIPELINE.md) §3.4 — that section is the authority for the window,
tooling and enforcement detail; this table is the index. One instantiation per role per work item,
a fresh session each time (the supervisor is closed at S8, never long-lived).

| Role | Window | May write | Optimising for | Enforced by | Instantiation |
|---|---|---|---|---|---|
| Supervisor | spec, contracts, check output, `PIPELINE.md` | `docs/history/briefs/`, verbatim copies of contracts | order and evidence | the only role that runs gates (§3.5) | one session per work item (S0–S8), closed at S8 |
| Contract author | DESIGN §, PIT SPI source, sibling contracts, module layout | `docs/history/contracts/<ID>.md` + throwing skeleton | a falsifiable contract | skeleton compiles; `javap` pasted; every invariant falsifiable (S1) | `delegate_task` at S1 |
| Blind test author | approved contract, `javap` of skeleton, fixtures, test commands | test sources only | distinguishing cases | temporal barrier (S3 before S5); separate worktree; contract-only brief (S3) | `delegate_task` at S3, different model family where available |
| Implementer | contract, tests, DESIGN, corpus | `src/main`, unit tests, implementation notes | passing tests, elegantly | `src/test` made read-only + `check-revert`; gate run by supervisor (S5–S6) | `delegate_task` at S5 |
| Reviewer | diff, contract, check output — **not** authoring briefs | `docs/history/reviews/<ID>.md` | finding the way this is silently wrong | read-only window + findings file (S7) | `delegate_task` at S7, adversarial framing, different model family |

Rules that hold for all five: no role edits a contract or a test it does not own; no role
paraphrases an implementation it cannot see; a failed gate goes back with the *same* brief (no
re-briefing, PIPELINE §6).

## 2. Portable specialists

Five specialist profiles installed on this harness. Their full charters are the ROLE cards on the
`mutation-tooling` board (and mirrored in each profile's `SOUL.md`); the card is the reference.

| Profile | Kind | Window | May write | Optimising for | Card |
|---|---|---|---|---|---|
| `researcher` | portable specialist | external sources only — web, upstream repos/issues, official docs, papers, dependency source | nothing in the repo; no GitHub write actions | cited, current, verifiable evidence (URL/quote/as-of date, fact separated from inference; "not found" + queries tried is valid) | `t_e1880b99` |
| `docs` | portable specialist | the public surface — README, user docs, javadoc, CLI help, examples, release notes, built artifact; internals only to answer "why is the doc wrong" | documentation only; never source or tests | a stranger can install, run and understand; every example runs as written; every claim matches observed behaviour | `t_ad5b26a6` |
| `analyst` | portable specialist | plan, pre-registered definitions, committed data and result artefacts — recompute, don't read the author's reasoning | analysis/classification/scorecard artefacts the card names; never the data or code it judges | correctness of measurement and inference — denominators, sampling, CIs, post-hoc thresholds, leakage, conflated causes; "not determined by the data" is a valid answer | `t_540f26e7` |
| `sweeper` | mechanical runbook executor | the card runbook, the project's scripts, the named data/cache dirs | the artefacts the card names; never design, scope/threshold choices, changed definitions | literal execution + verification (counts, parses, hashes), honest timings/blockers; stop on ambiguity instead of working around it | `t_c6f8f25a` |
| `reviewer` | independent verifier | contract/spec, diff, tests, gate output, report — not authoring briefs or implementer reasoning | findings/review files only; never code, tests or config; does not fix what it finds | finding the way this is silently wrong; strong claims tested, missed cases, weakened oracles, bypassed gates, misleading evidence; severity-ordered with file:line/repro and an explicit verdict | `t_feb0b910` |

How they are enforced and instantiated:

- **Profile boundary** — each lives in its own Hermes profile with its own skills/memory; its
  `SOUL.md` carries the charter. The read-only rule is the profile-level "may write" column above;
  an exercise card's repo must be unchanged afterwards.
- **Card or comment deliverable** — work lands as a file the card names or as a comment on the
  card, never only in chat. If commenting is impossible, the full output goes in the closing
  summary. No repo write without the card asking for it.
- **Instantiation** — `hermes -p <profile> ...` for an interactive one-off, or a kanban card with
  `assignee: <profile>` for durable work.
- **What they carry** — role craft (how to cite, how to recompute, how to run a runbook
  literally), **not project state**. Project facts belong in the repo, `docs/research/` or the
  card; a specialist must not rely on remembered project context from another session.

## 3. Routing

| Work | Route |
|---|---|
| Short-lived boundary role inside one item: blind tests, one specific upstream question, one security check | `delegate_task` (fresh context, no durable board entry needed) |
| Durable work needing an auditable handoff, a named assignee, dependencies, or more than one session's worth of context | kanban card (`assignee: <profile>`, `parents:` for ordering) |
| Recurring scouting / periodic re-check of an external source or a gate | cron job, not a card |
| Mechanical verification replay over committed data (parse/count/hash) | card → `sweeper` |
| External evidence brief (upstream issues, PRs, docs, papers) | card → `researcher` |
| User-facing doc audit / stale-claim check | card → `docs` |
| Number replication, sample/CI/threshold audit | card → `analyst` |
| Adversarial or evidence-grade audit of a result, report or diff | card → `reviewer` |

**Model assignment** (as of 2026-12-17; re-verify with `hermes profile list`):

- All profiles are currently on `deepseek-flash` (provider `deepseek`). It has no concurrency cap.
- The local `basalt` provider exposes `Qwen4-35B-A3B` at zero cost and supports **at most 2
  concurrent sessions** — a candidate for mechanical sweeps once smoke-tested (the `sweeper`
  exercise card `t_c6f8f25a` is the current pinned trial). Pin per card with
  `hermes kanban set-model <card-id> <model> --provider <provider>`; never pin the whole profile
  to basalt without keeping ready basalt cards ≤ 2.
- OmniRoute (the lab router) exposes zero-cost `:free` slugs reachable from this harness; pin only
  `:free` slugs for zero-cost passes.
- **Multi-model review panel**: N chained review cards on the same brief, each pinned to a
  different model and each writing its own `docs/research/<review>-<model>.md`; later passes must
  not read earlier passes (independence). A synthesis card (child of the last pass) merges
  findings with per-model provenance, re-verifies each material finding itself, and writes the
  canonical review. See the completed VET 13a–13e panel for the worked example.

**Concurrency caps** (`hermes config`, kanban):

- `kanban.max_in_progress` — host-global cap; when unset it is derived from `MemTotal/512MiB`
  clamped to `[2,8]`. The intended pin for this host is `2`.
- `kanban.max_in_progress_per_profile` — per-profile cap; intended value `1`. It applies to
  **every** profile, not one model, so it is not a basalt throttle.
- Caps are host-global or per-profile, never per-model. Keep basalt bounded by leaving at most
  two basalt-pinned cards ready at a time, not by a config knob.

## 4. Adding and retiring a role

- **Three-axis test**: window / may write / optimising for. A new role must differ from every
  existing role on at least two axes; two profiles sharing all three are one role and must be
  merged.
- **Promotion sentence**: before splitting a role out, write *"what would this role catch that
  the single agent would assert wrongly about its own work?"* If it cannot be written concretely
  (a named failure mode, not a vibe), keep the work with the single agent — same bar as FULL in
  `PIPELINE.md` §1.
- **Retirement**: if a role produces no actionable artefact (a fixed defect, a killed claim, a
  committed finding) over a tranche of review, fold it back into the role that owns the parent
  work and archive its card. A role kept alive without output is ceremony, not coverage.
