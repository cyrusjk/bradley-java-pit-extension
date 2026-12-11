# Design review — event model (2026-12-11)

Baseline: `14f657e`. Scope: the *event space* — how a mutant's result is represented, emitted,
accumulated, and projected into the baseline, SARIF, mutation-metrics, coverage, and history
outputs. Method: read the value objects, the listener wiring, the delta log/replay, and the
metrics series against event-sourcing / domain-event / reactive-stream convention, and against the
standing rule *"collect during the run, derive after all events are processed"* (a fact is stored;
a count or a score is derived from the facts downstream, never stored alongside them).

Findings are ranked by scope (broadest first) then severity. Severity is the fix order.

---

## F1 — Derivation runs on the producer, not the consumer (the flow is inverted)

**Scope:** architecture · **Severity:** highest

The listener *counts and scores* at emit time and stores the numbers, instead of emitting the
granular facts and letting the receiver derive.

- `run/CollectorListenerFactory.java:123-133` — `emitMetrics` iterates the findings and does
  `statuses.merge(finding.status(), 1, Integer::sum)` (that is counting), then calls
  `collector.score()` and stores both in a `MetricsEvent`.
- `metrics/MetricsEvent.java` — the value object **stores** `score`, `statuses` (counts), and
  `mutantTotal`: three derived numbers, none of which is a fact.

This is "counting when the actual results are available." The granular facts (each mutant's status
+ killing test + level) exist at that point and are collapsed into a scalar, then discarded from
the series. A downstream consumer cannot re-derive anything the producer did not choose to count.

**Correct state:** the listener emits one granular event per mutant result (identity + status +
killing test + level); the score, per-status counts, and mutant total are derived by the consumer
after all events are accumulated. The producer never computes an aggregate.

**Contract:** none pins this today — P6.6 encodes the *collapsed* shape. A new contract row is the
first remediation step (see the plan), not a silent edit.

## F2 — There is no event model: "event" means three incompatible things, and each output is its own imperative projection

**Scope:** architecture · **Severity:** high

`MutantResult` (a fact), `Transition` (a from→to diff), and `MetricsEvent` (a pre-computed
aggregate) share no contract, no common base, and no "what happened" semantics. The same raw
results are collapsed four different ways by four independent collectors:

- `collect/ResultCollector.java` → `baseline.jsonl` + `bradley.sarif` + metrics;
- `reuse/ReuseHistory.java` → reuse baseline;
- `history/TransitionComputation.java` → `RunDelta` → `DeltaLog`;
- `run/CollectorListenerFactory.emitCoverage` → coverage series.

There is no single event stream these are projections *of*. Convention: one stream of facts, N
consumers that each accumulate and derive their own view.

**Correct state:** one event type (a mutant's outcome) is the single source of truth; every output
is a projection over it. `ResultCollector.results()` is the closest thing to that stream today and
is the natural seam to name it.

**Contract:** DESIGN §6.3 (longitudinal analyses) implies "derived from the reconstructed
snapshots, never read from a stored marker" — that principle is stated but not enforced across the
metrics series.

## F3 — Derived aggregates are persisted as facts, duplicating the source of truth

**Scope:** subsystem · **Severity:** high

`MetricsEvent` stores `score`/`statuses`/`mutantTotal` while the delta log separately retains the
granular `MutantResult`s. A mutant's status now lives in two places, and the two can drift. The one
place this got right is `MetricsEvent.of` deriving `mutantTotal` as `Σ statuses`; storing `score`
and `statuses` is the same mistake one level up.

**Correct state:** the granular results are the only store; every aggregate is a query over them.

**Contract:** P6.6 Obligations O2/O3/O4 (score / statuses / mutantTotal) should be re-expressed as
*derived* fields with a single derivation path, not stored fields.

## F4 — The score formula is implemented twice

**Scope:** subsystem · **Severity:** medium

`history/RunSnapshot.java:35-51` and `collect/ResultCollector.java:101-116` each independently
implement "KILLED / (KILLED + SURVIVED), excluding IGNORABLE" over different data structures
(`MutantResult` vs `MutationFinding`). Both were touched in the same session this week — that is
the drift risk made concrete.

**Correct state:** one `MutationScore` (or equivalent) over the granular results; both consumers
call it.

**Contract:** P6.6 O2 + P7.1 O8 must agree on the score definition in one place.

## F5 — The delta log is not a pure event stream: N events are batched into one line

**Scope:** local · **Severity:** medium

`history/DeltaLog.java:119-139` (`newMutantsLine`) and `141-154` (`removedLine`) write an *array*
of mutants as a single JSON line, so one record ≠ one event. `history/HistoryStore.java:100-108`
then has to parse a batch. A one-event-per-record log is tailable and replayable event-by-event;
the array form breaks that.

**Correct state:** one event per line; the loader reads one event per line.

**Contract:** the delta-log schema is internal (not a named contract); pinning it is part of the
remediation, not a pre-existing obligation.

## F6 — `Transition` stores a redundant `from`, and `removed` drops the removed result

**Scope:** local · **Severity:** low

- `history/Transition.java` carries `from` *and* `to`; `from` is derivable from the accumulated
  state during replay, so it is stored state, not a fact-delta.
- `history/RunDelta.java:61` — `removed` is `List<MutantKey>`; replay does `state.remove(key)`
  (`HistoryStore.java:106`), losing the removed mutant's final status/killing test. "What was
  removed" is unrecoverable from the log alone.

**Correct state:** the log is self-contained — a removal names the mutant *and* its last state;
`from` is either dropped (derivable) or kept only as a replay-time consistency check.

## F7 — Appender and event-envelope duplication

**Scope:** local · **Severity:** low

`metrics/MetricsAppender.java` and `metrics/CoverageAppender.java` are near-identical (append +
prune); `MetricsEvent`/`CoverageEvent` duplicate `timestamp`/`commit`. A shared event envelope +
one appender collapses both.

**Correct state:** one envelope (timestamp + commit + retention) and one append+prune routine; the
two series differ only in their payload.

---

## F8 — The delta log is implemented but not wired to the run path

**Scope:** architecture · **Severity:** critical to the granularity decision

`DeltaLog`, `TransitionComputation`, `HistoryStore`, `RunSnapshot`, `HistoryAnalyses`, and
`StructuralAnalyses` are all implemented and unit-tested, but nothing on the run path writes the
delta log: the only `History` SPI implementation is `ReuseHistory` (which writes a `Baseline`), and
the listener writes `baseline.jsonl`, `bradley.sarif`, and the metrics/coverage series. So the
"single source of truth" the granularity decision names is currently a test-only subsystem — the
wired stores are `baseline.jsonl`, the reuse `Baseline`, and the metrics series, none of which is
the delta log.

**Correct state:** a run appends its transitions to the delta log (the longitudinal, granular
source of truth); every other mutant-result store is either removed (the metrics series) or derived
from it (score/statuses/total).

**Contract:** P4.1 names the delta log as the append-only record, but its run-path wiring is not
expressed as an obligation. See the remediation plan.

---

## Summary

The root cause is F1+F2: each output was built as its own imperative task instead of as a
projection over one event stream. The granularity decision (single source of truth = the delta log,
no pre-aggregation, no duplicate stores) makes F8 the gating finding: the delta log must be wired
before the metrics series can be retired. The remediation order is F8 (wire the delta log) → F1/F3
(retire the pre-aggregated metrics series, derive from the delta log) → F4 (one `MutationScore`) →
F5/F6/F7 (log and envelope hygiene).
