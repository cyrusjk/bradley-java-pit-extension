# Phase 9 — Open-source readiness audit

**Date:** 2026-12-15
**Scope:** what has to be true before this repository becomes a public, Apache-2.0 project.
**Verdict:** the repository is *ready to publish once the maintainer items in §8 are settled* — the
code and documentation checks below are complete and evidenced; the remaining items are decisions
(name/coordinates, git author identity, a flaky dogfood gate, and committing the current tree),
not missing documents.

| # | Card item | Status |
|---|---|---|
| 1 | Licence headers | Done — Apache-2.0, SPDX on all `src/**/*.java`; corpus fixtures deliberately excluded (reason below) |
| 2 | `NOTICE` | Done — `NOTICE` |
| 3 | README capability table, quick start, evaluation link | Done — `README.md`; claims register audited (`docs/claims.md`) |
| 4 | `CONTRIBUTING` | Done — `CONTRIBUTING.md` (gates, contract process → `docs/PIPELINE.md`, commit style) |
| 5 | CI matrix (PIT 1.29 / 1.30.x × JDK 11 / 25) | Done and verified locally; GitHub-hosted run not yet observed (§5) |
| 6 | Secret/path scan of git history | Done — clean of secrets and local paths; two history/working-tree findings recorded (§6) |
| 7 | Name / trademark | **Deferred** — belongs to the external naming doc; only a public-search sanity check done (§7) |
| 8 | Publish decision | **Not yet — maintainer sign-off required**; open items enumerated (§8) |

---

## 1. Licence

The project decision (`docs/PLAN.md` §3.1) is **Apache-2.0**, not AGPL; `LICENSE` is the standard
Apache License 2.0 text. Every Java source file under `src/` (155 main + 89 test = 244 files)
carries the two-line SPDX header:

```
SPDX-License-Identifier: Apache-2.0
Copyright 2026 the Bradley authors.
```

`:checkClaims` (`scripts/check_claims.py`) enforces the header on every `src/**/*.java` and fails
on any missing file.

**Corpus fixtures are deliberately unheadered** (65 `.java` files under `corpus/fixture-*`). They
are test inputs, not distributed source; their line numbers and bytecode are pinned in committed
mutant baselines (`expected.txt`), so adding header lines would shift the lines and force a corpus
regeneration for no licensing benefit. The claims register (C-05) now states this scope explicitly.

## 2. NOTICE

`NOTICE` attributes:

- **PIT** (`hcoles/pitest`, Apache-2.0) — the engine/SPI dependency; no PIT source is bundled.
- **`pitest/pitest-history`** (Apache-2.0) — the removed, orphaned history plugin Bradley's
  history/reuse design began from. The shipped `bradley.pit.history` / `bradley.pit.reuse` code was
  written against PIT's `History`/`HistoryFactory` SPI and Bradley's delta log; no source file
  from that project is copied, and the attribution is retained.
