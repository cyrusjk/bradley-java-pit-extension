# Execution economy — where Bradley's wall-clock goes (Phase 7 gate)

Phase 7 gate question (PLAN Phase 7, DESIGN C9):

> Does test-execution overhead dominate Bradley's run time (vs mutation generation / bytecode /
> analysis / rebuild), and is the accelerated runner justified or is the default "not worth the
> maintenance" confirmed?

**Verdict.** Yes — mutation analysis (per-mutant bytecode redefinition, JUnit5 container setup and
test execution) dominates at 96–98% of PIT wall-clock; mutation generation is <1% and coverage
analysis is ~1–2%. **No — the accelerated runner (C9) is not warranted at this profile**: it targets
only the JUnit5/test-execution slice (~14% of measured wall), while PIT's own per-mutant class
redefinition (56% of per-mutant CPU) and Bradley's report generation (: ~29% of wall) sit outside
it. The default expectation ("not worth the maintenance") is confirmed. The cheaper levers are a
report-render profile and killing-test memoisation (measured: 8.6–9.3% fewer test executions,
~1–2% wall).

> **Correction (2026-12-16, recommendation #1):** profiling under recommendation #1 shows the
> ~48–49 s attributed to `runEnd` is not report writing — `runEnd` takes ~1.1 s; the post-minion
> listener tail is `handleMutationResult` → `BytecodeKeyer` → `ClosureHash.compute` re-reading and
> re-parsing class bytes per mutant. See "Recommendation #1 — profile and trim" at the end.

## Method

Controlled target: the dogfood run defined by `scripts/check_dogfood.sh` — Bradley's own leaf
packages (8 packages), 49 test classes, 18 mutators, `--threads 8`, JDK 25.0.5.1+2, branch
`mutation-tooling/phase7-execution-economy-measurement`. The PIT command is byte-for-byte the one in
`scripts/check_dogfood.sh` except for `--outputFormats` / `--verbose` variations below. No production
code was changed.

Three PIT runs, all against the same compiled classes (`--sourceDirs src/main/java`):

| run | flags | purpose |
|---|---|---|
| A | `--verbose`, `--outputFormats bradley,XML` | per-mutant minion timers + PIT stage timings |
| B | default logging, `--outputFormats bradley,XML` | plain wall-clock / CPU with the shipped listener |
| C | default logging, `--outputFormats XML` (no bradley listener) | isolate Bradley listener runEnd cost |

PIT prints its own phase timings (`- Timings`) in every run, and with `--verbose` the minion logs
`replaced class with mutant in N ms` (PIT `HotSwap.insertClass`, measured around the class
redefinition) and `processed mutation in N ms` (PIT `MutationTestWorker.run`, the whole per-mutant
step including hot-swap and tests). Summing those lines over the run gives per-mutant CPU; dividing
by `--threads 8` gives the wall-equivalent.

**Measurement conditions.** All three runs overlapped a sibling Gradle
`build verify`/`checkDogfood` process on the same 12-vCPU host (load average ~37). Absolute wall
times are therefore inflated and variable (runs A and B have the same configuration but 168 s vs
201 s). The structural shares come from PIT's internal timings and minion timers, which are affected
proportionally; a quiet-machine re-run should be used before turning these into absolute budgets.

### D4J reference data

From `docs/results-math.json` (Defects4J `Math`, 106/106 bugs): 56,727 mutants, summed per-bug
`elapsed_s` = 10,338.9 s = **172.3 min** (~329 mutants/min). The timer includes per-bug
`d4j checkout`/`compile` on the original first pass (not separated in the data) and the PIT run;
the 11 JUnit 3 bugs re-scored on 2026-12-16 record PIT-only time. 49,544 of the mutants (87.3%)
are covered and execute tests; 7,183 (12.7%) are `NO_COVERAGE`, 420 timed out, 117 non-viable.
PIT's fixed per-run phases measured below (coverage ~2 s + generation <1 s) across 106 bugs are
<2% of the sweep; the remainder is mutation analysis plus the unmeasured rebuild.

## Measured breakdown

### PIT stage timings

| phase | Run A (verbose) | Run B (plain) | Run C (XML only) |
|---|---|---|---|
| pre-scan + scan classpath | <2 s | <2 s | <2 s |
| coverage and dependency analysis | 2 s | 2 s | 2 s |
| build mutation tests (generate) | <1 s | <1 s | <1 s |
| run mutation analysis | 164 s | 197 s | 149 s |
| PIT total | 167 s | 200 s | 152 s |
| wall (`/usr/bin/time`) | 167.93 s | 201.50 s | 153.07 s |
| user/sys CPU | — | 1079.6 / 55.2 s | 1039.7 / 54.6 s |

Mutation counts: 1,963 generated (committed baseline has 1,948 rows), 41 `NO_COVERAGE`, 3
`TIMED_OUT` (field-write), 49 test classes examined, 5,596 tests executed (2.85 per mutation);
slowest test 131–134 ms, none over the 2 s timeout. Generation is a rounding error in every run.

### Inside "run mutation analysis" (Run A)

- The run used 73 `MutationTestUnit`s (`Running 73 units`, one minion JVM per mutated-class unit),
  71 classes mutated.
- Minion timers: 1,918 `processed mutation` lines sum to **427.5 s CPU** (mean 223 ms/mutant).
  Of that, 1,922 `replaced class with mutant` lines sum to **239.7 s CPU** (mean 125 ms/mutant,
  **56%** of per-mutant CPU) — PIT's `HotSwap.insertClass` class redefinition.
  The remainder, **187.8 s CPU** (mean 98 ms/mutant, **44%**), is JUnit 5 container creation plus
  test execution.
- At 8 threads that is 53.4 s wall-equivalent total (30.0 s hot-swap + 23.5 s test execution).
  The minion activity spans ~109 s of log timestamps; residual (~60 s) is minion JVM
  startup/teardown (73 JVMs), test-classpath transfer and critical-path imbalance — the largest
  single class unit was `TrendsTab` at 188 mutants / 49.2 s CPU (`ReportWriter` 209 / 49.1 s).
- After the last minion log line (07:21:24) there is a **49 s gap** with no minion activity until
  PIT prints `Completed in 167 seconds` (07:22:13). Run B vs C confirms this is the Bradley
  listener's `runEnd`: 201.5 s vs 153.1 s = **48.4 s** for writing baseline/SARIF/findings/HTML.

### Wall-clock decomposition (Run A)

| phase | time | share of wall |
|---|---|---|
| scan + pre-scan | ~2 s | ~1% |
| coverage and dependency analysis | 2 s | ~1% |
| build mutation tests (mutation generation) | <1 s | <1% |
| run mutation analysis — minion phase (hot-swap 30 s + tests 24 s + minion startup/scheduling ~60 s) | ~115 s | ~68% |
| Bradley listener `runEnd` (baseline, SARIF, findings, 3.5 MB HTML report) | ~49 s | ~29% |

The report cost is at least as large as the whole test-execution slice, and PIT's own per-mutant
class redefinition is larger still. Only the 44% test-execution part of per-mutant CPU is what a
replacement test plugin could touch.

## Answers to the gate question

**(a) Is test-execution overhead dominating?**
Yes. "Run mutation analysis" is 164/167 s (98%) of PIT wall in Run A and 149–197 s of 152–201 s in
Runs B/C; generation is <1 s (<1%) and coverage/dependency analysis 2 s (~1%). Within the minion
phase the cost is per-mutant redefinition + JUnit 5 container init + test bodies, not bytecode
generation. The D4J sweep (292 mutants/min over 56,727 mutants) tells the same story: its fixed
analysis/generation phases are negligible; test execution plus rebuild dominate.

**(b) Is the accelerated runner (C9) warranted?**
No, not now. Measured headroom: the JUnit 5/test-execution slice is 187.8 s CPU ≈ 23.5 s
wall-equivalent (~14% of Run A wall), and an accelerated runner cannot remove test bodies, PIT's
hot-swap redefinition (239.7 s CPU ≈ 30 s), or minion process/scheduling overhead. Even eliminating
all JUnit 5 container overhead would save roughly 10–15% of wall at high maintenance cost (PIT's
test-plugin contract has a hard ABI break and requires pinning/CI across two PIT versions).
The default "not worth the maintenance" is confirmed for the current profile.

**(c) What is the cheaper lever, and its expected benefit?**
Measured on Run A's actual test order (`testsInOrder` + killing test per mutant, 5,765 test
executions):

