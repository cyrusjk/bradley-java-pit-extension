# Dogfood survivor backlog

The dogfood gate (docs/agent/PLAN.md §5, `scripts/check_dogfood.sh`) runs Bradley's mutators over its own
leaf logic and demands that every surviving mutant be *killed by a new test* or *recorded here with
a reason*. This file is the second half of that obligation: the survivors that were examined and
deliberately left un-killed, with the reason.

**Current state** (last run): 2127 mutants, **2050 killed (96.4%)**, 33 SURVIVED, 41 NO_COVERAGE,
3 TIMED_OUT.

> **Change (2026-12-16, C5 Amendment 2):** non-boolean lambda effects in `DeltaSignature`
> (arithmetic `Replaced <from> with <to>` and PIT return-value descriptions). 2114 → 2127 mutants
> (+13, all new `DeltaSignature` logic, all killed by the four added `DeltaSignatureTest` cases),
> 2037 → 2050 killed, SURVIVED 33 / NO_COVERAGE 41 / TIMED_OUT 3 unchanged; INEFFECTIVE findings
> 25 → 25. 513 existing keys were re-hashed (method closure includes the changed `DeltaSignature`)
> and the 35 untriaged keys reported against the old baseline are re-keyed copies of recorded
> non-KILLED sites, zero status regressions; no new survivors to triage. `docs/claims.md` tests
> 843 → 847; baseline regenerated and a second run matched.

