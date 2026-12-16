# Claims register

Every load-bearing claim the project makes in its public docs, mapped to the evidence that proves it
and the way it is checked. A claim with no evidence is an assertion, not a claim — it does not ship.
Audit this file at each gate (G1–G4) and before any publish.

Two check kinds:

- **script** — `scripts/check_claims.py` verifies the countable claims against the repo and is run as
  `:checkClaims` in `verify`. When reality drifts from the declared value, the gate fails, forcing a
  deliberate (reviewed) update of the register and the doc that cites it.
- **manual** — audited by hand at the gate; the evidence column names where to look.

Last audited: 2026-12-16.

| ID | Claim | Evidence | Check |
|---|---|---|---|
| C-01 | Eleven operator families, 35 operators shipped and regression-locked by the corpus | `docs/operators.md` (generated) | `:checkOperatorTable` + script |
| C-02 | Identity, history, and incremental reuse — dependency-closure keys, coverage fingerprints, cross-JDK stability, statistical self-verification — are done | contracts `P3.x`–`P6.5`; `:checkReuse`, `:checkCrossJdk` | gate |
| C-03 | 847 unit tests | `src/test/java` | script |
| C-04 | 27 packages under `bradley.pit` | `src/main/java/bradley/pit` | script |
| C-05 | SPDX header on every source file under `src/` (corpus fixtures carry none — they are test inputs, not distributed source) | every `src/**/*.java` | script |
| C-06 | A suite of PIT plugins (operators, scoping, storage, reporting); no engine written or forked | git history; `docs/agent/DESIGN.md` §1, §10 | manual |
| C-07 | Clean-room derivation: public sources only, no vendor binaries or source inspected | `docs/agent/DESIGN.md` §1; git history | manual |
| C-08 | One flat single-module build | `settings.gradle` | manual |
| C-09 | Phase 6 complete | `docs/agent/PLAN.md` §5 | manual |
| C-10 | Every architectural and guard check registered on `verify` in `build.gradle` (23 tasks, plus `checkDogfood` on the pinned-PIT, JDK-25 leg only) | `build.gradle` `verify` task | manual |
| C-11 | Defects4J Math evaluation: 106/106 bugs, 56,727 mutants, 37,474 killed (66.1%; 76.5% of covered), viability 99.79% (11 JUnit 3 bugs re-scored with `suite.setName` stripped in scratch test sources) | `docs/results-math.json`; `docs/research/G4-evaluation.md` | manual |
| C-12 | G4 external evaluation viability 1.000 on jsoup.nodes, commons-lang3.math and jimfs | `docs/research/G4-evaluation.md` | manual |
| C-13 | Equivalent-mutant rate ≈15% on jsoup.nodes and ≥54% on commons-lang3.math before the commutative skip list | `docs/research/G4-evaluation.md` | manual |
| C-14 | The access-path model infers each mutated type's §5 typeRole, applies the applicability matrix with a recorded reason for every suppression/relocation, and derives the SURVIVED / UNFALSIFIABLE / INEFFECTIVE / DEAD taxonomy downstream | `docs/history/contracts/P8.6.md`; `:checkAccessPath` | script |

## Machine-checked values

`scripts/check_claims.py` reads this block and compares each value to reality. Update it here — and in
the docs that cite the number — when a claim legitimately changes.

```yaml
operators: 35
families: 11
tests: 847
packages: 27
```
