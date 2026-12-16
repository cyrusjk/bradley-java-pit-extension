# Interpreting the report

A Bradley run answers two different questions, and the report keeps them apart:

1. **What happened to each mutant?** Its result **status** — one of nine values, the same
   vocabulary PIT uses, kept intact.
2. **What should a reviewer do about it?** A **classification** for survivors and a derived
   **remediation** (action + reason) attached to every finding.

The status is a fact about the run. The classification and remediation are derived opinions that
say what to do — they never change, filter or hide a status.

## The status taxonomy (9 values)

| Status | What it means for the reader | In Bradley's score? |
|---|---|---|
| `KILLED` | A test failed when the mutant ran: the behaviour is asserted. | Numerator |
| `SURVIVED` | The tests ran over the mutant and still passed. A test gap — or a mutation that cannot be asserted (see the classification below). | Denominator |
| `EQUIVALENT` | PIT proved the mutant behaviourally identical to the original: a proven no-op, not a missed test. Deliberately not folded into `SURVIVED`, so it does not deflate the score. | No |
| `NO_COVERAGE` | No test executed the mutated line. The line is untested: add a test, or exclude the target if it is unreachable/generated. | No |
| `TIMED_OUT` | The test run exceeded PIT's timeout — a possible infinite loop. PIT counts a timeout as detected; Bradley reports it separately as an ambiguous signal and keeps it out of the score. | No |
| `MEMORY_ERROR` | The mutant run ran out of memory. A broken run, not a kill. | No |
| `NON_VIABLE` | The mutated class could not be loaded/executed. Broken, not a kill. | No |
| `RUN_ERROR` | The run did not reach a verdict for this mutant (crash or never started). Investigate the run. | No |
| `UNSTABLE_KILL` | The status vocabulary's value for a kill that was not stable (flaky test signal; in the delta vocabulary a `KILLED → UNSTABLE_KILL` transition diagnoses "flaky test"). The current collector does not produce it from a PIT detection status, but it can appear in recorded history/transitions. | No |

**Bradley score** = `KILLED / (KILLED + SURVIVED)`, excluding findings acknowledged by
`@Survivable` and findings whose `@Stake` level is `IGNORABLE`. Bradley computes this score
itself; PIT's own totals stay unfiltered.

## Survivor classifications and remediation

For survivors, Bradley derives one of four classifications (the "taxonomy") from the code the
mutant mutates (its access-path facts: type role, operator role, policy, whether the state is
read) and from duplicate delta signatures — two surviving mutants in the same method that
represent the same change by construction:

| Classification | Meaning | Reviewer action |
|---|---|---|
| `SURVIVED` | A plain test gap. | `write a test` |
| `UNFALSIFIABLE` | Reflectively accessed or generated state; not assertable in a unit test (the matrix suppressed or relocated the mutant). | `none — not assertable in a unit test` |
| `INEFFECTIVE` | Equivalent by construction — its delta signature duplicates another mutant's in the same method. | `none, or mark equivalent` |
| `DEAD` | A field-write mutant whose written state nothing in the analysed code reads. | `delete the code` |

Every finding — killed included — carries a **remediation**: the reviewer `action` and the
`reason` that selected it. A survivor's action is its classification's action. A finding the
taxonomy does not classify (any non-survivor status, or a missing classification) defaults to
the safe action `write a test`, with a reason naming the status that defaulted
(e.g. `no taxonomy classification for status KILLED: default to the safe action`). That is a
default, not a claim that a killed mutant needs a new test.

The remediation is derived once over the whole finding set, so `findings.jsonl`, the HTML report,
SARIF and the `--explain` trace agree for the same finding. It never removes a finding from any
output: suppression is a classification, not a tenth status.

## `bradley-report.html`

The report is a single self-contained HTML file (no scripts, no external assets). Sections
appear in this order, each controlled by config keys where noted:

1. **Totals** (`report.sections.totals`, default on): the key numbers — Bradley score, killed,
   survived, acknowledged. Acknowledged results are excluded from both counts.
2. **Three tabs** (always rendered, in this order):
   - **Coverage** — *where is the suite?* A collapsible package → class tree with every source
     line marked covered, uncovered or non-code. Each line that carries a mutant is annotated
     with the status, the mutation's own description, the operator id and the reviewer action
     (with its reason). The whole tree starts collapsed.
   - **Deltas** — *what changed since the last run?* Read from the delta log (`historyPath`).
     Shows the window of recorded runs since the last re-baseline plus the current run, a per-run
     table of verdict changes / fixed / added / removed, the current run's newly-failed and
     newly-uncovered mutants linked to their locations with the transition diagnosis (e.g.
     `KILLED → SURVIVED`: test erosion; `NO_COVERAGE → SURVIVED`: newly covered and still not
     killed), and the coverage change against the last recorded coverage run (needs
     `coveragePath`). With no delta log, the tab renders its absent state — never a failure.
   - **Trends** — *is it getting better or worse?* Bradley score per run (and line coverage per
     run) charted against the optional `trends.score_target` / `trends.coverage_target` lines,
     verdict changes per run, survivors by domain, and per-operator kill rate (excluding
     acknowledged and ignorable results).
3. **Survivor taxonomy** (rendered when the findings carry access-path facts): counts for the
   four classifications with their reviewer actions, plus suppression and relocation counts per
   type role. Suppression never hides a mutant — it classifies it.
