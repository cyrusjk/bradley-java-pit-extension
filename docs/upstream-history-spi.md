# Upstream PIT — use cases for an expanded `History` SPI

Source material for a PIT tracker issue. Everything below is checked against PIT 1.30.2's own
source (`org.pitest.mutationtest.History`, `HistoryFactory`, `HistoryParams`,
`tooling/MutationCoverage`, `build/MutationTestBuilder`, `incremental/HistoryResultInterceptor`,
`engine/MutationIdentifier`, `ClassHistory`).

## What the SPI is today

```java
public interface History {
    void initialize();
    default Predicate<ClassName> limitTests(List<MutationDetails> mutants) { return limitTests(); }
    @Deprecated default Predicate<ClassName> limitTests() { return c -> true; }
    void processCoverage(CoverageDatabase coverageData);
    List<MutationResult> analyse(List<MutationDetails> mutationsForClasses);
    void recordResult(MutationResult result);
    void close();
}
```

- The engine calls `limitTests(...)` once, before coverage, to restrict which classes are covered;
  it calls `analyse(allMutants)` once with every mutation sorted by `MutationIdentifier`; results
  whose status is not `NOT_STARTED` become a pre-analysed unit, the rest are grouped and run; every
  result then passes `recordResult` (via `HistoryResultInterceptor`, before other interceptors)
  and `close()` at run end (`HistoryListener`).
- `HistoryFactory.makeHistory(HistoryParams params, WriterFactory output, Optional<Reader> input)`:
  `input` is one stream from `ReportOptions.createHistoryReader()`, `output` one file writer. PIT
  itself stores nothing with a config hash, a run id or a timestamp — `HistoryParams` passes the
  raw `ReportOptions`, `FeatureSelector` and `CodeSource` and leaves all interpretation to the plugin.
- PIT's only shipped implementations are `NullHistory` and `ErroringHistoryFactory`; the
  class-granularity history store is a separate plugin. Its record type is `ClassHistory`
  (`HierarchicalClassId id` + `coverageId`) — no statuses, no time, no per-mutant data.