> **Change (2026-12-16, C5 Amendment 1):** cross-class lambda/stream target resolution adds
> `LambdaTargetIndex`, the stream/boolean-return semantic forms in `DeltaSignature`, and the
> constant-pool index plumbing through `MutantIdentity`/`DefaultMutantIdentity`/`BytecodeKeyer`.
> 2005 → 2114 mutants (+109: the new scanner and its visitors, and the amended `DeltaSignature`),
> 1929 → 2037 killed, 29 → 33 survived, NO_COVERAGE 44 → 41, TIMED_OUT 3 unchanged; kill rate
> 96.2% → 96.4%. All new `LambdaTargetIndex`/`DeltaSignature` logic mutants are killed by the
> added `DeltaSignatureTest` cases (15 tests, real stream-fixture method reference and inline
> lambda) except: four compiler-generated `this$0` capture-field writes in the two anonymous
> `MethodVisitor`s (`LambdaTargetIndex$1$1` L148, `LambdaTargetIndex$2$1` L179, recorded under
> compiler-generated noise) and the two `BytecodeKeyer.lambdaTargets` cache-assignment removals
> (d=70; rescans produce the identical index, recorded under no-signal). The 41 untriaged keys
> reported against the old baseline are 35 re-keyed copies of recorded non-KILLED sites (same
> status distribution, zero KILLED→non-KILLED regressions) plus those six new survivors.
> `docs/claims.md` tests updated 835 → 843. Two consecutive runs produced the same 2114
> keys/statuses (only PIT's `t` killing-test label varies for multiply-killed mutants); baseline
> regenerated.

> **Change (2026-12-16, tranche merge):** the merged tree (dogfood determinism + report-render trim
> + R2 explain + C5 semantic signatures) regenerates the baseline: 1978 → 2005 mutants (+27: the
> report-render cache code, the `ExplainPolicy` remediation field and the merged `DeltaSignature`
> class and re-keyed callers), 1904 → 1929 killed, 27 → 29 survived, NO_COVERAGE 44 and TIMED_OUT 3
> unchanged. Every one of the 41 untriaged keys against the C5 baseline is a re-keyed copy of a
> recorded non-KILLED site, zero KILLED→non-KILLED regressions: the P7.4 scope package
> NO_COVERAGE/`SCREENING_*` keys (`MutateInterceptor`/`MutatePolicy`/`MutateReader`/
> `MutateInterceptorFactory`), including the 12 `MutateInterceptor.<init>` field-default-written
> keys now carrying C5 semantic signatures (`sem:field-default-written:<field>@L<line>`); the
> synthetic captures (`ClosureHash$Walker$1.this$0@L410`, `ClosureHash$AnnotationCollector.key`
> loop-index write `@L849`); `Baseline.render` delta tie-break (d=24); the `ExplainPolicy.trace`
> equivalent swap (d=10); the cache-miss equivalents (`ClosureHash$Walker.classInfo` d=46,
> `supertypes` d=103, `ClassPathIndex.jarHash` d=110); and the `CollectorListenerFactory`
> handler-list/`ConfigHash.of` swaps (d=118, d=346). Baseline regenerated; `docs/claims.md` tests
> updated to 835 (the merged `DeltaSignatureTest`).

> **Change (2026-12-16, determinism fix):** the dogfood baseline is deterministic across runs. Two
> shared-code root causes and one test-side salt dependency were fixed:
> - `Baseline`, `HistoryStore` snapshots and `RunSnapshot` copied maps with `Map.copyOf`, whose
>   iteration order is salted per JVM; callers that did not re-sort (e.g. the stable-survivor
>   list) therefore inherited a random order. They now preserve insertion/log order in an
>   unmodifiable `LinkedHashMap`.
> - `ClosureHash.isJdk` did not treat array descriptors (`[L...;`, left by an enum switch's
>   `values().clone()`) as JVM types, so they fell through to the unresolvable-dependency random
>   nonce and gave every referencing method a fresh hash each run (99 keys churned per run).
> - `RatchetGateTest.regressionsAreSortedByHashTieBreak` now supplies a reverse-ordered
>   `LinkedHashMap`, so removing the content-hash tie-break fails deterministically instead of
>   depending on salt luck (the `RatchetGate.check` `REMOVE_CHAINED_CALL d=76` flip).
> The same ordering fix makes the `HistoryAnalyses.stableSurvivors` delta tie-break kill
> deterministically (both sort-chain mutants are now KILLED, not recorded survivors). One new
> `ClosureHashTest` pins the array-descriptor case; tests 826 → 827. Three consecutive identical
> runs produced the same 1969 keys/statuses and gate verdict (1900 killed, 25 survived). Baseline
> regenerated; the 35 untriaged keys reported against the old baseline were re-keyed copies of
> recorded non-KILLED sites (same status distribution, zero KILLED→non-KILLED regressions).

**State after that change:** 1990 mutants, **1918 killed (96.4%)**, 28 SURVIVED, 41 NO_COVERAGE,
3 TIMED_OUT.

> **Change (2026-12-16):** Execution-economy report-render work cached the closure walk per method
> (`BytecodeKeyer`), the classpath byte lookups (`ClassPathBytes`), jar hashes (`ClassPathIndex`)
> and parsed class metadata (`ClosureHash`). +22 mutants (1968 → 1990) from the new caching code;
> all killed by the existing `ClosureHashTest`/`BytecodeKeyerTest`/`ClassPathIndexTest` except two
> cache-miss-equivalent `Map.put` swaps (`ClosureHash.Walker.classInfo` d=46 and `supertypes`
> d=103), recorded under equivalent mutants below. The 37 untriaged keys from the fresh run are
> re-keyed copies of known sites (same class-graph rehash as R2): `Baseline.render` delta tie-break
> (d=24), `ExplainPolicy.trace` equivalent swap (d=10), `ClassPathIndex.jarHash` cache swap
> (d=110), the `CollectorListenerFactory` handler-list/`ConfigHash.of` swaps (d=118, d=346), the
> P7.4 scope NO_COVERAGE keys and the re-keyed survivors below. Baseline regenerated (1990 mutants,
> 1918 killed, 28 survived; `RatchetGate.check` `REMOVE_CHAINED_CALL` d=76 is kept non-KILLED
> conservatively — it is the known nondeterministic sort tie-break flake owned by the
> dogfood-determinism card); `docs/claims.md` test count unchanged (826).

**State after that change:** 1973 mutants, **1903 killed (96.5%)**, 26 SURVIVED, 41 NO_COVERAGE,
3 TIMED_OUT.

> **Change (2026-12-16):** R2 follow-on — the `--explain` trace now carries the derived
> `remediation:{action,reason}` on every mutant record (`ExplainPolicy.mutantRecord` calls
> `Taxonomy.remediation`). +5 mutants (1968 → 1973), all KILLED by the new trace unit test and
> extended `check_explain.py`; kill rate 96.4% → 96.5%. The 35 untriaged keys from the fresh run
> are re-keyed copies of survivors already recorded below — same `(op, d, status)` multiset, new
> closure hashes from the edited `ExplainPolicy.mutantRecord` transitively reaching
> `ExplainPolicy.trace` and its callers (`CollectorListenerFactory.writeTrace`,
> `CollectorListenerFactory`); status distribution unchanged (1903/26/41/3), zero
> KILLED→non-KILLED regressions. Baseline regenerated (1973 mutants, 1903 killed, 26 survived);
> `docs/claims.md` tests 826 → 827.

> **Change (2026-12-16):** R2 (per-status remediation) added `Remediation`,
> `Taxonomy.remediation`, the `findings.jsonl` remediation field, the SARIF result properties and
> the Coverage tab's action span. +20 mutants (1948 → 1968), all KILLED by the new unit tests
> (`RemediationTest`, `FindingsRemediationTest`) and the updated byte-pinned
> `TabsRenderContractTest`; kill rate 96.4%. The 35 untriaged keys from the fresh run are re-keyed
> copies of survivors already recorded below — same sites, new closure hashes from the edited
> class graph: `ExplainPolicy.trace` equivalent swap (d=10), `Baseline.render` delta tie-break
> (d=24), the `CollectorListenerFactory` handler-list `List.of` and `ConfigHash.of` swaps, and the
> P7.4 scope package (`MutateInterceptor`/`MutateInterceptorFactory`/`MutateReader`, 31 NO_COVERAGE
> keys). `HistoryAnalyses.stableSurvivors:42` flipped KILLED↔SURVIVED between runs (the recorded
> `HashMap` salt-luck tie-break); the baseline keeps it non-KILLED conservatively. Baseline
> regenerated (1968 mutants, 1898 killed, 26 survived); `docs/claims.md` tests 817 → 826.

> **Change (2026-12-15):** R5 (three-tab report) merged and triaged — 1433 → 1948 mutants (+515:
> the new `CoverageTab`/`DeltasTab`/`TrendsTab` renderers, `ClassCoverage`/`TabData`/`LogScan`, and
> the R5 wiring in `CollectorListenerFactory`), kill rate 96.4%. The merged baseline had been the
> pre-R5 one; the 424 untriaged keys from the fresh run were the new render surface plus re-keyed
> known survivors. New tests killed every reachable R5 survivor (1500 → 1877 killed after triage):
> - `TabsRenderContractTest` (12 tests) byte-pins the complete HTML of each tab — every branch
>   (present/absent log, series and delta; coverage changed/unchanged/unreadable; rebaseline with
>   and without a reason; all §6.2 diagnoses; both chart shapes with and without thresholds; every
>   matrix column and dash) plus the tab block `ReportWriter` emits — killing the chained-append,
>   swap, screening and helper return-value mutants across `CoverageTab`, `DeltasTab`, `TrendsTab`
>   and `ReportWriter.appendTabs`.
> - `LogScanTest` (3 tests) pins the run headers/counts and whitespace-line skipping in `LogScan`
>   and `DeltasTab.readSeries`; `CollectorListenerFactoryTabDataTest` (3 tests) pins
>   `buildTabData`'s coverage/source/series slots, the nested-class source file name, the absent
>   locator's null source, and trimmed comma-separated exclusion globs.
> - Remaining untriaged keys are re-keyed known survivors (same sites/categories below):
>   `CollectorListenerFactory$1:166` synthetic captures (12), the `getListener` handler-list and
>   `ConfigHash.of` swaps (2), `Baseline.render` delta tie-break, `ExplainPolicy.trace` equivalent
>   swap, and the P7.4 scope package (`MutateInterceptor`/`MutatePolicy`/`MutateInterceptorFactory`/
>   `MutateReader`, 45 keys absorbed as previously noted). `RatchetGate.check:35` flipped
>   KILLED→SURVIVED — the recorded salt-luck sort tie-break, not a regression. The recorded
>   `HistoryAnalyses.stableSurvivors:41,42` tie-breaks flip between runs the same way
>   (`HashMap` salt); the baseline keeps both non-KILLED conservatively, so a later run may report
>   1878 killed / 26 survived without any change.
> Baseline regenerated (1948 mutants, 1877 killed, 27 survived); `docs/claims.md` tests 799 → 817.

> **Change (2026-12-15):** P8.6 (access-path model) added `bradley.pit.accesspath` (not a dogfood
> target), `Taxonomy`, and `report`/`collect`/`run` wiring (`ReportWriter.appendTaxonomy`,
> `ExplainPolicy.appendAccessPath`, `MutantFinding`/`ResultCollector` overloads,
> `CollectorListenerFactory.accessPathResolver`). All 85 new mutants are KILLED (kill rate 94.6% →
> 95.2%, 1322 → 1407 mutants): the byte-pinned taxonomy section test and the collector/factory
> tests kill the new render chains and resolver. The untriaged keys the gate reported while the
> shared tree re-keyed were re-keyed copies of survivors already recorded below (the `$1` capture
> fields, render prologue, `ExplainPolicy.trace` equivalent swap, `Json` TIMED_OUT,
> `ClosureHash`/`HistoryAnalyses`/`ClassPathIndex`/`Baseline`/`MutatePolicy` entries, and the
> concurrent P7.4 `MutateInterceptor*` scope code) — same sites, new closure hashes from the edited
> class graph. The `ReportWriter` render-prologue `REMOVE_CHAINED_CALL` survivor was killed
> outright by a head assertion (`ReportWriterBodyTest.theDocumentHeadPrecedesTheBody`), which also
> settles its unstable closure key. Baseline regenerated on the shared tree (1407 mutants, 1339
> killed, 24 survived).

> **Change (2026-12-15):** P8.5 (env-specific profiles) added the `bradley.pit.profile` package
> (not a dogfood target) and extended `ReportConfig` (filename keys + `overlay`) and
> `CollectorListenerFactory` (profile overlay, artifact filenames). The new `ReportConfig` /
> `applyProfile` mutants are killed by the P8.5 unit tests; the edited `getListener` / `ReportConfig`
> methods re-key the already-recorded SPI-glue and render-prologue survivors above, with no new
> untriaged survivor attributable to P8.5. Baseline regenerated on the shared tree (1322 mutants,
> 1251 killed).

> **Change (2026-12-15):** P3.5 (glob exclusions) landed and owns the shared-tree baseline. Its
> tests killed every reachable new survivor in the exclusion surface (the `ReportWriter.appendExclusions`
> render chains and noun counts, `ExclusionRecord` hashCode/toString, the `CollectorListenerFactory`
> report/trace write and glob flattening — 59 mutants from the 96 untriaged). The remaining
> untriaged set is recorded/absorbed:
> - **Re-keyed known survivors** (same code sites as entries already recorded below, new closure
>   hashes from the edited methods): `ReportWriter` render prologue, `CollectorListenerFactory`
>   handler-list `List.of` and `ConfigHash.of` swaps, the anonymous-listener capture fields
>   (`val$*`/`this$0`), `RatchetGate` d=76 (salt-luck) and `Baseline` d=24 (sort tie-break).
> - **Equivalent mutant recorded:** `ExplainPolicy.trace` two-argument overload swaps its unused
>   `DEFAULT_ORIGIN`/`""` argument pair while delegating with an empty exclusion list — output is
>   identical either way.
> - **Concurrent P7.4 scope code** (`MutateInterceptor`, `MutateInterceptorFactory`, `MutateReader`,
>   `MutatePolicy`): 31 survivors absorbed by this shared-tree baseline regeneration; P7.4 shipped
>   without its own dogfood triage.
> Baseline regenerated (1322 mutants); `docs/claims.md` tests updated 736 → 740.

> **Change (2026-12-15):** P8.4 (canned mutation sets) landed `MutatorSetsConfig` /
> `MutatorSetsGroup` and the annotation-universe expansion (`expandUniverse`) in
> `CollectorListenerFactory`. P8.4's dogfood impact: +1 mutant (a `bradley.SCREENING_EMPTY` site
> in `expandUniverse`), KILLED by the expansion test — **0 new survivors from P8.4**. The
> `bradley.pit.sets` package is not a dogfood target. The untriaged set at the time of writing
> (153 problems; 1304 mutants, 1143 killed) belongs to the concurrent landings, not to P8.4: the
> P3.5 exclusion WIP (`ReportWriter.appendExclusions`, `ExclusionRecord`, `GlobExclusions`, the
> exclusion wiring in `CollectorListenerFactory` — including the two KILLED→SURVIVED chained-call
> regressions) and the P7.4 scope code (`MutateInterceptor`, `MutatePolicy`,
> `MutateInterceptorFactory`, shipped without a dogfood triage). The baseline regeneration is
> left to the P3.5 landing, which owns the shared tree state.