- Runtime and test-only dependencies with their licences (none redistributed).
- Design sources (published research + PIT's published SPI; `docs/DESIGN.md` §14).

## 3. README and claims

`README.md` now carries an honest capability table (Shipped / Partial / Planned, with evidence
links for each row), a quick start (build, test, local plugin use, dogfood), the guard list, and
links to the evaluation results:

- `docs/G4-evaluation.md` — jsoup, commons-lang3, jimfs (viability 1.000; equivalent-mutant rates)
  and the Defects4J `Math` sweep: 106/106 bugs, 56,727 mutants, 37,474 killed (66.1%; 76.5% of
  covered), viability 99.79% (11 JUnit 3 bugs re-scored 2026-12-16 with `suite.setName` stripped — see
  `docs/d4j-junit3-gap.md`).
- `docs/results-math.json` — per-bug data.

`docs/claims.md` was audited before publish: `Last audited` set to 2026-12-15; C-05 scoped to
`src/`; C-10 corrected (it claimed "eight guards" — there are 18 `verify` tasks plus conditional
`checkDogfood`); C-11–C-13 added for the D4J numbers, G4 viability and equivalent-mutant rates.

## 4. CONTRIBUTING

`CONTRIBUTING.md` covers: JDK setup (Gradle JVM 17+/25, Java 11 toolchain leg), the build/test
commands and compat-matrix flags, the gate table and the rules about not weakening or regenerating
baselines, the contract process (FULL/INLINE/MECHANICAL/SPIKE, `docs/contracts/TEMPLATE.md`,
S0–S8, approval at phase checkpoints, linking `docs/PIPELINE.md`), the structural constraints
(no PIT types outside `bradley.pit.*`, no unrelocated ASM, forbidden APIs), derived docs, the
commit style (`type(scope): summary` from the existing history), and licence/SPDX/NOTICE duties.

## 5. CI matrix

`.github/workflows/ci.yml` runs `./gradlew build verify` on a 2×2 matrix:
`pitest ∈ {1.30.2, 1.29.10}` × `jdk ∈ {25, 11}`.

Changes needed to make the matrix real (all in `build.gradle` / `gradle.properties` /
`scripts/`):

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

### Locally verified (isolated snapshot of the tree, 2026-12-15)

| PIT | JDK toolchain | Result |
|---|---|---|
| 1.30.2 | 25 | green except `:checkDogfood`, which flaked once on one survivor and passed on re-run (see below) |
| 1.30.2 | 11 | **green** (`./gradlew build verify -PpitestVersion=1.30.2 -Pjdk=11`) |
| 1.29.10 | 25 | **green** |
| 1.29.10 | 11 | **green** |

**Known flake (resolved 2026-12-16):** `:checkDogfood` was not fully deterministic — repeated
identical runs on the same tree could report one KILLED→SURVIVED regression
(`bradley.REMOVE_CHAINED_CALL d=76`, `RatchetGate.check`) depending on `HashMap`/`Map.copyOf`
salt luck. Root causes fixed in shared code: `Baseline`, `HistoryStore` snapshots and
`RunSnapshot` now preserve deterministic iteration order, and `ClosureHash` treats array
descriptors as JVM types so enum-switch methods no longer pick up the random unresolved
dependency nonce. Three consecutive identical runs produced the same 1969 keys/statuses and
gate verdict (1900 killed, 25 survived); see `docs/dogfood-backlog.md` for the triage.

**Not verified:** the workflow has not run on GitHub-hosted runners (no remote yet); the
`actions/setup-java` multi-version env-var behaviour and `gradle/actions/setup-gradle` caching are
as documented but untested here. The first CI run after pushing should confirm the `JAVA_HOME_*_X64`
discovery path.

## 6. Secret / path scan

Scanned all tracked files and the full git history (295 commits):

- No secrets: no AWS keys, tokens, private keys, or `password=`/`secret=`/`api_key=` assignments
  in any commit diff or tracked file. The only hit is a commented template in `build.gradle`
  (`// nvd.apiKey = '<set via env NVD_API_KEY or gradle.properties>'`).
- No local absolute paths (`/home/<user>`, `/Users/<user>`) in tracked files or in any commit.
- No personal names in tracked docs (only the placeholder author `bradley <bradley@example.invalid>`
  on 27 commits).

Findings for the maintainer:

1. **Author email in git history.** 268 of 295 commits are authored as
   `cyrusjk <17985665+cyrusjk@users.noreply.github.com>`. That personal email becomes public the moment the repository is
   pushed. `docs/PLAN.md` forbids touching the git history as part of normal work, so this is a
   maintainer decision: publish as-is, or rewrite author metadata before the first push
   (`git filter-repo --email-callback ...`), which changes every commit hash.
2. **Untracked `docs/handover-2026-12-15.md`** contained four `/home/<user>/...` paths (session
   scratch, not in any commit). Sanitised to `~/...` so it is safe if committed; consider whether
   session handovers belong in the public tree at all.
3. **Untracked stray file `10`** at the repository root — a NDJSON coverage log written by a test
   run with a relative `coveragePath`. It is not tracked and not ignored; delete it and/or add the
   default coverage file to `.gitignore` before committing anything from this working tree.

## 7. Name / trademark — deferred

`docs/PLAN.md` §3.2 and §5 place naming outside this repository (the naming document lives
elsewhere); the package/group id `bradley` and version `0.1.0-SNAPSHOT` are placeholders by design.

A public-web sanity check on 2026-12-15 found no mutation-testing product or PIT plugin named
"Bradley". That is **not** a trademark clearance: "Bradley" is a common surname and an existing
defence-vehicle brand in an unrelated class. A registrability/conflict search (USPTO, UKIPO, EUIPO;
Nice classes 9 and 42) is legal work and has not been done. Deferred to the maintainer and the
external naming decision.

## 8. Publish decision — open items for the maintainer

The repository is not ready to push yet. Open items, all maintainer-owned:

1. **Name, coordinates, domain** — final name, Maven Central group/artifact ids (currently
   `group = 'bradley'`, `archivesName = 'bradley'`, version `0.1.0-SNAPSHOT`), and repository URL
   in `README.md` (`git clone <repository-url>` placeholder).
2. **Git author identity** — §6 finding 1 (publish `17985665+cyrusjk@users.noreply.github.com` or rewrite history).
3. **Flaky dogfood gate** — **resolved 2026-12-16**: the `REMOVE_CHAINED_CALL d=76` flake is
   fixed (deterministic map iteration in `Baseline`/`HistoryStore`/`RunSnapshot`, array
   descriptors excluded from the `ClosureHash` nonce, reverse-ordered test input); three
   identical dogfood runs now pass the gate.
4. **Commit the working tree** — the tree currently carries a large amount of uncommitted work
   from other items (and is being edited concurrently); publication needs a clean committed state
   with `./gradlew build verify` green on the default (pinned) leg.
5. **Review of the docs added here** — `NOTICE`, `README.md`, `CONTRIBUTING.md`, this file, and the
   `docs/claims.md` edits.

When those are settled the publish action is: set the real coordinates/URL, push to the public
remote, enable the CI workflow, and tag the first release.