- **Killing-test memoisation** (remember the last killer per scope, try it first):
  - per `(class, method)`: 5,765 → 5,272 executions, **−8.6%**;
  - per `(class, method, operator)`: **−9.3%**;
  - per class only: no gain (−0.7% worse — the last killer may not cover the next mutant).
  The saving is bounded to ~14% of wall, so its expected wall benefit is only ~1–2% — and it is
  **not reachable from a plugin**: verified against PIT 1.30.2 / 1.29.10, `TestPrioritiser`
  assigns tests per mutant before execution starts (`buildMutationTests` → `MutationSource`) and
  never sees a result, so within-run "last killer" feedback has no SPI seam (`docs/history/decisions.md`
  2026-12-16). The measurement is the upper bound if PIT gains that hook.
- **Prioritisation**: 66.5% of killed mutants are already killed by the first test PIT tries (mean
  killer position 1.8). The oracle ceiling ("killer always first") cuts test executions from 5,765
  to 2,368 (**−58.9%**). A history-learned prioritiser is the only lever with real headroom in this
  phase, bounded by the same ~14% wall slice (~8% total wall at the theoretical ceiling).
- **Report generation**: the largest measured avoidable block is Bradley's own `runEnd` report
  writing at ~48–49 s (~29% of wall). Profiling `ReportWriter`/`runEnd` is cheaper than any engine
  work and has more upside on this run than memoisation.