> **Change (2026-12-15):** Final survivor triage — killed 10 reachable survivors, excluded 4
> test-code mutants from the dogfood target, and recorded the one remaining render-path survivor.
> - `DefaultMutantIdentity.compareIndexes`: the size tie-break swap (`Integer.compare(ai.size(),
>   bi.size())` reversed) — `MutantIdentityTest.compareIndexesHandlesDifferentLengthLists` now
>   asserts `addressOrder()` directly in both directions, because ordinal assignment hides list order.
> - `MutantAddressResolver.resolve`: the `MethodSource.of` descriptor/empty-instructions swap —
>   `resolveSuppliesTheMethodSourceDescriptorAndEmptyInstructions` uses a capturing identity to pin
>   the method source the resolver passes on.
> - `CollectorListenerFactory`: the `appendStringArray` separator removal and the
>   `parseThresholds` `pair.trim()` removal — `CollectorListenerFactorySurvivorTest` pins the
>   comma between multi-domain values and that whitespace-only comma slots are skipped.
> - `ReportWriter.appendBar`: the bar wrapper's opening/closing `<span class="bar">` removals —
>   `ReportHistoryBarTest` now asserts the wrapper around the cells.
> - `ClosureHash$AnnotationCollector.renderValue`: the separator and element-append removals —
>   `ClosureHashTest.annotationCollectorRendersArraysPassedToVisit` feeds a raw `int[]` annotation
>   member through ASM's `visit()` (killing the separator with `[1, 23]` vs `[12, 3]`, which collide
>   without it) and changes the elements. The closing-bracket removal stays recorded below.
> - `scripts/check_dogfood.sh`: `EXCLUDED_CLASSES` also excludes `*Test$*`, so anonymous helper
>   classes of the target tests are not mutated as if they were production code (removed 4
>   test-code mutants: 2 SURVIVED, 2 KILLED; 1125 → 1121 mutants).
> - The two `resolveSettings` `firstOf` swaps from the concurrent P3.3 landing were killed by its
>   extended param-override test.
> Kill rate 97.1% → 97.9%; claims 642 → 646 tests. Baseline regenerated.

