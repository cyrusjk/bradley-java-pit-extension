# Phase 9 — Open-source readiness audit

**Date:** 2026-12-15, refreshed 2026-12-16 against `main` at `670a8cd` (365 commits).
**Scope:** what has to be true before this repository becomes a public, Apache-2.0 project.
**Verdict:** the repository is *ready to publish the moment the maintainer items in §8 are settled* —
the code and documentation checks below were re-verified against current `main`; the working tree
is clean and committed and the dogfood gate is deterministic. The remaining items are decisions
(name/coordinates, git author identity and the local paths in two tracked docs, a docs review, and
cleaning up the untracked scratch at the working-tree root), not missing documents.

| # | Card item | Status |
|---|---|---|
| 1 | Licence headers | Done — Apache-2.0, SPDX on all 304 `src/**/*.java`; corpus fixtures deliberately excluded (reason below) |
| 2 | `NOTICE` | Done — `NOTICE` |
| 3 | README capability table, quick start, evaluation link | Done — `README.md`; claims register audited (`docs/claims.md`, last audited 2026-12-16) |
| 4 | `CONTRIBUTING` | Done — `CONTRIBUTING.md` (gates, contract process → `docs/agent/PIPELINE.md`, commit style) |
| 5 | CI matrix (PIT 1.29.10 / 1.30.2 × JDK 11 / 25) | Done and verified locally; the default leg (1.30.2 + JDK 25) re-verified on `670a8cd` 2026-12-16; GitHub-hosted run not yet observed (§5) |
| 6 | Secret/path scan of git history | Done — no secrets; findings recorded (§6): author email in history (open), absolute local paths in tracked docs and history (open), untracked `10` (open) |
| 7 | Name / trademark | **Deferred** — belongs to the external naming doc; only a public-search sanity check done (§7) |
| 8 | Publish decision | **Not yet — maintainer sign-off required**; open items enumerated (§8) |

---

## 1. Licence

The project decision (`docs/agent/PLAN.md` §3.1) is **Apache-2.0**, not AGPL; `LICENSE` is the standard
Apache License 2.0 text. Every Java source file under `src/` (187 main + 117 test = 304 files)
carries the two-line SPDX header:

```
SPDX-License-Identifier: Apache-2.0
Copyright 2026 the Bradley authors.
```

`:checkClaims` (`scripts/check_claims.py`) enforces the header on every `src/**/*.java` and fails
on any missing file (verified 2026-12-16: 304/304, gate passes).

**Corpus fixtures are deliberately unheadered** (84 `.java` files under `corpus/fixture-*`). They
are test inputs, not distributed source; their line numbers and bytecode are pinned in committed
mutant baselines (`expected.txt`), so adding header lines would shift the lines and force a corpus
regeneration for no licensing benefit. The claims register (C-05) states this scope explicitly.

## 2. NOTICE

`NOTICE` attributes (re-read 2026-12-16, unchanged):

- **PIT** (`hcoles/pitest`, Apache-2.0) — the engine/SPI dependency; no PIT source is bundled.
- **`pitest/pitest-history`** (Apache-2.0) — the removed, orphaned history plugin Bradley's
  history/reuse design began from. The shipped `bradley.pit.history` / `bradley.pit.reuse` code was
  written against PIT's `History`/`HistoryFactory` SPI and Bradley's delta log; no source file
  from that project is copied, and the attribution is retained.
- Runtime and test-only dependencies with their licences (none redistributed) — including the
  test-scoped Mutiny 1.10.0 pin from the CI matrix (§5).