## Recommendation

Do not build the C9 accelerated runner. The measurement confirms the default: test execution
dominates over generation/analysis, but the part a replacement runner can attack is a minority of
total cost, and its maintenance risk is the highest on the roadmap. Instead:

1. Profile and trim the Bradley listener `runEnd` (~49 s / 29% here) — the cheapest measured win.
2. Killing-test memoisation (per `(class, method)` or `(class, method, operator)`) would save ~9%
   of test executions (~1–2% wall), but PIT's `TestPrioritiser` SPI is pre-execution only and gets
   no result feedback, so it is blocked from a plugin (`docs/history/decisions.md` 2026-12-16); needs an
   upstream hook first.
3. If more speed is needed, a history-driven test prioritiser has a 59% test-execution ceiling to
   aim at; revisit C9 only after 1–3 and only if a quiet-machine profile shows JUnit 5 container
   setup is over half of total wall on a real project.

---

## Recommendation #1 — profile and trim the listener (2026-12-16)

**Result.** The listener cost is not `runEnd` report writing (~1.1 s); it is the post-minion tail
of `handleMutationResult`: `BytecodeKeyer` built a fresh `ClosureHash` walk per mutant, and each
walk re-read class bytes from the classpath jars/directories and re-parsed every class for every
subtype/declaring-class query. The profile also exposed one O(n²) in `runEnd`'s `buildTabData`
(`collector.getAddresses()` copied the whole address map inside the per-finding loop).

### Profile (JFR `settings=profile`, main process)

Same dogfood PIT command as `scripts/check_dogfood.sh` (8 threads, JDK 25.0.5.1+2, 12-vCPU host)
plus `-XX:StartFlightRecording=...,settings=profile,dumponexit=true`; main-thread execution
samples grouped by listener phase (the JFR sample clock is fixed across the two runs — shares and
relative counts are the stable signal; absolute wall times are load-sensitive, see conditions
below):

| phase (main-thread samples) | before | after | change |
|---|---|---|---|
| `handleMutationResult` total | 2328 | 166 | ~14× fewer |
| — `BytecodeKeyer` → `ClosureHash.compute` | 2275 | 127 | ~18× fewer |
| — collector (annotations/access-path/etc.) | 52 | 36 | similar |
| `runEnd` total | 82 | 68 (incl. `--explain` trace write) | similar |
| — `buildTabData` (before: O(n²) addresses copy) | 48 | 21 | ~2.3× fewer |
| — `ReportWriter`/HTML render | 25 | 24 | similar |
| — baseline / SARIF / findings.jsonl | 8 | 15 | similar |
| all main-thread samples | 2699 | 679 | ~4× fewer |

`runEnd` itself (artifact mtimes, before run): `mutations.xml` 38.577 s → baseline 38.634 s →
SARIF 38.658 s → findings 38.674 s → `bradley-report.html` 39.717 s, i.e. **~1.1 s** for all four
outputs (artifact sizes: 3.84 MB HTML, 0.79 MB findings, 0.63 MB baseline, 45 KB SARIF). The
Phase 7 "49 s gap after last minion line" was the main process still working through
`handleMutationResult` result processing, not `runEnd`.

### Trim

1. `BytecodeKeyer` memoises the closure hash per `(class, method, desc)` for the run: a method's
   closure is fixed while the classpath is fixed, so every mutant in the same method shares it
   (the per-mutant walk was the whole cost; `ClosureHash.compute`'s per-walk contract for
   unresolvable dependencies is unchanged, the keyer simply keeps one result per method per run).
