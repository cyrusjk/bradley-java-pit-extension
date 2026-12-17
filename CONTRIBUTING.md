# Contributing

Thanks for considering a contribution. Bradley is a small, gate-heavy project: every claim it
makes is backed by a command, and every guard is itself tested. The rules below are the short
version of [`docs/agent/PIPELINE.md`](docs/agent/PIPELINE.md) and [`docs/agent/PLAN.md`](docs/agent/PLAN.md).

To use Bradley rather than change it — what it is for, how to add and run it, and how to read the
report — start from the user documentation in [`docs/user/`](docs/user/README.md).

## Set up

- **Gradle JVM**: JDK 17 or newer (Gradle 9 requires it; CI uses Temurin 25).
- **Target JDK**: JDK 11+ for the code under mutation. The plugin's own bytecode targets Java 11
  (`options.release = 11`). To compile and run the unit tests on a JDK 11 toolchain:

  ```bash
  # put a JDK 11 where Gradle's toolchain detection can find it, e.g.
  export JAVA_HOME_11_X64=/path/to/jdk-11
  ./gradlew build -Pjdk=11
  ```

  (In CI, `actions/setup-java` exports `JAVA_HOME_<major>_X64`; `gradle.properties` reads them
  through `org.gradle.java.installations.fromEnv`.)
- **Python 3** for the scripts in `scripts/` (stdlib only).

## Build and test

```bash
./gradlew build verify              # compile, unit tests, static analysis, all guards
./gradlew test --rerun-tasks        # force execution rather than a cached result
./gradlew verify                    # only the architectural/guard checks
```

Compat matrix legs can be run locally:

```bash
./gradlew build verify -PpitestVersion=1.29.10   # older PIT; skips :checkDogfood (baseline is pinned)
./gradlew build verify -Pjdk=11                  # Java 11 toolchain leg
```

### Gates

`verify` wires 23 checks; each fails loudly on the condition in its name. The full table is in
[`README.md`](README.md#guards). The ones you will meet most often:

| Command | When it fires |
|---|---|
| `:checkSpec` | a `@Test` has no `spec:` citation naming its contract clause or external source |
| `:checkContracts` | a contract is malformed (missing section, untagged trap, row with no discriminator) |
| `:checkGates` | any guard fails to fire on a planted violation |
| `:checkCorpus` | a committed mutant baseline no longer matches what PIT produces |
| `:checkDogfood` | Bradley's own mutators gain a survivor not in `docs/dogfood-baseline.jsonl` |
| `:checkClaims` | a machine-checkable claim in `docs/claims.md` drifted, or a `src/**/*.java` file lacks its SPDX header |

Two rules about gates: **never weaken or skip a gate to get green** — fix the code or the
contract; and **never regenerate a baseline to hide an untriaged survivor** — triage it first
(`docs/dogfood-baseline.jsonl` is a record of accepted survivors, not a free pass).

### Contract process

Every work item is executed by [`docs/agent/PIPELINE.md`](docs/agent/PIPELINE.md). In short:

1. **Classify the item** — FULL (externally observable behaviour, contract required), INLINE
   (internal mechanism, single agent + review), MECHANICAL (fixture/script), or SPIKE (an answer,
   not code). The default is INLINE; promotion to FULL must be argued.
2. **Write the contract** `docs/history/contracts/<ID>.md` from
   [`docs/history/contracts/TEMPLATE.md`](docs/history/contracts/TEMPLATE.md): Specification, Surface (compiling
   skeleton + `javap`), Invariants, Obligations table, Failure behaviour, Non-goals, Acceptance.
   The contract states *what must be true*, never how, and names no implementation nouns.
3. **Approval** is batched per phase by the maintainer at the phase checkpoint (S2).
4. **Blind tests** (S3–S4): tests are written from the contract, each citing a clause, and must
   fail on an assertion (`check_red_first.sh`) before any body exists.
5. **Implement** (S5–S6): make the tests pass; `check_revert.sh` (stubbing the implementation
   must break each new test) and `check_mutation.sh` (each new test kills at least one mutant of
   PIT's own mutators) are the backstops against vacuous tests.
6. **Review** (S7): self-review in a fresh session plus an adversarial pass that is asked to
   break the change, not approve it. Findings go in `docs/history/reviews/<ID>.md`.
7. **Record** (S8): evidence block — the proving command and its real output, what was not
   verified, the doc delta, and the blast radius.

Architecture constraints are enforced, not advisory: nothing outside `bradley.pit.*` may reference
a PIT type; plugin code must not reference `org.objectweb.asm` (PIT relocates ASM to
`org.pitest.reloc.asm` — `:assertNoUnrelocatedAsm`); no non-portable JDK internals
(`forbiddenApisMain`).

### Docs are derived or audited

`docs/mutators.md` is generated (`./gradlew generateOperatorTable`); never edit it by hand.
`docs/claims.md` is the public-claims register: every countable claim in the docs is declared
there with its evidence and checked by `:checkClaims`. If a number changes, update the register
and the docs that cite it in the same change.

## Commits

The history uses a Conventional-Commits-style prefix: `type(scope): summary`.

- `type` ∈ `feat`, `fix`, `test`, `refactor`, `docs`, `chore`; `scope` is the package, doc or
  contract area (`feat(report): ...`, `fix(collect): ...`, `docs(contracts): ...`).
- Imperative, lowercase summary; explain *why* in the body when it is not obvious from the diff.
- One phase or one work item per change, revertable in isolation; the doc delta and evidence
  block belong in the same commit.
- Do not commit local absolute paths, personal email addresses, generated directories (`build/`,
  `.gradle/`, `.hermes/`, `.idea/`) or scratch files. Check `git status` before committing.

## Releases

Releases are cut from `main` by the maintainer: set `version` in `build.gradle` (semantic
versioning; pre-releases carry a suffix such as `0.1.0-beta.1`) and push a matching `v*` tag.
`.github/workflows/release.yml` then:

1. checks the tag equals `version`;
2. runs `./gradlew build verify -Pjdk=25`;
3. publishes the `maven-publish` publication — main jar, `-sources`, `-javadoc` and `-tests`
   jars plus the POM and Gradle module metadata, GPG-signed — to Maven Central through the
   Central Portal (nmcp);
4. creates the GitHub release with the jars attached.

The workflow expects four repository secrets (maintainer setup, once): `CENTRAL_PORTAL_USERNAME`
and `CENTRAL_PORTAL_PASSWORD` (a Central Portal user token), `GPG_SIGNING_KEY` (armored private
key) and `GPG_SIGNING_PASSWORD`, and the `io.github.cyrusjk` namespace verified on the Central
Portal. Locally, without the secrets, `./gradlew publishToMavenLocal` checks the publication and
`./gradlew nmcpPublishAggregationToCentralPortal` is the publish task.

## Licence and attribution

Contributions are accepted under the Apache License, Version 2.0. Every source file under
`src/` must carry the two-line SPDX header (`SPDX-License-Identifier: Apache-2.0` and
`Copyright <year> the Bradley authors.`); `:checkClaims` enforces it. Third-party attribution is
in [`NOTICE`](NOTICE) — if your change adds a dependency or derives from another work, update
`NOTICE` in the same commit.