4. **Exclusions** (rendered when `excludeGlobs`/`exclusions.globs` is configured): every
   configured pattern with its match count in configured order (zero-match patterns are marked
   `matched nothing`), then the excluded mutants grouped by pattern. Excluded mutants are out of
   Bradley's derived totals.
5. **Survivable** (`report.sections.survivable`, default on): every acknowledged mutant (any
   verdict, timed out included) grouped by declaring test element and by `@Domain` label, with
   the author's `text` where present and a per-run history bar.

### History bars

Each acknowledged mutant in the survivable section gets one cell per recorded run in its key's
own delta-log window (oldest first, never crossing a re-baseline), plus a cell for the current
run:

- **green** = `KILLED`
- **red** = `SURVIVED` (the only failure signal)
- **gray** = everything that is neither pass nor fail: `TIMED_OUT`, `EQUIVALENT`, crashes
  (`RUN_ERROR`/`MEMORY_ERROR`/`NON_VIABLE`), `NO_COVERAGE`, missing data

With no readable delta log, no bar cells are drawn (never a fake bar).

## Data files

All files land in PIT's report directory (or `report.output.path`), with the file names
configurable through `report.output.*_file`.

### `baseline.jsonl`

One JSON line per mutant, plus one line per class coverage fingerprint:

```json
{"h":"<method content hash>","op":"bradley.SCREENING_ZERO","d":"sem:...@L12","s":"SURVIVED","t":"com.example.FeeTest#feeRoundsDown","l":"CRITICAL","ack":false}
{"c":"com.example.Fee","fp":"<coverage fingerprint>"}
```

| Field | Meaning |
|---|---|
| `h` | method content hash — the method part of the content-addressed mutant key |
| `op` | operator id |
| `d` | delta signature (the change the mutant makes; semantic where it can be read, positional fallback otherwise) |
| `s` | status: one of the nine values above |
| `t` | killing test identifier, or `null` when none killed it |
| `l` | `@Stake` level (`IGNORABLE`/`NORMAL`/`IMPORTANT`/`CRITICAL`) |
| `ack` | `true` when acknowledged by `@Survivable` |
| `c` / `fp` | class name and its coverage fingerprint (the reuse input) |

The `(h, op, d)` triple is the stable mutant identity: it survives reformatting, and the history
and reuse features are keyed on it.

### `findings.jsonl`

One JSON line per mutant, **killed included** — the record the report is built from:

```json
{"h":"…","op":"…","d":"…","file":"src/main/java/…","line":12,"desc":"replaced the entire body with zero",
 "domains":["payments"],
 "acknowledgement":{"element":"com.example.FeeTest#feeRoundsDown","text":"covered by the integration suite","domains":["payments"]},
 "remediation":{"action":"write a test","reason":"taxonomy SURVIVED"}}
```

| Field | Meaning |
|---|---|
| `h`, `op`, `d` | the stable key triple |
| `file`, `line` | source location |
| `desc` | the mutation's own description |
| `domains` | union of the owning tests' `@Domain` labels, `[]` when ungrouped |
| `acknowledgement.element` | the `@Survivable` declaring test element (`Class` or `Class#method`), or `null` |
| `acknowledgement.text` | the annotation's `text`, `""` when absent |
| `acknowledgement.domains` | the declaring element's `@Domain` labels, `[]` when none |
| `remediation.action`, `remediation.reason` | the derived reviewer action and why it was chosen |

### `bradley.sarif`

SARIF 2.1.0, one `result` per **non-killed** mutant (a killed mutant emits no result), with one
`rule` per operator id. Per result:

- `level` comes from the `@Stake` significance, not the status: `CRITICAL` → `error`,
  `IMPORTANT` → `warning`, `NORMAL` → `note`, `IGNORABLE` → `none`;
- `properties['bradley/status']` preserves the full status;
- `properties['bradley/reviewerAction']` and `properties['bradley/remediationReason']` carry the
  remediation (same strings as `findings.jsonl`);
- `partialFingerprints` carries `bradley/methodContentHash`, `bradley/operator` and
  `bradley/deltaSignature` so a scanner can correlate the same mutant across runs.

### Optional series and trace

- `historyPath` — append-only delta log (one header per run + per-mutant records), the input to
  the Deltas and Trends tabs, the history bars and `bradley-reuse`.
- `metricsPath` — one aggregate line per run: score, per-status counts, duration, commit.
- `coveragePath` — one line per covered class per run (covered / total lines).
- `explainPath` — the JSONL explain trace: a policy record then one record per mutant with its
  access-path facts, classification, remediation and the rules that decided it, then exclusion
  records.

## Reading a run in practice

1. Open **Totals**: the score and the killed/survived/acknowledged split.
2. Open the **Coverage** tab and read the annotated lines. For each finding, read the status and
   the action span next to it. A `SURVIVED` at a line with no test at all is a coverage gap
   first; a `SURVIVED` on a tested line with `write a test` is an assertion gap.
3. Look at the **Deltas** tab when you have a delta log: a `KILLED → SURVIVED` transition is a
   regression in the test suite; `NO_COVERAGE → SURVIVED` is the most actionable gap.
4. Use the **Trends** tab to see whether the score and coverage are moving toward their targets.
5. In code-scanning tools, consume `bradley.sarif`: filter on `bradley/status` for the exact
   status and `bradley/reviewerAction` for what to do.