- Design sources (published research + PIT's published SPI; `docs/agent/DESIGN.md` §14).

## 3. README and claims

`README.md` carries an honest capability table (Shipped / Partial / Planned, with evidence
links for each row), a quick start (build, test, local plugin use, dogfood), the guard list, and
links to the evaluation results:

- `docs/research/G4-evaluation.md` — jsoup, commons-lang3, jimfs (viability 1.000; equivalent-mutant rates)
  and the Defects4J `Math` sweep: 106/106 bugs, 56,727 mutants, 37,474 killed (66.1%; 76.5% of
  covered), viability 99.79% (11 JUnit 3 bugs re-scored 2026-12-16 with `suite.setName` stripped — see
  `docs/research/d4j-junit3-gap.md`). Since the audit: a 30-bug buggy-vs-fixed differential sample
  (Math-1..30, 18,731 mutants) added 2026-12-16; the fixed-revision aggregate is unchanged.
- `docs/results-math.json` — per-bug data, plus `buggy_revision_probe`.

`docs/claims.md` is current: `Last audited` 2026-12-16; 14 claims (C-01–C-14 — C-14, the access-path
model, was added after the 2026-12-15 audit); machine-checked values 35 operators / 11 families /
847 unit tests / 27 packages, `:checkClaims` passes; C-05 scoped to `src/`; C-10 now reads 23
`verify` tasks plus conditional `checkDogfood` (count corrected from 22 during this refresh);
C-11–C-13 carry the D4J, G4 viability and equivalent-mutant numbers.

## 4. CONTRIBUTING

`CONTRIBUTING.md` covers: JDK setup (Gradle JVM 17+/25, Java 11 toolchain leg), the build/test
commands and compat-matrix flags, the gate table and the rules about not weakening or regenerating
baselines, the contract process (FULL/INLINE/MECHANICAL/SPIKE, `docs/history/contracts/TEMPLATE.md`,
S0–S8, approval at phase checkpoints, linking `docs/agent/PIPELINE.md`), the structural constraints
(no PIT types outside `bradley.pit.*`, no unrelocated ASM, forbidden APIs), derived docs, the
commit style (`type(scope): summary` from the existing history), and licence/SPDX/NOTICE duties.
The gate count in its Gates section was corrected from 18 to 23 during this refresh.

## 5. CI matrix

`.github/workflows/ci.yml` runs `./gradlew build verify` on a 2×2 matrix:
`pitest ∈ {1.30.2, 1.29.10}` × `jdk ∈ {25, 11}`.

Changes already in `build.gradle` / `gradle.properties` / `scripts/` that make the matrix real
(re-verified on `670a8cd`):

- `-PpitestVersion=<v>` overrides the three PIT dependency coordinates; default stays pinned at
  1.30.2. PIT 1.29.10 compiles and passes the suite.
- `-Pjdk=<n>` selects a Java toolchain, because **Gradle 9.9.3 requires JVM 17+ to run** — a JDK 11
  job cannot run Gradle itself (verified: `Gradle requires JVM 17 or later to run`). The matrix
  therefore runs Gradle on 25 and compiles/tests under the requested toolchain; `gradle.properties`
  reads `JAVA_HOME_11_X64`, `JAVA_HOME_17_X64`, `JAVA_HOME_25_X64` (set by `actions/setup-java`)
  via `org.gradle.java.installations.fromEnv`.
- Error Prone 2.53 (and NullAway) is compiled for Java 21 and cannot load in an 11 compiler
  (`UnsupportedClassVersionError: ... class file version 65.0`), so it is disabled for toolchains
  below 21; static analysis runs on the JDK 25 leg.
- Test-scoped Mutiny 3.3.2 is Java 17 bytecode; the JDK 11 test compile failed on it. Pinned to
  1.10.0 (Java 8 bytecode, same `Multi`/`Uni` API the operator test uses) so unit tests compile and
  run on 11. Test-scoped only; the production classpath is unchanged.
- `:checkDogfood` is pinned to the committed baseline's exact toolchain pair (PIT 1.30.2 + JDK 25
  javac): an older PIT or a JDK 11 javac emits different mutant identities. The gate is attached
  to `verify` only on that leg, with a comment explaining why.
- `check_dogfood.sh` no longer starts a nested `./gradlew` when run from the `:checkDogfood` task
  (`BRADLEY_SKIP_GRADLE=1`), because the nested build's `preparePitestRuntime` rewrote
  `build/pitest-runtime` while sibling `verify` tasks ran PIT from it — the cause of intermittent
  `NoClassDefFoundError: bradley/pit/run/ClassPathIndex` failures under parallel execution.
