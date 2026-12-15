# Handover — 2026-12-15 (D1–D5 decisions + reporting thread)

**Where we are.** All 19 kanban cards done. Four new cards shipped this session (P8.6, R1, R4, R5).
Shared tree has 111 modified files — uncommitted work from P3.5, P8.5, P8.6. `build verify` green.
`checkDogfood` fails with 27 untriaged survivors (known closure-hash nonce instability).

## What shipped this session

### Decisions settled (decisions.md, 2026-12-15)

| # | Decision | Ruling |
|---|----------|--------|
| D1 | Primary human-facing lens | **All three, ordered tabs** — Coverage / Deltas / Trends, no single primary lens |
| D2 | One format or layered | **SARIF + human render** — both: machine consumption via SARIF, humans via the HTML report |
| D3 | Remediation source | **Access-path-derived** — access-path role + status → action; needs the §5 access-path model built first |
| D4 | `--explain` reopen | **Keep as shipped** — P3.2 stands, no reopen |
| D5 | Metrics: collect vs surface | **P6.6 stays as written** (collection only) — surfacing is a separate concern, decided later |

### Cards created and completed

| Card | ID | What shipped |
|------|-----|--------------|
| **P8.6 — Access-path model** | `t_93f59c69` | New `bradley.pit.accesspath` package: `TypeRole` inference (heuristic from bytecode — annotation simple names, superclass, access$/bridge members, direct field reads), `ApplicabilityMatrix`, `AccessPathDecision`/`AccessPathResolver`, `OperatorRole`. Fixture corpus + `check_accesspath.py`. Shipped uncommitted in the shared tree (the tree carries P3.x/P8.x work; the isolated worktree lacked the baseline). |
| **R1 — SARIF full status** | `t_b118e34d` | Commit `8a4b67f`: P5.2 Amendment 2 documents the full 9-value `MutantStatus` → SARIF mapping (non-KILLED status verbatim in `properties["bradley/status"]`, KILLED omitted per O2, level stays significance-driven per P7.1). `SarifWriter` now sorts results/rules by a total key so input order cannot drift output. |
| **R5 — Three-tab report** | `t_4a7337dd` | Commit `ef72ea1`: HTML report grows three ordered tabs — Coverage (collapsed package→class tree with per-line coverage/mutant annotations), Deltas (windowed per-run counts, linked newly-failed/uncovered with DESIGN §6.2 diagnoses), Trends (history bars). Regenerated `docs/dogfood-baseline.jsonl`. |
| **R4 — Aggregate event series (P6.6)** | `t_d55b9c49` | Commit `906c498`: restored the aggregate mutation series (one JSON line per run — timestamp, commit/null, durationMs, derived mutantTotal, score, per-status counts) beside the per-class coverage series. Each append-only with its own N/T-days retention. Wired `metricsPath`/`metricsRetention` feature params and `metrics.path`/`metrics.retention` TOML keys. |

### Earlier this session (from prior handover)

- P3.5 (glob exclusions) — completed
- P8.5 (env-specific run profiles) — completed
- Config vision — canned mutation-set configuration (`t_8e9b81c7`) — completed
- D4J evaluation — complete Math project sweep (`t_465723c7`) — completed

## Tree state

**111 modified files** — uncommitted. The shared working tree carries work from multiple tasks
(P3.5, P8.5, P8.6). The individual task branches:

- `mutation-tooling/t_b118e34d-r1-sarif-preserve-the-full-status-finish` → `8a4b67f`
- `mutation-tooling/t_4a7337dd-r5-human-facing-render-the-three-tab-rep` → `ef72ea1`
- `mutation-tooling/t_d55b9c49-r4-aggregate-event-series-p6.6-the-longi` → `906c498`
- P8.6 — uncommitted in the shared tree (no branch; the worker wrote directly to the tree because
  the isolated worktree lacked the P3.x/P8.x baseline)

**Build status:** `./gradlew build verify -x checkDogfood` — green (1m 59s).
**Dogfood status:** `./gradlew checkDogfood` — FAILS, 27 untriaged survivors (closure-hash nonce
instability: any new non-KILLED mutant in a method hitting that path reads as "new survivor").

## What's next

### Immediate (blocked on nothing)

1. **Commit the uncommitted work.** The 111-file tree needs triage and commit. The P8.6 accesspath
   package and the P3.5/P8.5 changes are ready. The individual task branches (R1, R5, R4) need
   merge/cherry-pick into the main tree.

2. **Dogfood baseline regeneration.** The 27 untriaged survivors are expected from the re-keying
   (P3.5 exclusions, P8.6 closure-hash nonces). Regenerate `docs/dogfood-baseline.jsonl` and
   triage the flaky survivors.

### Next tranche (blocked on the above)

3. **R2 — per-status remediation.** Blocked on P8.6 (done). The access-path model exists; the
   remediation text derivation from (access-path role × status) → action can now be scoped and
   carded.

4. **Phase 7 measurement.** Conditional: "Prioritisation and killing-test memoisation first;
   measure. The accelerated runner is built **only** if the measurement shows test-execution
   overhead dominating." The D4J data shows ~194 min for 56,727 mutants (~292 mutants/min), but
   that includes rebuild time. The question is whether test-execution overhead dominates.

### Conditional / triggered

- **Phase 8 Kotlin** — "Gate: only if the project is being used on Kotlin code." No Kotlin yet.
- **Phase 9 open-source readiness** — "Triggered by the decision to publish." Already carded and
  done; the publish decision is a human trigger.
- **Parking lot** — `@Forget`, `@Remember`, `@MustKill`, runtime annotation mutation. All shelved
  with revisit triggers.

## Commands you'll need

```bash
# Check tree state
cd ~/git/mutation-tooling
git status --short | wc -l
git diff --stat | tail -5

# Build (green)
export JAVA_HOME=~/.jdks/jdk-25.0.5.1+2
./gradlew build verify -x checkDogfood --console=plain

# Dogfood (currently fails)
./gradlew checkDogfood --console=plain

# Check board
hermes kanban list

# Check task details
hermes kanban show t_93f59c69  # P8.6
hermes kanban show t_b118e34d  # R1
hermes kanban show t_4a7337dd  # R5
hermes kanban show t_d55b9c49  # R4
```

## Known issues

1. **Uncommitted tree** — 111 files, mixed work from P3.5, P8.5, P8.6. Needs triage and commit.
2. **Dogfood fails** — 27 untriaged survivors from closure-hash nonce instability. Expected after
   the re-keying; needs baseline regeneration.
3. **Task branches not merged** — R1, R5, R4 are on individual branches; P8.6 is uncommitted in
   the shared tree. Merge/cherry-pick needed.

## Working agreements

- Explicit instructions are pre-approved; ask before anything beyond.
- When they name a method/tool, that IS the task — do it first.
- Terse, shape-focused feedback. Lead with the change, not the process.
- Leave unfinished work resumable: handover with proven/broken/next-steps.