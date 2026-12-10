# Claims register

Every load-bearing claim the project makes in its public docs, mapped to the evidence that proves it
and the way it is checked. A claim with no evidence is an assertion, not a claim — it does not ship.
Audit this file at each gate (G1–G4) and before any publish.

Two check kinds:

- **script** — `scripts/check_claims.py` verifies the countable claims against the repo and is run as
  `:checkClaims` in `verify`. When reality drifts from the declared value, the gate fails, forcing a
  deliberate (reviewed) update of the register and the doc that cites it.
- **manual** — audited by hand at the gate; the evidence column names where to look.

Last audited: 2026-12-10.

| ID | Claim | Evidence | Check |
|---|---|---|---|
| C-01 | Eleven operator families, 35 operators shipped and regression-locked by the corpus | `docs/operators.md` (generated) | `:checkOperatorTable` + script |
| C-02 | Identity, history, and incremental reuse — dependency-closure keys, coverage fingerprints, cross-JDK stability, statistical self-verification — are done | contracts `P3.x`–`P6.5`; `:checkReuse`, `:checkCrossJdk` | gate |
| C-03 | 416 unit tests | `src/test/java` | script |
| C-04 | 20 packages under `bradley.pit` | `src/main/java/bradley/pit` | script |
| C-05 | SPDX header on every source file | every `src/**/*.java` | script |
| C-06 | A suite of PIT plugins (operators, scoping, storage, reporting); no engine written or forked | git history; `DESIGN.md` §1, §10 | manual |
| C-07 | Clean-room derivation: public sources only, no vendor binaries or source inspected | `DESIGN.md` §1; git history | manual |
| C-08 | One flat single-module build | `settings.gradle` | manual |
| C-09 | Phase 6 in progress | `PLAN.md` §5 | manual |
| C-10 | Eight guards wired into `verify` | `build.gradle` `verify` task | manual |

## Machine-checked values

`scripts/check_claims.py` reads this block and compares each value to reality. Update it here — and in
the docs that cite the number — when a claim legitimately changes.

```yaml
operators: 35
families: 11
tests: 416
packages: 20
```
