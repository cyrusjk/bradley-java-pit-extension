# Research notes

Subject analysis, evaluation sweeps and upstream research. These are findings from
investigations, not current usage docs or gated data — they record what was measured or
verified at a point in time and may cite superseded numbers.

## Classification rule

- **research/** — subject analysis, evaluations, measurements, and upstream research written
  once and read for evidence: what a corpus/framework/PIT does, or what we measured about it.
- **docs/ (stays)** — current usage and reference docs (`DESIGN.md`, `PLAN.md`, `PIPELINE.md`,
  `reporting.md`, …), decision records paired with a decision (`decisions.md`), claims and
  gate inputs (see Data below).
- **Data stays in `docs/`** where tooling/scripts/gates expect it: `results-math.json`
  (`scripts/d4j_evaluate.py` output), `dogfood-baseline.jsonl` (`scripts/check_dogfood.sh`,
  `build.gradle` `checkDogfood`), `dogfood-backlog.md` (dogfood gate triage, cited by
  `reporting.md`).

## Index

| Note | What it covers |
|---|---|
| [`G4-evaluation.md`](G4-evaluation.md) | G4 accuracy evaluation on real code: viability/precision on jsoup, commons-lang3, jimfs, and the Defects4J Math sweep (106 bugs) |
| [`mutator-vetting.md`](mutator-vetting.md) | Pre-registered plan and completed results (2026-12-18) to vet all 35 mutators on a 14-project, 462.672 kSLOC Java corpus: metrics/gates, survivor classification, PIT baseline, verdicts, strict/variant comparison, conditions guide and declared gaps |
| [`vetting-scorecard.md`](vetting-scorecard.md) | Generated vetting scorecard: per-scope and pooled mutator tables, classification, sampling and verdicts (from `vetting-results.json`) |
| [`vetting-corpus.md`](vetting-corpus.md) | Vetting corpus registry and acquisition record: pins, JDKs, build/test recipes, scopes, kSLOC, construct census, exclusions |
| [`vetting-findings.md`](vetting-findings.md) | Consolidated register of shortcomings and feature opportunities found during the mutator vetting work (Bradley, PIT, harness, rubric) |
| [`d4j-junit3-gap.md`](d4j-junit3-gap.md) | Defects4J Math JUnit 3 coverage gap — PIT 1.30.2 `suite.setName` discovery defect, re-score, and upstream-fix re-verification procedure |
| [`execution-economy.md`](execution-economy.md) | Phase 7 measurement: where Bradley's wall-clock goes; C9 accelerated-runner verdict and quiet-machine re-measures |
| [`reactive-frameworks.md`](reactive-frameworks.md) | Bytecode-grounded reactive framework coverage survey (Reactor, RxJava, Akka Streams, Mutiny, Kotlin Flow) |
| [`upstream-opportunities.md`](upstream-opportunities.md) | Upstream PIT contribution tracker: gaps Bradley closes and their status |
| [`upstream-history-spi.md`](upstream-history-spi.md) | Upstream PIT research: use cases for an expanded `History` SPI |
| [`upstream-junit3-suitemethod.md`](upstream-junit3-suitemethod.md) | Upstream PIT issue/PR draft: JUnit 3 `SuiteMethod` with renamed `suite()` skipped by discovery |
| [`pit-version-followups.md`](pit-version-followups.md) | PIT compatibility follow-ups: minimum supported PIT (1.25.2), verifications against the pinned 1.30.2, aspects to consider for 1.31.0 |
| [`dependency-mutator-survey.md`](dependency-mutator-survey.md) | Dependency-specific mutator candidates (Spring, Apache platforms, reactive libraries), grounded in the vetting findings and ArcMutate's surface |