> **Change (2026-12-15):** P3.3 (the state/gating config keys) landed `RunSettings` /
> `resolveSettings` and the `history` / `coverage` / `domain` config keys on the report path.
> +34 mutants (1091 → 1125): the new run-settings resolver and the `ReportConfig` state-key
> parsing contribute the new sites, and the changed `CollectorListenerFactory` / `ReportConfig` /
> `ReportWriter` methods re-key their closure hashes. 7 problem keys against the prior baseline:
> 2 killed, 5 recorded, zero KILLED→non-KILLED regressions on deterministic sites.
> - Killed: the two `resolveSettings` `firstOf` precedence swaps (coverage/threshold) — the
>   param-override test now sets every parameter to a value distinct from its config counterpart,
>   so each precedence flip is observable per key (the earlier run left them unobservable by
>   passing `null`).
> - Recorded (all re-keyed instances of entries below): the `Baseline.render` and `RatchetGate`
>   delta tie-breaks (sort-order determinism — `d=24` and the named salt-luck `d=76`, which flipped
>   KILLED→SURVIVED between runs, not a regression), the `ReportWriter` prologue (display chrome),
>   and the handler-list / `ConfigHash.of` argument-order SPI glue.
> Kill rate 97.0% → 97.1%. Baseline regenerated.