2. `ClassPathBytes.fromClasspath` memoises class-name → bytes (including misses) for the run, so a
   repeated lookup no longer re-opens jar entries/reads files; `ClassPathIndex.jarHash` caches the
   jar SHA-256 per jar path instead of per referenced class.
3. `ClosureHash.Walker` caches per-class parsed metadata (superclass, interfaces, declared method
   signatures), the transitive supertype set and the project-name predicate for the walk instead
   of re-parsing with ASM on every query.
4. `CollectorListenerFactory.buildTabData` hoists `collector.getAddresses()` out of the per-finding
   loop; `CoverageTab` uses a `Set` for code-line membership.

### Before / after (same JFR command)

| metric | before (08:40, load ~10–30) | after (09:15, load 46–55) |
|---|---|---|
| PIT total ("Completed in") | 313 s | 172 s |
| PIT run mutation analysis | 309 s (5m9s) | 163 s (2m43s) |
| process wall (`/usr/bin/time`) | 313.1 s | 175.6 s |
| main-thread listener samples | 2699 | 679 |
| `handleMutationResult` samples | 2328 | 166 |
| `ClosureHash.compute` samples | 2275 | 127 |
| mutants generated | 1983 | 2005 (+22 from new code) |

The after run was measured under **higher** concurrent load (load average 46–55 vs ~10–30 at the
before start; both overlapped sibling Gradle builds on the same 12-vCPU host), so the wall drop
(313 → 176 s, −44%) is conservative; the sample counts (same JFR period and command) show the
listener keying cost dropped ~14× and the ClosureHash slice ~18×. Absolute wall numbers remain
load-sensitive and should be re-taken on a quiet machine before becoming a budget.

### Output compatibility

`findings.jsonl`, SARIF, baseline and report schemas/content are unchanged. Because the dogfood
target itself includes `bradley.pit.bytecode.*` and `bradley.pit.run.*`, editing `ClosureHash`/
`BytecodeKeyer` re-keys the self-referential closure hashes and adds +22 mutants from the new
cache code; `docs/dogfood-baseline.jsonl` was regenerated (1990 mutants, 1918 killed / 96.4%,
28 SURVIVED, 41 NO_COVERAGE, 3 TIMED_OUT; the known `RatchetGate.check` d=76 flake is recorded
non-KILLED conservatively) and the two new cache-miss-equivalent `Map.put` swaps were recorded in
`docs/history/dogfood-backlog.md`. All existing byte-pin/contract gates are green.

---

## Recommendation #3 — history-driven test prioritiser: quiet-machine re-measure and gate (2026-12-16)

**Result.** No code. The quiet-machine re-measure still shows a real test-execution share (~20% of
wall-equivalent) after the report-render trim, but PIT's `TestPrioritiser` cannot order tests by
the last killer from a Bradley plugin: `assignTests(MutationDetails)` runs once per mutant at
mutation-generation time, before any minion executes, and receives no results
(`docs/history/decisions.md` 2026-12-16, killing-test memoisation). The only plugin-reachable ordering is
static/prior-run (a persisted baseline), and that data exists only for mutants Bradley's reuse
already skips.

### Quiet-machine re-measure

