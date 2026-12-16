# Mutator vetting corpus registry

Record of the wave-1 subjects acquired for `mutator-vetting.md`, one entry per project/scope.
The machine-readable registry is `scripts/vet-corpus.json` (validated by
`scripts/vet_run.py --validate`); this note carries the acquisition detail, scope rationale,
census and verification evidence. No local absolute paths are recorded.

All clones, build outputs and classpath files live under `$BRADLEY_VET_HOME`
(`~/.cache/bradley-vet` by default), outside the repository:

- `src/<project>` — shallow checkout at the pinned tag
- `<project>/classes`, `<project>/test-classes`, `<project>/cp.txt` — compiled main/test
  classes and the resolved test-scope classpath

Test verification: each scoped test command was run twice in a row and passed both times
(`BUILD SUCCESS`, zero failures/errors). Resolved test-classpath Maven coordinates are recorded
in each registry entry (`coordinates`).

## Summary

| Project | Scope | Pin (resolved commit) | JDK | kSLOC | main sources (target classes) | tests run | Excluded test classes |
|---|---|---|---|---|---|---|---|
| `commons-math3` | `numeric-core` | `MATH_3_6_1` (`16abfe5de688cc52fb0396e0609cb33044b15653`) | Temurin 11.0.33.1+1 | 38.405 | 215 (208) | 1291 (7 skipped) | none |
| `commons-configuration` | `core-config` | `rel/commons-configuration-2.15.1` (`51f8140ab63e2904c6a5c46fecf841fd5e34c492`) | Temurin 25.0.5.1+2 | 35.279 | 129 (129) | 1930 (1 skipped) | none |
| `jts` | `core-geometry` | `1.20.0` (`6e95fe82feb986a7aa657f4ffa406d8c290af509`) | Temurin 25.0.5.1+2 | 57.852 | 313 (289) | 1013 | 2 stress tests |

`kSLOC` is physical lines of the scoped main Java sources (`wc -l`); "main sources" is the
number of `.java` files whose packages fall in scope, "target classes" the top-level compiled
classes matched by the registry `targets` globs; "tests run" is the surefire test-method count
from the two green verification runs.

## `commons-math3` — `numeric-core`

- Repo: `https://github.com/apache/commons-math.git`
- Pin: `MATH_3_6_1` → `16abfe5de688cc52fb0396e0609cb33044b15653` (3.x frozen line)
- JDK: Temurin 11.0.33.1+1 (`~/.local/jdk11`) with compiler source/target override 1.8
  (`MATH_3_6_1` pins `maven.compiler.source/target=1.5` and jacoco 0.7.5, which fails on
  JDK 11; `-Djacoco.skip=true` and the 1.8 override are required).
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/commons-math3
  JAVA_HOME=~/.local/jdk11 ~/.local/apache-maven-3.9.9/bin/mvn -DskipTests \
    -Djacoco.skip=true -Dmaven.compiler.source=1.8 -Dmaven.compiler.target=1.8 \
    test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/commons-math3/cp.txt
  ```
- Test:
  ```sh
  JAVA_HOME=~/.local/jdk11 ~/.local/apache-maven-3.9.9/bin/mvn \
    -Djacoco.skip=true -Dmaven.compiler.source=1.8 -Dmaven.compiler.target=1.8 \
    -Dtest='org.apache.commons.math3.fraction.*Test,org.apache.commons.math3.analysis.**.*Test,org.apache.commons.math3.distribution.**.*Test' \
    -DfailIfNoTests=false test
  ```
- Scope (3 packages): `org.apache.commons.math3.fraction`, `...analysis`, `...distribution`.
  Rationale: `fraction` is the D4J Math anchor package (329 mutants on the 18-mutator sweep at
  ~3.4 kSLOC, well under the 3k mutant target); widened with two numeric-heavy packages
  (`analysis` + `distribution`, 161 + 43 source files) to reach the target band while keeping
  the D4J-anchored fraction classes in scope. PIT `targetClasses` globs
  `org.apache.commons.math3.{fraction,analysis,distribution}.*`.
- Excluded test classes: none.

## `commons-configuration` — `core-config`

- Repo: `https://github.com/apache/commons-configuration.git`
- Pin: `rel/commons-configuration-2.15.1` → `51f8140ab63e2904c6a5c46fecf841fd5e34c492`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`)
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/commons-configuration
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -DskipTests \
    test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/commons-configuration/cp.txt
  ```
- Test:
  ```sh
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn \
    -Dtest='org.apache.commons.configuration2.Test*,org.apache.commons.configuration2.interpol.Test*,org.apache.commons.configuration2.io.Test*,org.apache.commons.configuration2.tree.Test*,org.apache.commons.configuration2.tree.xpath.Test*' \
    -DfailIfNoTests=false test
  ```
- Scope (4 packages): direct `org.apache.commons.configuration2` classes (the root package's
  subpackages are separate packages and excluded by a `~` regex target), plus
  `...interpol`, `...io`, `...tree` (including `tree.xpath`).
  Rationale: root package holds `SystemConfiguration`/`EnvironmentConfiguration` and the core
  configuration hierarchy; `interpol` is included because in 2.15.1 the `System.getenv` call
  sites moved out of `SystemConfiguration` (system properties only) into
  `EnvironmentConfiguration` (root) and `interpol.EnvironmentLookup`; `io` and `tree` are the
  other core packages the root classes depend on and are exercised by the same test filter.
  PIT requires an anchored rule for the direct root package because PIT's `*` crosses package
  separators; the registry uses `~org\.apache\.commons\.configuration2\.[^.]+` for root and
  ordinary globs for the three subpackages.