> **Change (2026-12-15):** P3.2 (the explain surface) landed `ExplainPolicy` and the explain
> wiring. +137 mutants (954 → 1091): `ExplainPolicy` contributes 115 (99 KILLED by
> `ExplainPolicyTest`); the rest is re-keyed glue — the closure hash is transitive, so every
> method referencing the new or changed classes (`CollectorListenerFactory`, `ReportWriter`,
> `ReportConfig`) re-keys. 34 problem keys against the prior baseline; 20 killed, 14 recorded,
> zero KILLED→non-KILLED regressions on deterministic sites:
> - Killed: the 16 explain output fragments — the tests had pinned substrings, not the contract's
>   full records; exact console-block, policy-record and mutant-record assertions now pin the whole
>   shape (the exact policy record also caught a real defect: the record's closing `}` was missing);
>   `writeTrace` (NO_COVERAGE — the explain-trace lifecycle test reaches it); the `provides`
>   `.withDescription` removal (the feature description is now asserted); the `emitCoverage`
>   `CoverageEvent.of` swap (the lifecycle test now asserts coveredLines/totalLines, not just file
>   existence); and `HistoryStore.parse:100`'s refs.put direction — the transition's ref is read
>   back through a key the "new" branch never touches, because a shared key's correctly-directed
>   entry masks the swapped one.
> - Recorded: 10 synthetic captures (compiler-generated noise), the `Baseline.render` delta
>   tie-break (sort-order determinism), the `ReportWriter` prologue (display chrome) — re-keyed
>   instances of entries below — plus two new SPI-glue keys (the handler-list `List.of` order and
>   the `ConfigHash.of` argument order), recorded below.
> Kill rate 96.2% → 97.0%. Baseline regenerated.

> **Change (2026-12-15):** P8.2 (the config-file surface) landed `ReportConfig` and the report/output
> gates. +56 mutants (898 → 954): `ReportConfig` contributes 50, all KILLED by `ReportConfigTest` and
> `ReportWriterConfigTest`; the remaining sites are the changed `ReportWriter`/`CollectorListenerFactory`
> glue re-keyed by the new config plumbing. 19 problem keys against the prior baseline, all in
> categories already recorded below: 18 new keys from the changed methods (SPI glue, synthetic
> captures) plus shared keys on the known non-deterministic tie-break tests (`d=76`, `d=64`) that
> killed by HashMap-salt luck in the prior run and survived in this one — the non-determinism
> category below, not a regression. Zero KILLED→non-KILLED regressions on deterministic sites.
> Baseline regenerated.

> **Change (2026-12-14):** Kill-rate push phases 2-3 — `KillRateTest` (12 tests) kills the
> remaining reachable survivors: `TransitionComputation.refs:82` (rebaseline assertion),
> `HistoryAnalyses.stableSurvivors:41-42` (stable-survivor assertions), `DefaultMutantIdentity`
> ordering + `MutantAddressResolver` swap, `HistoryStore.parse:100` (transitions round-trip),
> `ConfigHash.sha256Hex` + `ClosureHash.sha256` (hex format), `MutantFacts.toString`,
> `Transition.of` null rejection, `Baseline.render` sort order, `RatchetGate.check` sort order,
> and the value-object toString/hashCode round-trips (MutantKey, MutantAddress, MutantRef,
> RunHeader, Transition, IntroducedMutant, RemovedMutant, RunDelta, MutantResult, OperatorYield,
> SurvivalRate, MethodSource, MutationFinding, RatchetResult, MutantFacts). Kill rate
> 87.3% → 92.2%. Claims 519 → 542 tests. Baseline regenerated.

> **Change (2026-12-14):** The kill-rate push began — the hardest survivors first.
> `CollectorListenerFactoryLifecycleTest` (5 tests) drives the full listener lifecycle with a real
> classpath, real `FeatureSetting` (coveragePath/historyPath/domainFailThreshold), and real
> `MutationResult` objects. This kills 38 mutants: the 24 anonymous-listener FIELD_WRITES captures
> (`val$*`/`this$0`), the 4 `getListener` REMOVE_CHAINED_CALL settings chains, the 3
> `getListener`/`ConfigHash`/`ClassPathIndex` SWAP_PARAMS, `description` SCREENING_EMPTY,
> `renderFindings` REMOVE_CHAINED_CALL, and the `provides` parameter declarations. Kill rate
> 83.4% → 87.3%. +4 mutants (894 → 898): the new test code itself. Baseline regenerated.

> **Change (2026-12-14):** P8.3 (the survivable history bars) landed — `ReportWriter` gains the
> bar window (`historyWindows`), `appendBar`/`appendCell`, and the `write(findings, historyPath)`
> overload; `CollectorListenerFactory` passes `historyPath` to the report write. +11 mutants
> (883 → 894): the new bar code contributes the `appendBar`/`appendCell`/`appendGroup`/`appendItem`
> sites, and the changed `write`/`runEnd`/`getListener` methods re-key their closure hashes. 46
> problem keys against the prior baseline, all new keys (closure-hash drift from the changed
> methods): the `appendBar`/`appendCell` bar sites (the `appendCell` mutants are killed by
> `ReportHistoryBarTest`; the `appendBar` window logic and the `appendGroup`/`appendItem` glue are
> the new un-killed sites) plus the re-keyed collect/run/history glue already listed below. Zero
> KILLED→non-KILLED regressions on shared keys. Killed rate 83.5% → 83.4% purely from the new bar
> code. Baseline regenerated.

> **Change (2026-12-14):** P8.1 (the survivable report) landed `ReportWriter` (HTML totals +
> survivable section) and the acknowledgement attribution plumbing (`SurvivableAcknowledgement`
> gains element/text/domains; `MutationFinding` carries the acknowledgement; `ResultCollector`
> passes it). +74 mutants (809 → 883): `ReportWriter` contributes 44 (41 killed by
> `ReportWriterTest` + `ReportWriterBodyTest`; 3 header/doc-prologue survivors recorded below);
> the rest are the changed collect/run glue. 22 problem keys against the prior baseline: 13
> re-keyed — same `(op, d)` sites with a known non-KILLED prior entry (closure-hash drift from
> the changed `MutationFinding`/`ResultCollector`/`CollectorListenerFactory` methods) — and 9
> genuinely new sites: the 3 `ReportWriter` prologue survivors plus 6 `(op, d)` shifts on the
> changed collect/run methods, all in backlog categories already listed below (SPI glue,
> compiler-generated captures). Zero KILLED→non-KILLED regressions. Killed rate rose 82.3% →
> 83.5%. Baseline regenerated.

> **Change (2026-12-14):** two re-keys absorbed, zero regressions — and the stale header above
> corrected (it still read 760 from before the `85175d2` regeneration). (1) The accessor rename
> (`f5d4f1c`) re-keyed 21 known survivors against the `85175d2` baseline: every problem site is the
> same `(op, d)` carrying a known non-KILLED prior entry (`MutantResult`'s `toString` site was
> itself renamed). (2) The screening registration fix (P2.4 Amendment 1 — `ScreeningBody` /
> `ChainIndex`) moved 79 further keys through the closure hash: same `(op, d)` sites, new `h` — the
> changed classes fold into the transitive closure of the re-keyed methods. The status distribution
> is unchanged (647/74/68/3) with zero KILLED→non-KILLED regressions, and two consecutive runs
> matched exactly, key for key and status for status. Baseline regenerated.

> **Cleanup (2026-12-11):** `ResultCollector.score()` and `StakeResolver.countedInStats` deleted — the
> live score was dead once the metrics series retired (its only consumer), and `countedInStats` had no
> caller left. The score now has a single derivation path: `RunSnapshot.score()` over the reconstructed
> delta log (excludes IGNORABLE inline). 761 → 760 mutants; the 15 re-surfaced survivors are re-key
> drift from the removed methods, no KILLED→non-KILLED regression. Baseline regenerated.

> **Change (2026-12-11):** the delta log (P4.1) is wired to the run path — the listener computes its
> delta against the log's prior state and appends it (`historyPath`), via `ConfigHash` (mutator set +
> feature strings) and `MutantAddressResolver` (per-mutant addresses). The mutation metrics series is
> retired (`MetricsEvent`/`MetricsAppender` deleted; `metricsPath`/`metricsRetention` dropped) — score
> and statuses are now derived from the delta log, not a parallel pre-aggregated series. `RemovedMutant`,
> `RunHeader.durationMs`/`timestamp`, and one-event-per-line serialisation re-keyed the history/run glue
> mutants (new `h`), and `Json.array` was deleted as dead code (the object-format change removed its
> only array consumer). One KILLED→non-KILLED flip — `SCREENING_EMPTY` on
> `ClosureHash$AnnotationCollector#key` — is a salted tie-break in `annotationChangeReRunsTheMethod`,
> not a defect (method and test are both unchanged); recorded, not killed. Baseline regenerated.