Same dogfood PIT command as `scripts/check_dogfood.sh` plus `--verbose` and
`--outputFormats bradley,XML` (Run A's flags), on the tree with the trim and SPI finding merged
(`f090d2b` + `ba38af5`), JDK 25.0.5.1+2, 12-vCPU host, 8 threads, 10:02:36–10:04:43 UTC. No other
PIT or Gradle JVM was running at launch (checked via `ps`); load average at start
14.11/23.28/27.20 (1-min residual from a sibling `checkDogfood` that had just exited), at end
33.20/26.97/28.03 (sibling card t_eb02929b started another dogfood run at ~10:04:25, overlapping
the last ~18 s).

| phase | measured |
|---|---|
| pre-scan + scan classpath + coverage + build mutation tests | <1 + <1 + 2 + <1 s |
| run mutation analysis | 123 s (2m3s) |
| PIT total ("Completed in") | 126 s |
| wall (`/usr/bin/time`) | 127.75 s |
| user/sys CPU | 1025.1 / 54.6 s |
| mutants generated / killed | 2,005 / 1,936 (97%) |

Inside run mutation analysis (`--verbose` minion timers, same method as Run A):

| slice | CPU | share of per-mutant CPU | wall-equivalent @8 threads | share of 127.75 s wall |
|---|---|---|---|---|
| `processed mutation` (1,959 lines, mean 230 ms) | 450.3 s | 100% | 56.3 s | 44.1% |
| — `replaced class with mutant` hot-swap (1,964 lines, mean 127 ms) | 249.7 s | 55.5% | 31.2 s | 24.4% |
| — test execution + JUnit 5 container init (remainder, mean ~102 ms/mutant) | 200.6 s | 44.6% | 25.1 s | 19.6% |

Residual ~71 s of wall is minion JVM startup/teardown across the units, test-classpath transfer
and critical-path imbalance, not test bodies. The trim took the listener tail out (175.6 s under
load 46–55 → 127.75 s here), so the test-execution slice is now a larger fraction of the shorter
wall: ~20% wall-equivalent (44.6% of per-mutant CPU), about what Run A's 24 s / 168 s gave after
trimming the report cost. The oracle "killer always first" ceiling (−58.9% of test executions)
over that slice is 14.8 s ≈ 11.6% of wall — and it is an oracle, not a plugin-reachable ordering.

### Clean-machine re-measure (2026-12-16 10:33–10:35 UTC)

Re-taken after the tranche merge, using the exact dogfood command in `scripts/check_dogfood.sh`
(no `--verbose`), `BRADLEY_SKIP_GRADLE=1`, JDK 25.0.5.1+2, 12-vCPU host, 8 threads. At launch `ps`
showed no other PIT/Gradle/JVM process and load average was **7.54 / 18.07 / 19.98** (1-min 7.5 on
12 vCPU); it rose to 26.52 by run end as a sibling card started a D4J `javac` rescore in the last
few seconds.

| metric | loaded re-measure (10:02, load 14–33) | clean re-measure (10:33, load 7.5 at start) | delta |
|---|---|---|---|
| wall (`/usr/bin/time`) | 127.75 s | 110.97 s | −13.1% |
| PIT "Completed in" | 126 s | 110 s | −12.7% |
| run mutation analysis | 123 s | 107 s (1m47s) | −13.0% |
| coverage and dependency analysis | 2 s | 2 s | — |
| build mutation tests | <1 s | <1 s | — |
| pre-scan + scan classpath | <2 s | <2 s | — |
| user/sys CPU | 1025.1 / 54.6 s | 1030.07 / 55.27 s | flat |
| mutants generated / killed (PIT) | 2,005 / 1,936 (97%) | 2,020 / 1,946 (96%) | +15 / +10 |
| baseline rows | — | 2,005 rows: 1,929 killed, 29 survived, 44 no-coverage, 3 timed-out | gate passes |

Cause: the 13% lower wall with identical CPU is machine contention, not code — the loaded run's
start overlapped the tail of a sibling `checkDogfood`; the +15 mutants are the merged C5 change
(`main` at 10:33 vs the branch measured at 10:02). Test-execution share is unchanged at ~25 s
wall-equivalent (~23% of the shorter wall), so the Recommendation #3 conclusion holds.

### SPI check (re-verified in the 1.30.2 sources)

`TestPrioritiserFactory.makeTestPrioritiser(Properties, CodeSource, CoverageDatabase)` →
`TestPrioritiser.assignTests(MutationDetails) → List<TestInfo>` is called from
`MutationSource.createMutations` while `MutationTestBuilder` builds all units, before
`MutationAnalysisExecutor.run` starts a minion (`MutationCoverage.runAnalysis` finishes
`buildMutationTests` first). The minion consumes the fixed `MutationDetails.testsInOrder` list
(`MutationTestWorker.processMutation`). There is no call between mutants and no result input, so
"remember the last killer and try it first" cannot be expressed from a plugin. The cross-run
variant (a static prioritiser reading the previous baseline's `t` killing-test field) is
expressible, but Bradley's `ReuseHistory` already reuses every mutant whose key and class
fingerprint are unchanged — exactly the mutants for which a prior killer exists; the mutants that
actually execute have new keys (or are verify samples), so the history supplies no per-mutant
killer for them. Ordering by aggregate test kill-rate history is possible in principle but has no
measured benefit and was not built.

**Conclusion.** Gate condition 2 (test execution still a real share) is met; the implementation
path is blocked by PIT's SPI for the ordering this card asks for (last killer), so the card
completes gate-not-meetable with no code. Revisit only if PIT adds per-mutant result feedback to
`TestPrioritiser` or re-prioritisation inside the minion.