- Excluded test classes: none.

## `jts` — `core-geometry`

- Repo: `https://github.com/locationtech/jts.git`
- Pin: `1.20.0` (latest release tag) → `6e95fe82feb986a7aa657f4ffa406d8c290af509`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`)
- Build (installs `build-tools` locally first because the checkstyle plugin dependency is not
  in Maven Central):
  ```sh
  cd $BRADLEY_VET_HOME/src/jts
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn \
    -pl build-tools install -DskipTests -Dcheckstyle.skip=true
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -pl modules/core -am \
    -DskipTests -Dcheckstyle.skip=true test-compile dependency:build-classpath \
    -Dmdep.includeScope=test -Dmdep.outputFile=$BRADLEY_VET_HOME/jts/cp.txt
  ```
- Test: module `modules/core` with the 26 package patterns in the registry `test_cmd`
  (`geom` + `geom.{impl,util}` + `geom.prep.PreparedGeometryTest`; `algorithm` +
  `construct/distance/hull/locate/match`; `index` + its six subpackages; `noding` +
  `snap/snapround`; `triangulate` + `polygon/tri`; `math`, `precision`, `simplify`), run with
  `JAVA_HOME=~/.jdks/jdk-25.0.5.1+2` and `-pl modules/core -Dcheckstyle.skip=true`.
- Scope (8 packages): `org.locationtech.jts.geom`, `algorithm`, `index`, `noding`,
  `triangulate`, `math`, `precision`, `simplify` (including their subpackages). Rationale:
  computational-geometry core, numeric-heavy; excludes the larger `operation` (32 kSLOC) and
  the remaining packages to keep the run in the 3k–15k mutant band. The scoped main classes
  are 57.852 kSLOC; at the D4J Math 18-mutator density (~0.1 mutants/LOC) that is ~5.8k
  mutants before the wider Bradley set.
- Excluded test classes (2): `org.locationtech.jts.geom.prep.PreparedPolygonIntersectsStressTest`,
  `org.locationtech.jts.geom.prep.PreparedPolygonPredicateStressTest` — project surefire config
  excludes `*StressTest`/`*PerfTest`; the mutation `target_tests` regex also excludes
  `StressTest`/`PerfTest` names so the randomized stress tests are not re-run for every
  mutant. (`-Dtest=...` in surefire 2.15 overrides the pom excludes, so the test command's
  package patterns are enumerated and the two stress classes were still run in the green
  verification runs.)

## Construct census (scoped main sources, pre-mutation)

Raw source-text counts from a grep pass over the scoped main sources (numbers are
`commons-math3` / `commons-configuration` / `jts`). The census is a zero-reach detector only;
reach comes from the mutation runs.

| Family | Pattern | math3 | config | jts |
|---|---|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 0 | 0 | 0 |
| | `System.getenv(` | 0 | 3 (2 calls + 1 Javadoc `{@code}`) | 0 |
| | `Locale.getDefault(` | 6 | 0 | 0 |
| | `System.currentTimeMillis` | 0 | 0 | 2 |
| | `System.nanoTime` | 0 | 0 | 0 |
| stream | `.filter(` | 0 | 8 | 12 |
| | `.distinct(` / `.limit(` / `.skip(` / `.sorted(` | 0 / 0 / 0 / 0 | 0 / 0 / 0 / 0 | 0 / 0 / 0 / 0 |
| | files importing `java.util.stream` | 0 | 13 | 0 |
| predicate | `java.util.function.Predicate` usage | 0 | 0 | 0 |
| | `.and(` / `.or(` / `Predicate.not(` | 0 / 0 / 0 | 0 / 0 / 0 | 0 / 0 / 0 |
| | `.negate(` | 16 | 0 | 2 |
| vararg | method declarations with `...` | 34 | 17 | 0 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny chains | 0 | 0 | 0 |

Census notes:

- `System.getenv(` in config: 2 executable call sites (`EnvironmentConfiguration` constructor,
  `EnvironmentLookup.lookup`) plus one Javadoc mention in `EnvironmentLookup`.
- `.negate(` counts are method calls on `Fraction`/`BigInteger`/`DD`, not predicate negation;
  JTS `Predicate` word matches are the geometry `RelatePredicate` references, not
  `java.util.function.Predicate`. Grep-only census overcounts these families.
- Vararg counts are comment-stripped declaration sites; call sites are not reported because
  name-based grep collides with overloaded/generic names (e.g. `add`, `compose`), so the
  declaration count is the reliable census number.
- Stream/predicate/reactive constructs are absent from `commons-math3` (Java 5-era source) and
  `jts` (no `java.util.stream` imports in the scoped packages); `commons-configuration` has
  stream usage in the scoped packages and no predicate negation.

## Acquisition findings

Shortcomings and feature opportunities observed during acquisition are recorded in
`vetting-findings.md` (jacoco/JDK build friction on commons-math3; the `SystemConfiguration`
env-site mislabel in the plan note; harness `--excluded-classes` vs PIT
`--excludedTestClasses`; PIT `*` glob semantics vs surefire test filtering; shallow-clone
committer history; grep census false positives).