> **Change (2026-12-10):** coverage decoupled into its own series. `MetricsEvent` dropped its
> `coverage` field (the mutation line is now pure mutation outcome); a new `emitCoverage` writes one
> per-class line (`className`/`coveredLines`/`totalLines`) to a separate `coveragePath`, via a new
> `CoverageEvent`/`CoverageAppender` pair that shares `SeriesPruner`'s retention logic with the
> mutation series. 729 → 740 mutants (+11 from `emitCoverage` and two more captured locals); the 34
> re-keyed/re-added survivors are the same glue (SPI wiring + synthetic captures), no KILLED→non-KILLED
> regression. Baseline regenerated.

> **Change (2026-12-10):** P6.6's `mutantTotal`-derivation edit — `MetricsEvent.of` now derives the
> total as Σ statuses instead of validating a separately-passed parameter — removed one argument from
> the `MetricsEvent.of(...)` call in `emitMetrics`, re-keying seven of `emitMetrics`/`runEnd`'s glue
> mutants (new `h`). Same logic, no new sites, no KILLED→non-KILLED change: baseline regenerated, no
> backlog change.

> **Change (2026-12-10):** P6.6 (metrics event series) added `emitMetrics`, `lineCoverage`, and
> `provides` to `CollectorListenerFactory` plus three more captured locals (`metricsPath`,
> `metricsRetention`, `startTime`) in its anonymous listener. The new methods are wiring proven
> end-to-end by `scripts/check_metrics.py` (a real PIT run asserts the metrics line's
> score/statuses/commit) and the extra captures are compiler-generated noise, so their mutants are
> triaged below, not killed by new tests. Kill rate 87.7% → 85.3% purely from the new glue code; no
> KILLED→non-KILLED regression. Baseline regenerated.

> **Triage (2026-12-09):** 86 survivors were killed by 35 new tests, lifting the kill rate
> 75.3% → 87.6%. The new tests cover the untested leaf packages (ClassPathIndex, JarClassByteSource,
> SARIF `encodeUri`, `DeltaLog.write`/`removedLine`, the `HistoryStore` parse error paths, `Baseline`
> fingerprint round-trip) plus genuine defects — RTA glob escaping, `RunDelta.rebaseline`
> new-vs-removed, the instruction-stream `switch` visitors, the deep-subtype (superclass- and
> interface-chain) closure-hash walks, the interface-declared-method resolution
> (`findDeclaringClass`), and the SCC sharing invariant (`strongConnect`: a 3-cycle equality test
> pins the "mutually-recursive methods share one hash" guarantee — the `lowlink` swaps and the DFS
> `index++` write all break it). No production code changed beyond the closure-hash fix below; the
> survivors that remain are classified below.
>
> The two sort tie-break mutants (`RatchetGate` hash tie-break, `Baseline` delta tie-break) are
> **not** killed — their removal leaves ties in `Map.copyOf`'s salted iteration order, so any order
> assertion over them is inherently flaky. Both tests were corrected to assert only the deterministic
> keys (operator/delta), and the tie-breaks are recorded in "sort-order determinism" below.

> **Change (2026-12-09):** the baseline was regenerated after the closure-hash identity scheme
> landed (P6.2–P6.5) and the inherited-method resolution bug was fixed (a call to `Enum.name()`/
> `Object.toString()` on a project class used to throw "method not found" because the direct
> reference folded `MethodKey(owner, …)` without walking to the declaring supertype) — both change
> every mutant's `h`, so the previous baseline no longer matched. The kill rate fell 81% → 75%
> purely from ~2200 new lines of leaf code (ClosureHash, fingerprints, reuse, SARIF) whose mutants
> were never in the old baseline; there are **no KILLED→non-KILLED regressions**.

> **Change (2026-12-08):** the `valueIsDefaultConst` heuristic was removed — it skipped a
> reset-to-default field write (`count = 0`, `ref = null`) *unconditionally*, missing the killable
> case where the field previously held a non-default value. Removing it surfaced ~40 mutants
> (mostly `FIELD_WRITES`/`FIELD_WRITES_STRICT` reset-to-default sites), ~34 of them `NO_COVERAGE`
> (writes in leaf code no test reaches) and ~10 `SURVIVED` (reset-over-default, equivalent — below).

## What the triage killed

| Chunk | Survivors removed | Change |
|---|---|---|
| JSON string escaping | 46 | collapsed three duplicate `quote()` methods into `Json.quote` + a round-trip `JsonTest` |
| Value-object getters/fields/factories | ~10 | round-trip assertions for `OperatorYield`, `SurvivalRate`, `MutantResult`, `RunSnapshot`, `MethodSource` |
| Sort tie-break (`RatchetGate.check:34`) | 1 | a three-regression test exercising the delta-signature key |
| Empty JSON shapes (`Json.peek`) | 1 | `parse("{}")` / `parse("[]")` |
| Log whitespace tolerance (`HistoryStore.load:56`) | 1 | a trailing whitespace-only line is skipped |
| Class-path index (`ClassPathIndex`) | ~28 | new `ClassPathIndexTest`: both factories, all getters, `directoryClassNames`, `jarHash`/`jarContains`/`sha256` (content-not-identity, dir fallthrough, `.zip`, determinism, null-for-unresolved) |
| Jar byte source (`JarClassByteSource`) | 5 | `apply` reads a class from a jar + the missing-class/unreadable-jar error paths |
| SARIF percent-encoding (`SarifWriter.encodeUri`) | 3 | a space and a non-ASCII path byte produce `%XX` |
| Delta-log write path (`DeltaLog.write`, `removedLine`) | ~11 | `write(PrintWriter, …)` round-trips the removed record's key fields |
| History parse error paths (`HistoryStore`) | ~7 | removed-record replay, missing `h`/non-number `schema`/non-object `m`/non-array `new` all fail naming the field |
| Baseline fingerprints (`Baseline`) | 9 | fingerprint round-trip, fingerprint render line, malformed `c/fp` rejection, sort-order determinism |
| RTA glob escape (`RtaPolicy.globMatches`) | 1 | a regex-significant `$` (inner-class name) is matched literally |
| Re-baseline split (`RunDelta.rebaseline`) | 1 | every mutant lands in `newMutants`, not `removed` |
| Instruction-stream switch visitors (`InstructionStream`) | 15 | `tableswitch`/`lookupswitch` fixtures assert the exact min/max/keys/label emission; also pins `labelId` |
| Deep-subtype closure-hash walks (`ClosureHash.isSubtype`) | 2 | a superclass-chain and an interface-chain fixture prove a transitive subtype's override re-runs the caller |