- `scripts/check_crossjdk.py` discovers JDKs from `~/.jdks` **or** `JAVA_HOME_<major>_X64`, and only
  considers majors ≥ 17 (fixtures compile with `--release 17`; a JDK 11 in CI must not be picked).

### Locally verified

| PIT | JDK toolchain | Result |
|---|---|---|
| 1.30.2 | 25 | **green on current `main` (`670a8cd`), 2026-12-16**, 4m 03s — includes `:checkDogfood` (2,127 mutants, 2,050 killed, 33 survived, 41 no-coverage, 3 timed-out; 0 untriaged) and `:checkClaims` (847 tests) |
| 1.30.2 | 11 | **green** (`./gradlew build verify -PpitestVersion=1.30.2 -Pjdk=11`) — verified 2026-12-15 on an isolated snapshot; not re-run since the docs/data-only tranches |
| 1.29.10 | 25 | **green** — verified 2026-12-15 on an isolated snapshot; not re-run since |
| 1.29.10 | 11 | **green** — verified 2026-12-15 on an isolated snapshot; not re-run since |

**Known flake (resolved 2026-12-16):** `:checkDogfood` was not fully deterministic — repeated
identical runs on the same tree could report one KILLED→SURVIVED regression
(`bradley.REMOVE_CHAINED_CALL d=76`, `RatchetGate.check`) depending on `HashMap`/`Map.copyOf`
salt luck. Root causes fixed in shared code: `Baseline`, `HistoryStore` snapshots and
`RunSnapshot` now preserve deterministic iteration order, and `ClosureHash` treats array
descriptors as JVM types so enum-switch methods no longer pick up the random unresolved
dependency nonce. Three consecutive identical runs produced the same keys/statuses and gate
verdict, re-confirmed by key/status-identical runs after the C5 lambda amendments; the committed
`docs/dogfood-baseline.jsonl` on `670a8cd` has **2,127 rows — 2,050 KILLED (96.4%), 33 SURVIVED,
41 NO_COVERAGE, 3 TIMED_OUT** and the gate passes on current `main`. See `docs/history/dogfood-backlog.md`
for the triage.

**Not verified:** the workflow has not run on GitHub-hosted runners (no remote yet); the
`actions/setup-java` multi-version env-var behaviour and `gradle/actions/setup-gradle` caching are
as documented but untested here. The first CI run after pushing should confirm the `JAVA_HOME_*_X64`
discovery path.

## 6. Secret / path scan

Scanned all tracked files and the full git history (365 commits):

- No secrets: no AWS keys, tokens, private keys, or `password=`/`secret=`/`api_key=` assignments
  in any commit diff or tracked file. The only hit is a commented template in `build.gradle`
  (`// nvd.apiKey = '<set via env NVD_API_KEY or gradle.properties>'`).
- **Absolute local paths in tracked docs** — 3 occurrences in 2 files (finding 2); none elsewhere
  in tracked files or history.
- No personal names in tracked docs except this file's references to the author email (finding 1);
  the placeholder author `bradley <bradley@example.invalid>` is on 27 commits.

Findings for the maintainer:

1. **Author email in git history (still open).** 338 of 365 commits are authored as
   `cyrusjk <17985665+cyrusjk@users.noreply.github.com>`. That personal email becomes public the moment the repository is
   pushed. `docs/agent/PLAN.md` forbids touching the git history as part of normal work, so this is a
   maintainer decision: publish as-is, or rewrite author metadata before the first push
   (`git filter-repo --email-callback ...`), which changes every commit hash. This document itself
   quotes the address (§6 and §8) — sanitise it along with the decision.
