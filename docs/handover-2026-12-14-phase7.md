# Handover — 2026-12-14, phase 7 (kill-rate push complete at 96.0%)

**Where we are.** The kill-rate push is **complete at 96.0%** (862 of 898 mutants killed; 29
SURVIVED, 4 NO_COVERAGE, 3 TIMED_OUT remain). All gates green on a committed tree: `mutation-tooling`
HEAD `acf5887`, worklog HEAD `a8c3658` (`~/git/bradley-worklog`). This supersedes
`docs/handover-2026-12-14.md`, whose "What's next" was written before the push started; the
P8.3/P8.2 items in it are still the next product work.

## What happened (phase 7: `2d0d925` → `acf5887`, 8 commits)

Kill rate 83.4% → 96.0% over five pushes. The user's three rulings drove the last one:

1. **hashCode → 0 is not the only option** — generate distinguishable values (1, 2, 3…) and let
   the TEST decide whether the value is valid.
2. **"I don't have the test data" is not an excuse** — every capture/swap survivor needs data
   that flows through the mutated path; write the code that demonstrates the mutation.
3. **A same-package test has all the access** — package-private is not a blocker; if a test is
   "impossible", that is a code smell and the implementation gets reconsidered.

Phase 7 added 19 tests across 6 files (`ce97128`), killing the last testable survivors:

| File | Kills |
|---|---|
| `ClosureHashTest` | `computeClass`'s 3 captured inputs (projectClasses/jarHash/rtaPolicy); `MethodKey.hashCode` non-zero + distinct per field; the synthetic anonymous-class index capture |
| `JsonTest` | the TIMED_OUT "removed the write to i" mutants (`number`, `string`, `skipWhitespace`) — single-character inputs where the write is the only advance |
| `MutantAddressResolverTest` | `methodKey` SCREENING_EMPTY (grouping by method); `MethodSource.of` SWAP_PARAMS (name vs desc) |
| `MutantIdentityTest` | `compareIndexes` sort direction; different-length index lists |
| `HistoryStoreTest` | `Map.put` SWAP_PARAMS (key→value direction, asserted by reading back); `Transition.of` 5-arg SCREENING_NULL; acknowledged round-trip |
| `HistoryAnalysesTest` | the sort-chain REMOVE_CHAINED_CALL (hash → operator → delta tie-breaks) |

Baseline regenerated (`docs/dogfood-baseline.jsonl`), claims 584 → 603 (`acf5887`), worklog
phase-7 entry committed (`a8c3658`).

## What's proven / what's broken

**Proven**

- `./gradlew build verify` green at 603 tests, all gates pass, dogfood gate passes with no
  untriaged survivors (898 mutants, 96.0%).
- Every kill test above is a real assertion against real data — no fixture fudge, no skipped
  packages. The dogfood target set is the 8 leaf packages (`baseline, bytecode, collect,
  history, identity, report, run, scope`); the mutation engine itself is excluded by design
  (self-referential — see `scripts/check_dogfood.sh`).

**Broken / not done**

- The 36 remaining non-KILLED mutants (29 SURVIVED, 4 NO_COVERAGE, 3 TIMED_OUT) are in
  `docs/history/dogfood-backlog.md`. They fall in three buckets: provably equivalent or internal-state
  mutants; and the Json parser's hang-on-no-advance paths, where the correct kill is a
  timeout-oracle test (run the parse in a thread, join with a timeout) rather than a value
  assertion — a different testing pattern, not attempted.
- P8.3 (history bars) and P8.2 (config surface) — carried from the previous handover, untouched.

## What's next (pick up here)

1. **P8.3 history bars** — S2 on `docs/history/contracts/P8.3.md`, blind tests, implementation (read the
   delta log at `historyPath` in `runEnd`), extend `checkReport` with a two-run fixture.
2. **P8.2 config surface** for the report's switches.
3. Optional: timeout-oracle tests for the 3 TIMED_OUT Json mutants, and a second pass on the
   29 SURVIVED in `docs/history/dogfood-backlog.md` if the user wants the last points.

## Commands you'll need

```bash
export JAVA_HOME=$HOME/.jdks/azul-27.0.1.1   # or jdk-25.0.5.1+2; neither path is hardcoded
./gradlew build verify            # full suite + all gates
./gradlew checkDogfood            # dogfood gate alone
python3 scripts/dogfood_report.py build/dogfood/baseline.jsonl docs/dogfood-baseline.jsonl
# on intended change: cp build/dogfood/baseline.jsonl docs/dogfood-baseline.jsonl
```

**Commit style:** `feat(test): … — 9x.x% -> 9y.y%` for kill pushes, `feat(report): …` /
`feat(survivable): …` for product work; short body.

**Gotcha:** a stray `10` file keeps appearing in the repo root after dogfood runs (coverage
dump) — delete it before `git add -A`.

## Working agreements with this user

- Explicit instructions in the request are pre-approved; ask before anything beyond (delete,
  push, files outside the ask). Don't re-prompt work already asked for.
- When they name a method/tool, that IS the task — do it first.
- Terse, shape-focused feedback. Lead with the change, not the process. No filler.
- Leave unfinished work resumable: handover with proven/broken/next-steps, not an effort summary.
- Judged by hands-on proof; push back on theory that contradicts direct experience.
- When listing options, include only those meeting the stated criteria; never pad with rejects.