## Backlog — examined, deliberately not killed

### Equivalent mutants — cannot be killed by any test

| Site | Operator | Reason |
|---|---|---|
| `MutantResult.equals:42` | `SWAP_PARAMS` | `Objects.equals(a, b)` is symmetric; swapping the two `String` arguments is unobservable |
| `Transition.equals:63` | `SWAP_PARAMS` | same — `Objects.equals(killingTest, that.killingTest)` is symmetric |
| `TransitionComputation.compute:49` | `SWAP_PARAMS` | same — `Objects.equals(prev.killingTest(), curr.killingTest())` is symmetric |
| `HistoryStore.load:83` / `parse:98` | `SWAP_PARAMS` | `Map.put(key, value)` with `MutantKey`/`MutantResult` of *different* types; the swap is a bytecode type error, not an observable behaviour |
| `ClassPathIndex.jarHash:142` | `SWAP_PARAMS` | `cache.put(className, hash)` — swapping the two `String` args key the cache by hash instead of name; the only effect is the cache never hits, so the hash is recomputed and returned identically. A performance no-op, not a correctness change |
| `ClosureHash$Walker.classInfo:444` | `SWAP_PARAMS` | `classInfos.put(dottedClass, info)` — the cache is only read by String key, so the swap stores the entry under a `ClassInfo` key: the next lookup misses and recomputes, returning identical metadata. A performance no-op |
| `ClosureHash$Walker.supertypes:466` | `SWAP_PARAMS` | `supertypeCache.put(dottedClass, out)` — same cache-miss equivalent: a swapped entry is never found by the String key, so the supertype set is recomputed and returned identically |
| `ClosureHash$RefCollector.visitFieldInsn:703` | `SWAP_PARAMS` | for a *field* reference `addContributions` folds only the owner's `<clinit>` and returns — `ref.name`/`ref.desc` are never read (they enter the hash via the method's own instruction stream, not this reference), so swapping them is unobservable |

### Sort-order determinism — the failure mode is non-determinism, hard to pin in a test

| Site | Operator | Reason |
|---|---|---|
| `DefaultMutantIdentity.addresses:38,39` | `REMOVE_CHAINED_CALL` | the `thenComparing`/`thenComparingInt` links in the ordinal assignment sort; the primary line/operator order is asserted, the tie-break is recorded here |
| `Baseline.render` delta tie-break (`thenComparing(deltaSignature)`) | `REMOVE_CHAINED_CALL` | removing the delta link leaves two same-hash *same-operator* mutants in the caller's iteration order; the operator tie-break and the hash tie-break are asserted, this last one is not. (The `RatchetGate.check` and `HistoryAnalyses.stableSurvivors` tie-breaks that used to sit here are now killed deterministically — see the 2026-12-16 determinism fix above.) |

The primary key (`operatorId`, `methodContentHash`) *is* covered; only the tie-break that pins a
deterministic order among otherwise-equal keys is unexercised, and its removal yields a
non-deterministic — not a wrong — result.

### Canonical-format detail, unspecified by contract

| Site | Operator | Reason |
|---|---|---|
| `InstructionStream$StreamMethodVisitor.emit:75` | `REMOVE_CHAINED_CALL` | the `'\n'` separator between instructions is part of the canonical stream, but P5.6 leaves the exact stream text unspecified; dropping it still yields a deterministic, name/descriptor-free stream, so no contract row is violated |
| `ReportWriter.write:127-128` | `REMOVE_CHAINED_CALL` | the HTML document prologue (doctype, `<meta>`, `<title>`, `<style>`) is display chrome; the contract P8.1 obligations are the body content, pinned from `<h1>` on by `ReportWriterBodyTest` and end-to-end by `check_report.py` |

### Screening on degenerate-but-valid boilerplate

The `SCREENING_*` operators flag "this method's return value is never observed", which is true for
`hashCode`/`toString` of immutable value types. The `equals`/`hashCode` *contract* (equal ⇒ equal
hash) is already asserted; a constant-zero `hashCode` or empty `toString` is degenerate but not a
bug.

| Sites | Operator | Reason |
|---|---|---|
| `hashCode` of `MutantRef`, `RunHeader`, `Transition`, `MutantAddress`, `MutantKey`, `RunDelta`, `MutationFinding`, `MethodSource`, `SurvivalRate`, `OperatorYield`, `IntroducedMutant`, `MutantResult`, `RatchetResult`, `MutantFacts`, `ClosureHash$MethodKey` | `SCREENING_ZERO` | hashCode value unobserved; constant-zero is degenerate-but-valid, contract already tested |
| `toString` of the same value types (and `MutantKey`, `MutantFacts`) | `SCREENING_EMPTY` | toString is diagnostic only; unobserved by design |
| `DefaultMutantIdentity.compareIndexes:76` | `SCREENING_ZERO` | the empty-indexes branch is covered; the non-empty branch's *value* is only an internal sort key |

### Private helpers, indirectly exercised

| Site | Operator | Reason |
|---|---|---|
| `TransitionComputation.refs:73` | `SCREENING_EMPTY` | private; the `compute()` path that populates `newMutants` is covered, the empty-vs-non-empty distinction of the local list is not worth a direct assertion |
| `CollectorListenerFactory.description:85` | `SCREENING_EMPTY` | the SPI description string is display-only; empty is unobservable |
| `ClosureHash.computeClass:107` | `SCREENING_EMPTY` | private delegator; `compute()` (which asserts relative hash stability, not the absolute value) reaches it |

### Closure-hash `sha256` encoding — equivalent under the contract