- A mutant's engine identity is `MutationIdentifier = (Location(class, method, methodDesc),
  instruction indexes, mutator id)`. The location carries class and method **names**; the indexes
  are ASM instruction offsets that shift when anything earlier in the method (or class bytecode)
  changes.

## Use case 1 — reuse only what changed, at mutant granularity

**Want.** A class has 400 mutants across 12 methods; one method's body changes. Re-run the ~35
mutants in that method, reuse the other ~365 verdicts from the prior run — and keep reuse working
when a method is moved, renamed, or shifted by an edit above it.

**Gap.**

1. `limitTests` is the only per-mutant hook in the interface, and it returns
   `Predicate<ClassName>`: class granularity, and only for coverage. There is no predicate over
   `MutationDetails` and no way to ask history about one mutant.
2. Pre-analysed results are matched back to the current run by exact `MutationIdentifier`
   (`MutationTestBuilder.filterAlreadyAnalysedMutations` builds a `Set<MutationIdentifier>`). A
   plugin can therefore only reuse a verdict by handing back the *current* `MutationDetails` with a
   reused status. That works, but PIT defines no key or keying seam — every plugin invents its own
   identity and store.
3. `MutationIdentifier` is not stable under the edits that matter: renaming a method changes
   `Location`, and inserting an instruction shifts the indexes. A reuse key has to ignore both
   names and offsets (a content hash of the method + operator + normalised mutation delta), which
   nothing in the SPI provides or specifies.
4. There is no partial query: `analyse` receives the whole mutant list once. "Which of these
   mutants are reusable?" cannot be asked per class, per method, or per key; the plugin has to
   index its whole prior store itself.

**Illustration.** Today the plugin can only do this inside `analyse`:

```java
// plugin-private keying; PIT sees only "here is a reused verdict for this current mutant"
for (MutationDetails m : mutants) {
    Key k = myKeyer.key(m);               // no SPI key type, no SPI keyer
    Prior v = myStore.lookup(k);          // private store format, private reader
    out.add(v != null ? new MutationResult(m, v.status()) : notAnalysed(m));
}
```

With a shared, stable mutant key the same loop becomes a contract the engine (and any other
plugin — report, prioritiser) can also use.

## Use case 2 — prioritise what runs first

**Want.** Order the mutants that still need analysis so cheap kills or likely-regressed mutants
run first, or deprioritise stable survivors.

**Gap.** `MutationTestBuilder` sorts mutants by `MutationIdentifier` and orders units by
`AnalysisPriorityComparator` (unit priority only). The one way a `History` can reorder mutants is
an undocumented hack noted in the builder's own comment: return a `NOT_STARTED` result whose
details have a modified test order. That is not part of the `History` contract and is easy to
break silently.

## Use case 3 — query history by time window

**Want.** The questions a persisted history exists to answer:

- status transitions (e.g. `KILLED → SURVIVED`) across the last N runs;
- survivor age / stable survivors (survived for N consecutive runs);
- operator yield over time (which operators keep surviving);
- mutation score for a commit cohort, or between two runs;
- report bars over the last K runs, and knowing which runs are comparable at all.

**Gap.**

- The factory gets **one** `Optional<Reader>` for one history file and **one** `WriterFactory`.
  There is no multi-run store, no run id, no commit/base, no timestamp: PIT's `History` API cannot
  represent "run 7" or "the last 10 runs".
- `History` is a single-run read-modify-write callback (`analyse`/`recordResult`/`close`); it has no
  query surface at all. A plugin can build its own append-only log (the Bradley implementation
  keeps a delta log whose header carries run id, commit, base, config hash, schema, tool), but
  nothing in PIT's types exposes that log to a report plugin or another consumer, and there is no
  contract for ordering or retention.
- `ClassHistory` — the only history record PIT ships — holds `id` + `coverageId` only. It cannot
  carry a verdict, let alone one per run.
- Consequently longitudinal reports must re-open the plugin's private store out-of-band (a report
  listener reading the same path the history plugin wrote). Two plugins end up coupled to one
  private file format, which is the opposite of an SPI.

**Illustration.** "Which mutants regressed from KILLED to SURVIVED between the last two runs?"
needs per-mutant statuses for both runs, keyed stably, plus run identity to select the two runs.
None of those three things exists in the interface; all three have to be reconstructed by the
plugin from a stream it alone knows how to parse.

## Use case 4 — rebaseline boundary detection

**Want.** A change to anything that alters what a result means — mutator set, active feature
flags, RTA/coverage policy, tool/JDK version — starts a new baseline. Prior verdicts are not
compared against the new run: no mass transitions, no reuse across the boundary, and reports show
one explicit "rebaselined (reason)" boundary rather than ten thousand diffs.

**Gap.**

- Nothing in the SPI has a configuration identity, or a boundary marker, or a reason field.
  `HistoryParams` hands over raw `ReportOptions` / `FeatureSelector` / `CodeSource`; every plugin
  must decide for itself which options affect result validity and how to hash them.
- PIT never compares configuration between runs and never persists it with history. A changed
  mutator set or feature list is invisible to the engine's history handling; if a plugin stores a
  simple snapshot keyed by mutant/class, the change simply looks like thousands of status changes.
- The one boundary-adjacent hook, `limitTests`, governs coverage test selection, not whether prior
  verdicts are still valid (and its no-arg overload is deprecated — the seam is still moving).
- Without a rebaseline event in the SPI, reuse and reporting each have to guard independently: the
  Bradley implementation hashes the sorted mutator set + feature strings (its config hash must
  also fold the RTA policy, or a policy change reads as mass transitions), resets reconstructed
  state when the hash changes between run headers, and emits an explicit rebaseline delta for the
  first run or any config change.

**Illustration.** Run 1 uses `CONDITIONALS_BOUNDARY`, run 2 adds `NEGATE_CONDITIONALS`. PIT's
history API cannot tell the plugin the configuration changed; a status-based store reports every
newly generated mutant as a transition and every dropped mutant as removed. Detecting it requires
recomputing a hash of the relevant `ReportOptions` and persisting it in the plugin's own format.

## What the gaps imply for the interface

| Gap | SPI seam it calls for |
|---|---|
| no stable mutant identity; every plugin invents a key | a mutant-key abstraction (content-addressed, name/offset-independent) or keyer extension point, usable by history and reports |
| whole-class filtering only; whole-list `analyse` only | mutant-level filter/query hook (e.g. predicate/filter on `MutationDetails`, or lookup by key) |
| single stream + single snapshot; no run identity | run metadata carried through the SPI (run id, commit/base, timestamp, config hash) and a multi-run/append-only store contract |
| no config boundary | rebaseline signal/record with a reason; engine and reports agree not to compare across it |
| undocumented `NOT_STARTED` reorder | explicit prioritisation hook |

All of these can be additive defaults or new optional types so existing `History` implementations
(the class-hash store, other history plugins, `NullHistory`) keep compiling and behave unchanged.