2. **Absolute local paths in tracked docs and history (tree fixed, history open).**
   `docs/research/G4-evaluation.md` lines 291 and 471 and `docs/research/d4j-junit3-gap.md` lines 62, 168 and 180
   used to contain absolute home-directory paths (`git/mutation-tooling/...` under the user's home); they are now `~/...` in
   the working tree. The same strings remain in commits `4e38b4a`, `44009ca` and `36ef22c`, so
   they are only gone if the history is rewritten for finding 1 (or the maintainer accepts them).
   Not a secret, but they expose the author's local layout.
3. **`docs/handover-2026-12-15.md` (closed).** Was untracked with four absolute home-directory paths at
   the 2026-12-15 audit; now tracked (added in `a26f336`) and sanitised to `~/...`. No tracked
   handover contains absolute local paths. Whether session handovers belong in the public tree at
   all remains a maintainer call.
4. **Untracked stray file `10` (still open).** At the repository root of the shared working tree —
   a 122 KB NDJSON coverage log written by a test run with a relative `coveragePath`. Still not
   tracked and not in `.gitignore`; `.worktrees/` is likewise untracked at the root. Delete it
   and/or add the default coverage file name to `.gitignore` before committing anything from that
   tree.

## 7. Name / trademark — deferred

`docs/agent/PLAN.md` §3.2 and §5 place naming outside this repository (the naming document lives
elsewhere); the package/group id `bradley` and version `0.1.0-SNAPSHOT` are placeholders by design.

A public-web sanity check on 2026-12-15 found no mutation-testing product or PIT plugin named
"Bradley". That is **not** a trademark clearance: "Bradley" is a common surname and an existing
defence-vehicle brand in an unrelated class. A registrability/conflict search (USPTO, UKIPO, EUIPO;
Nice classes 9 and 42) is legal work and has not been done. Deferred to the maintainer and the
external naming decision.

## 8. Publish decision — open items for the maintainer

Open items, all maintainer-owned (state as of `main` `670a8cd`, 2026-12-16):

1. **Name, coordinates, domain** — **resolved 2026-12-17**: name Bradley (repo "Bradley Java PIT
   extension"), GAV `io.github.cyrusjk:bradley:0.1.0-SNAPSHOT` (`group = 'io.github.cyrusjk'`,
   `archivesName = 'bradley'`), repository URL `https://github.com/cyrusjk/bradley-java-pit-extension`.
   No domain; the GitHub account namespace is the Maven Central group.
2. **Git author identity and local-path hygiene** — open. §6 findings 1 and 2: publish the author
   email as-is or rewrite author metadata before the first push; the tracked local paths are
   sanitised in the working tree, the historical copies need the rewrite decision.
3. **Flaky dogfood gate** — **resolved 2026-12-16**: deterministic (deterministic map iteration in
   `Baseline`/`HistoryStore`/`RunSnapshot`, array descriptors out of the `ClosureHash` nonce,
   reverse-ordered test input); three identical runs pass, and the committed baseline on `670a8cd`
   is 2,127 mutants / 2,050 killed / 33 survived / 41 no-coverage / 3 timed-out with 0 untriaged.
4. **Commit the working tree** — **resolved 2026-12-16**: `main` at `670a8cd` is clean and
   committed (all four 2026-12-16 tranches merged; 365 commits); the large uncommitted state from
   the 2026-12-15 audit is gone. Only the untracked scratch `.worktrees/` and `10` remain at the
   shared working-tree root (finding 4) — delete/ignore them, never commit them.
5. **Review of the docs added here** — open. `NOTICE`, `README.md`, `CONTRIBUTING.md`, this file,
   the `docs/claims.md` edits, and the §6 finding-2 path sanitisation.
6. **Upstream JUnit 3 issue** — maintainer action, not a publish blocker: the
   `JUnitCustomRunnerTestUnitFinder.isJUnitThreeSuiteMethodNotForOwnClass` finding is `ready to
   file` in `docs/research/upstream-opportunities.md` (item 5); issue text, verified repro and filing
   checklist in `docs/research/upstream-junit3-suitemethod.md`. No issue or PR has been opened.

**Ready to publish the moment §8 items 1, 2 and 5 are settled** (and `10`/`.worktrees/` deleted or
ignored per §6 finding 4): the licence, NOTICE, README, CONTRIBUTING, CI matrix, secret scan and
dogfood determinism all check out on current `main`; items 3 and 4 are done and item 6 is
independent. The publish action is then: set the real coordinates/URL, push to the public remote,
enable the CI workflow, and tag the first release.