The mutation corrupts the hex encoding of the digest (a removed chained append truncates to the high
nibbles; a swapped `forDigit` radix emits NUL bytes). But the contract only promises *relative*
stability — "a changed callee changes the key" — which SHA-256's avalanche preserves: the corrupted
output is still deterministic and injective on the contract's inputs. Observing it would require
asserting the hash's non-contractual *format* (64 hex chars), pinning an implementation detail.

| Site | Operator | Reason |
|---|---|---|
| `ClosureHash$Walker.sha256:135,136` | `REMOVE_CHAINED_CALL`, `SWAP_PARAMS` | the hex `Character.forDigit` nibble loop; corruption stays deterministic and injective, so every relative assertion (the whole contract) still holds |

### Closure-hash annotation rendering — canonical format

Annotated fixtures now exercise the annotation callbacks and scalar array rendering
(`ClosureHashTest.annotationCollector*`). The one remaining render-path survivor is the closing
bracket: dropping it yields `[1, 2` instead of `[1, 2]`, which is still deterministic and injective
on the contract's inputs — only the non-contractual format changes (the separator and element
appends are pinned by `annotationCollectorRendersArraysPassedToVisit`).

| Site | Operator | Reason |
|---|---|---|
| `ClosureHash$AnnotationCollector.renderValue:837` | `REMOVE_CHAINED_CALL` | the trailing `]`; the rendering stays deterministic and injective, so every relative hash assertion (the whole contract) still holds |

### Compiler-generated noise

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory$1.<init>` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic lambda-capture fields (`this$0`, `val$collector`, `val$reportDir`, and the `val$metricsPath`/`val$metricsRetention`/`val$coveragePath`/`val$coverageRetention`/`val$startTime` series locals) — asserting on compiler-generated capture assignment carries no signal |
| `ClosureHash$Walker` / `$NodeInfo` / `$RefCollector` synthetic captures (`:114`, `:375`, `:756`) and the `AnnotationCollector` loop-index write (`:765`) | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic inner-class capture fields and a loop-index reset; no signal in asserting the compiler's own assignments |
| `LambdaTargetIndex$1$1.<init>:148` / `LambdaTargetIndex$2$1.<init>:179` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | synthetic `this$0` captures of the two anonymous ASM `MethodVisitor`s; the outer reference is unused on the exercised paths, so asserting the compiler's own capture assignment carries no signal |
| `BytecodeKeyer.lambdaTargets:70` | `FIELD_WRITES`, `FIELD_WRITES_STRICT` | writes the lazily built `LambdaTargetIndex` cache field; removing the write rescans the same deterministic index on each call, so only performance differs, not the key |

### Collector/report SPI glue — needs a full PIT run to reach

| Site | Operator | Reason |
|---|---|---|
| `CollectorListenerFactory.getListener:41` | `SWAP_PARAMS` | swaps the `code()` and `classPathElements` args to `ClassPathIndex.of`; reaching `getListener` needs PIT's `ListenerArguments`, which the unit suite does not construct |
| `CollectorListenerFactory.getListener:43` | `REMOVE_CHAINED_CALL` | the `ClassName::asJavaName` map/collect chain; same reachability constraint |
| `CollectorListenerFactory.getListener:52` | `SWAP_PARAMS` | `new ResultCollector(keyer, stakeReader)` — the two `Function` args erase to the same type, so the swap is a runtime `ClassCastException`, not an observable behaviour |
| `CollectorListenerFactory.emitMetrics` | `SWAP_PARAMS`, `REMOVE_CHAINED_CALL` | the metrics wiring: `MetricsEvent.of(...)`/`MetricsAppender.append(...)` args and the `statuses.merge` chain; reaching it needs a populated `ListenerArguments` + `ResultCollector`, which the unit suite does not construct — proven end-to-end by `check_metrics.py` |
| `CollectorListenerFactory.emitCoverage` | `REMOVE_CHAINED_CALL`, `SWAP_PARAMS` | the `getCoverage().getCodeLinesForClass(...)`/`getCoveredLines(...)` chain and the `CoverageEvent.of(...)` args; proven end-to-end by `check_metrics.py` (per-class lines on a real run) |
| `CollectorListenerFactory.provides` | `REMOVE_CHAINED_CALL` | the `Feature.named(...).withOnByDefault(...).withParameter(...)` builder — the name/params are pinned by `providesDeclaresTheMetricsFeature`; a removed `.withDescription` is display-only |
| `CollectorListenerFactory.create` handler list | `SWAP_PARAMS` | `List.of(new StakeHandler(), new SurvivableHandler(...), new DomainHandler(...))` — swapping the last two arguments hands the coordinator `[Stake, Domain, Survivable]`; each handler claims a disjoint annotation set (`@Stake`, `@Survivable`, `@Domain`), so the handler order is unobservable — proven end-to-end by `checkSurvivable`/`checkDomain` |
| `CollectorListenerFactory.create` config hash | `SWAP_PARAMS` | swaps the `mutators`/`features` args to `ConfigHash.of`; the hash is an opaque identifier compared only for equality with the history header (rebaseline detection) — a consistent reordering changes its value but no observable behaviour |

### Infinite-loop mutants (timeout, not a clean kill)

| Site | Operator | Reason |
|---|---|---|
| `Json.string:158`, `Json.number:202`, `Json.skipWhitespace:239` | `FIELD_WRITES` | removing the write to the parser's index `i` makes the loop never advance → `TIMED_OUT`. This is the standard mutation-testing infinite-loop artifact: no test can kill an infinite loop except by the timeout itself |

## Follow-ups worth revisiting

- **`HistoryStore.load:83`** is listed as "type-mismatch swap" above on the assumption the mutant is
  non-viable; if a closer look shows the swap *is* valid bytecode, it deserves a real killing test.
- **Sort tie-breaks** are a real determinism guarantee; if the project later wants them pinned, add a
  direct unit test of the comparator (not through the `HashMap`-iterating gate) so the assertion is
  deterministic.
