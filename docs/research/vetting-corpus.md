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
| `eclipse-collections` | `core-collections` | `13.0.0` (`cff067d4fb8b306f394a140d043ec6ee1666093d`) | Temurin 25.0.5.1+2 | 38.257 | 247 (233) | 11918 (0 skipped) | none |
| `hibernate-validator` | `engine-core` | `9.2.0.Final` (`504d8bbfa81a97aa1245ca556160849b0f99132b`) | Temurin 25.0.5.1+2 | 37.445 | 297 (272) | 1433 (27 skipped) | none |
| `jackson-databind` | `databind-core` | `jackson-databind-3.3.1` (`b9f9caa8a70a604667a27472725bf513471400f6`) | Temurin 25.0.5.1+2 | 56.515 | 154 (149) | 650 (0 skipped) | none |
| `netty` | `buffer-util` | `netty-4.2.22.Final` (`047be555991da782e37ede6bfcbad5d61ceec294`) | Temurin 11.0.33.1+1 | 57.082 | 204 (199) | 15701 (1399 skipped) | none |
| `conductor` | `core-engine` | `main` (`548f386c2c6c1e4d467b8551edbb6182881004ae`) | Temurin 17.0.21.1+2 | 29.443 | 179 (176) | 498 (7 skipped) | none |
| `spring-framework` | `core-util-env-io-convert` | `v7.1.0` (`f2e4863de60e6a20e827a0aa3c524ffb3ae96ad4`) | Temurin 25.0.5.1+2 | 50.814 | 272 (273) | 2951 (0 skipped) | none |
| `guava` | `base-escape` | `v33.8.0` (`309d377f8178f54af3e2cf893c3c4d2014e537c5`) | Temurin 27.0.1.1+4 | 15.235 | 63 (63) | 656 (0 skipped) | 2 `PackageSanityTest` (project surefire default) |
| `junit-framework` | `jupiter-engine` | `r6.1.3` (`f59f60d2cebdf2224235d81f781b1f310cbc8138`) | Temurin 25.0.5.1+2 | 13.062 | 121 (112) | 1209 (3 skipped) | none |
| `reactor-core` | `util` | `v3.9.0` (`4efb7f76fc9620ad64950d2f8e17a593ff6c3552`) | Temurin 25.0.5.1+2 (Gradle 9.9.0; test JVM Temurin 8u514-b01) | 8.080 | 40 (46) | 576 (0 skipped) | none |
| `mutiny` | `operators-core` | `3.3.2` (`99de5eb93f11b49183e0f00e26f218465fb443c6`) | Temurin 25.0.5.1+2 | 9.323 | 69 (69) | 9093 (0 skipped) | none |
| `vertx` | `impl-streams` | `5.2.4` (`52484be1a68f5edf858809e093ef98453af434e5`) | Temurin 25.0.5.1+2 | 13.895 | 92 (89) | 723 (6 skipped) | none |
| `jgit` | `util` | `v8.0.0.202612020050-r` (`d0caa15bda06de136a489c4c2c8c83136b8ba98d`) | Temurin 25.0.5.1+2 | 15.047 | 47 (46) | 531 (0 skipped) | none |

For the three corpus-B entries the registry `exclusions` lists code-generated classes that PIT would
otherwise mutate (not test classes); see each project section below. For `guava` it lists two test
classes the project's own surefire config already excludes (the harness `--excludedClasses` wiring
is a known gap, see `vetting-findings.md`).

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

## `eclipse-collections` — `core-collections`

- Repo: `https://github.com/eclipse-collections/eclipse-collections.git`
- Pin: `13.0.0` (latest stable release tag) → `cff067d4fb8b306f394a140d043ec6ee1666093d`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`)
- Build (multi-module reactor: the code-generator plugin must be installed first, then the
  library modules are installed so `unit-tests` resolves its dependencies from Maven Central/local
  repo instead of reactor `target/classes`):
  ```sh
  cd $BRADLEY_VET_HOME/src/eclipse-collections
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -Dcheckstyle.skip=true -pl eclipse-collections-code-generator,eclipse-collections-code-generator-maven-plugin -am install
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -Dcheckstyle.skip=true -pl eclipse-collections-api,eclipse-collections,eclipse-collections-testutils install
  cd unit-tests
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -Dcheckstyle.skip=true test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/eclipse-collections/cp.txt
  ```
- Test: module `unit-tests` with the 18 package patterns in the registry `test_cmd`
  (`impl.block` + `comparator/factory/function/function.checked/predicate/procedure/procedure.checked`;
  `impl.lazy` + `iterator/parallel.bag/parallel.list/parallel.set/parallel.set.sorted`;
  `impl.list` + `fixed/immutable/mutable`), run with
  `JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -Dcheckstyle.skip=true -pl unit-tests`.
  The root surefire config sets `printSummary=false`, so the green log carries only `BUILD SUCCESS`;
  per-run counts come from `unit-tests/target/surefire-reports/TEST-*.xml`: **180 classes,
  11,918 tests, 0 failures/errors/skips** on both runs.
- Scope (3 package roots): `org.eclipse.collections.impl.block`, `...lazy`, `...list` including
  subpackages, **excluding every `primitive` subpackage** and the 3 code-generated classes
  below. Rationale: the collections/streams/predicates/varargs subject — `block` holds
  predicates, functions, procedures and comparators; `lazy` the lazy-iterable/parallel-lazy
  pipelines; `list` the list implementations (fixed/immutable/mutable, non-primitive). 247
  hand-written main sources, 38.257 kSLOC, 233 top-level target classes (552 class files).
- Generated-class separation: the code generator writes **1,478 generated main classes
  (585,468 lines) to `target/generated-sources/java`**, of which 326 files / 58,401 lines sit
  under the three scoped package roots (`block` 122 files / 7,230 lines, `lazy` 134 / 19,849,
  `list` 70 / 31,321). `source_dirs` point at `src/main/java` only, so kSLOC and the census
  count hand-written sources only. The PIT `targets` regex uses a negative lookahead to drop
  every `primitive` package segment, and `exclusions` names the 3 generated non-primitive
  classes (`impl.block.procedure.SumOf{Byte,Char,Short}Procedure`). 60 hand-written `.java`
  files live in `primitive` packages project-wide (36 under `block`/`lazy`/`list`); they are out
  of scope along with the generated primitive classes, and the 18-pattern test filter excludes
  the primitive-package tests (28 classes) for the same reason.
- Excluded test classes: none (generated classes above are mutation targets, not tests).

## `hibernate-validator` — `engine-core`

- Repo: `https://github.com/hibernate/hibernate-validator.git`
- Pin: `9.2.0.Final` (latest stable release tag) → `504d8bbfa81a97aa1245ca556160849b0f99132b`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); project enforcer requires Maven ≥ 3.10.1,
  so the wrapper `./mvnw` is used (the local Maven 3.9.9 is rejected). `-DdisableDistributionBuild=true`
  disables the default `dist` profile, whose javadoc-packagelist unpack needs the
  `build-config` zip installed first; installing `parents/*`, `build/*`, `bom` and `test-utils`
  resolves the reactor parents/artifacts for a standalone `-pl engine` build.
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/hibernate-validator
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./mvnw -q -DskipTests -DdisableDistributionBuild=true \
    -pl parents/internal,parents/public,build/build-config,build/enforcer,bom,test-utils -am install
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./mvnw -q -DskipTests -DdisableDistributionBuild=true \
    -pl engine test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/hibernate-validator/cp.txt
  ```
- Test: module `engine` with the six package patterns in the registry `test_cmd`
  (`org.hibernate.validator.test.internal.{engine,metadata,util}.*Test` and `.**.*Test`), run
  with `JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./mvnw -DdisableDistributionBuild=true -pl engine`.
  Both runs green: **161 test classes, 1,433 tests, 0 failures/errors, 27 skipped**.
- Scope (4 packages incl. subpackages): `org.hibernate.validator.internal.engine`,
  `...internal.metadata`, `...internal.util`, `org.hibernate.validator.messageinterpolation`.
  297 hand-written main sources, 37.445 kSLOC, 272 top-level target classes (378 class files).
  Rationale: annotations/reflection metadata (`metadata`), core validation engine (`engine`),
  helpers incl. locale/time/stream/varargs support (`util`), locale message interpolation
  (`messageinterpolation`); the scoped census has 12 `Locale.getDefault(` sites, 19
  stream-importing files, 40 vararg declarations.
- Generated-class separation: the JBoss Logging annotation processor emits
  `internal.util.logging.Log_$logger` and `Messages_$bundle` into
  `target/generated-sources/annotations`; both lie in the scoped `util` package and are listed
  in `exclusions` so the mutation scope stays hand-written.
- Excluded test classes: none.

## `jackson-databind` — `databind-core`

- Repo: `https://github.com/FasterXML/jackson-databind.git`
- Pin: `jackson-databind-3.3.1` → `b9f9caa8a70a604667a27472725bf513471400f6`. Release line: **3.x**
  (`tools.jackson.databind`, Java 17 baseline) — 3.3.1 is the newest stable release tag on the
  current stable line (2.x is the older line; the 3.x tags are the latest stable releases).
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`)
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/jackson-databind
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/jackson-databind/cp.txt
  ```
- Test: the six package patterns in the registry `test_cmd` (`tools.jackson.databind.*Test` for
  the root package only, plus `introspect`, `cfg`, `util` and `.**.*Test`). Both runs green:
  **66 test classes, 650 tests, 0 failures/errors/skips**.
- Scope (1 direct package + 3 package roots): direct `tools.jackson.databind` (mapper/reader/
  writer entry points), `tools.jackson.databind.introspect` (reflection/property handling),
  `tools.jackson.databind.cfg` (contextual/base settings incl. `Locale.getDefault()` in
  `MapperBuilder`), `tools.jackson.databind.util` (including `util.internal`). 154 hand-written
  main sources, 56.515 kSLOC, 149 top-level target classes (280 class files). Rationale:
  reflection/property and config-heavy databind core; 56.5 kSLOC is comparable to the `jts`
  scope (57.9 kSLOC) and stays in the 3k–15k mutant band at the D4J-anchor density. The
  databind 3.3.1 main sources contain no `Charset.defaultCharset(` site in any package (census
  zero).
- Generated-class separation: `tools.jackson.databind.cfg.PackageVersion` is generated by the
  build into `target/generated-sources`; it is listed in `exclusions` and not counted in
  `source_dirs`.
- Excluded test classes: none.

## `netty` — `buffer-util`

- Repo: `https://github.com/netty/netty.git`
- Pin: `netty-4.2.22.Final` (latest 4.x release tag) → `047be555991da782e37ede6bfcbad5d61ceec294`
- JDK: Temurin 11.0.33.1+1 (`~/.local/jdk11`); the project compiles with
  `maven.compiler.release=8` on both JDK 11 and JDK 25, but on JDK 25 the buffer suite's
  unsafe tests abort on the `sun.misc.Unsafe not found` assumption (2,299 skipped vs 1,399 on
  JDK 11). JDK 11 is recorded so the unsafe buffer tests actually run.
- Build (three modules: `common`, `buffer`, `codec-base`, plus their reactor dependencies;
  classes/resources are merged into one `classes` dir and test classes into one `test-classes`
  dir because the registry schema has one classes/tests/classpath set per scope):
  ```sh
  cd $BRADLEY_VET_HOME/src/netty
  JAVA_HOME=~/.local/jdk11 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -pl common,buffer,codec-base -am test-compile dependency:build-classpath \
    -Dmdep.includeScope=test -Dmdep.outputFile=$BRADLEY_VET_HOME/netty/cp-raw.txt
  mkdir -p $BRADLEY_VET_HOME/netty/classes $BRADLEY_VET_HOME/netty/test-classes
  for m in common buffer codec-base transport resolver testsuite-common; do
    cp -r $m/target/classes/. $BRADLEY_VET_HOME/netty/classes/
  done
  for m in common buffer codec-base; do
    cp -r $m/target/test-classes/. $BRADLEY_VET_HOME/netty/test-classes/
  done
  # drop reactor/installed netty jars from the classpath: the merged classes dir is the same code
  tr ':' '\n' < $BRADLEY_VET_HOME/netty/cp-raw.txt \
    | grep -v "$BRADLEY_VET_HOME/src/netty/" | grep -v '/io/netty/netty-' \
    | sort -u > $BRADLEY_VET_HOME/netty/cp.txt
  ```
- Test: three modules, five surefire patterns (see registry `test_cmd`), both runs
  `BUILD SUCCESS` in ~2:10 per run:
  **97 test classes, 15,701 tests, 0 failures/errors, 1,399 skipped** (1,388 skips in the
  `buffer` module's allocator/unsafe test hierarchy; abstract base classes contribute no
  executed tests). On JDK 25 the same command was also green twice but skipped 2,299 tests
  (unsafe buffer variants such as `BigEndianUnsafeDirectByteBufTest` skipped 433/433 on
  `sun.misc.Unsafe not found`), which is why the JDK-11 run is the recorded one.
- Scope (5 packages in 3 modules): `io.netty.buffer` + `io.netty.buffer.search` (module
  `buffer`), `io.netty.util` direct package + `io.netty.util.concurrent` (module `common`),
  `io.netty.handler.codec.string` (module `codec-base` in 4.2; the plan note's `codec`
  module no longer contains it). `io.netty.util.internal` (16.6 kSLOC of platform/host
  internals) and the templated `io.netty.util.collection` package are excluded. Rationale:
  the plan's byte-buffer, charset codec and `System.nanoTime` timer subjects — 204 main
  sources, 57.082 kSLOC, 199 top-level target classes. `buffer` + `util` matches `jts`
  scope size (57.9 kSLOC); keeping `io.netty.util.internal` out holds the mutant band.
- Generated-class separation: `common/src/main/templates/io/netty/util/collection/*.template`
  generates the `KObjectHashMap`-style collections into `target/generated-sources/collections`;
  that package is excluded by the target regex (and not in `source_dirs`), so the census and
  mutation scope are hand-written sources only. No generated class sits in a scoped package.
- Excluded test classes: none.

## `conductor` — `core-engine`

- Repo: `https://github.com/Netflix/conductor.git`
- Pin: `main` (archived repository; latest commit 2023-12-13) →
  `548f386c2c6c1e4d467b8551edbb6182881004ae`
- JDK: Temurin 17.0.21.1+2 (`~/.local/jdk17`); the build declares a Java 17 toolchain and the
  Gradle 7.6.2 wrapper runs on JDK 17. A machine-wide `org.gradle.java.home` pinning JDK 25
  makes Gradle 7.6.2 fail in Groovy with `Unsupported class file major version 69`, so the
  recipe overrides it with `-Dorg.gradle.java.home=~/.local/jdk17`.
- Build (Gradle multi-module; `core/build.gradle` depends on `:conductor-common`, so both
  modules are built and merged into one `classes` / `test-classes` dir):
  ```sh
  cd $BRADLEY_VET_HOME/src/conductor
  JAVA_HOME=~/.local/jdk17 ./gradlew :conductor-core:testClasses :conductor-common:testClasses \
    -Dorg.gradle.java.home=~/.local/jdk17
  ```
  The test runtime classpath is printed by a small Gradle init script
  (`$BRADLEY_VET_HOME/conductor/printcp.gradle`) that registers `:conductor-core:printTestCp`
  and prints `sourceSets.test.runtimeClasspath.asPath`:
  ```groovy
  allprojects { p ->
    p.afterEvaluate {
      if (p.path == ':conductor-core') {
        p.tasks.register('printTestCp') { doLast { println p.sourceSets.test.runtimeClasspath.asPath } }
      }
    }
  }
  ```
  The `:conductor-core` test runtime
  path already includes `:conductor-common`'s test output. The merged `classes` dir also
  receives the `conductor-annotations` jar classes and `META-INF/conductor-common.properties`
  so no local-build jars remain in `cp.txt` (registry `build_cmd` has the full recipe).
- Test: both modules, `cleanTest test` in each, green twice (`BUILD SUCCESSFUL` in ~26 s per
  run): `conductor-core` **64 classes, 452 tests (7 skipped)**, `conductor-common` **10
  classes, 46 tests** — **74 test classes, 498 tests, 0 failures/errors** (JUnit 5 + Spock
  specs). `LocalOnlyLockTest` methods are skipped by the suite's own assumption.
- Scope (2 modules, 39 packages): all main sources in `core` (137 files) and `common` (42
  files) — `com.netflix.conductor.core.*` (execution engine, mappers, event processors, DAO
  facade, services, validations), `com.netflix.conductor.common.*` (metadata models, config,
  validation, utils). 179 main sources, 29.443 kSLOC, 176 top-level target classes (the 3
  annotation definitions under `core/.../annotations` are outside the target regex). Rationale:
  `core` alone is 21.8 kSLOC, just over the plan's 20 kSLOC floor and below the size band;
  adding `common` brings it to 29.4 kSLOC while keeping it the application-shaped archived
  subject (no Docker/DB/network tests in the scoped suites). `System.getenv` sites live in
  `common.utils.EnvUtils`, `System.currentTimeMillis` is dense across execution/service code.
- Generated-class separation: neither module has generated main sources in the build output
  (the annotation processor output is used only by the separate `grpc`/proto generation, not
  compiled into `core`/`common`).
- Excluded test classes: none.

## `spring-framework` — `core-util-env-io-convert`

- Repo: `https://github.com/spring-projects/spring-framework.git`
- Pin: `v7.1.0` (latest release tag) → `f2e4863de60e6a20e827a0aa3c524ffb3ae96ad4`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); the build's `JavaConventions` pins the
  toolchain to Java 25 with `options.release=17`. The Gradle 9.9.0 wrapper is used with
  `-Dorg.gradle.java.home` (a machine-wide pin would otherwise override `JAVA_HOME`).
- Build (Gradle single module; the test runtime classpath is printed by an init script that
  registers `:spring-core:printTestCp`):
  ```sh
  cd $BRADLEY_VET_HOME/src/spring-framework
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./gradlew :spring-core:testClasses \
    -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./gradlew :spring-core:printTestCp \
    -I $BRADLEY_VET_HOME/spring-framework/printcp.gradle \
    -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 -q > $BRADLEY_VET_HOME/spring-framework/cp-raw.txt
  ```
  with `printcp.gradle`:
  ```groovy
  allprojects { p ->
    p.afterEvaluate {
      if (p.path == ':spring-core') {
        p.tasks.register('printTestCp') { doLast { println p.sourceSets.test.runtimeClasspath.asPath } }
      }
    }
  }
  ```
  The merged `classes` dir receives `spring-core/build/classes/java/main`,
  `classes/kotlin/main`, `classes/java/testFixtures` and `resources/main`; `test-classes`
  receives `classes/java/test`, `classes/kotlin/test` and `resources/test`; the local
  `spring-core/build/libs/*.jar` entries (the module jar, repacked javapoet/objenesis jars and
  the test-fixtures jar) are stripped from `cp.txt` so the merged dirs are the single copy.
  Full recipe in the registry `build_cmd`.
- Test:
  ```sh
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ./gradlew :spring-core:cleanTest :spring-core:test \
    --no-build-cache -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 \
    --tests 'org.springframework.util.*' --tests 'org.springframework.core.env.*' \
    --tests 'org.springframework.core.io.*' --tests 'org.springframework.core.convert.*'
  ```
  Both runs green (~26 s and ~24 s): **128 top-level test classes (162 surefire XML files
  including `@Nested` classes), 2,951 tests, 0 failures/errors/skips**. `--no-build-cache` is
  required for a genuine second run: a plain repeat restored `:spring-core:test` `FROM-CACHE`
  without executing it.
- Scope (4 package roots including subpackages): `org.springframework.util` (incl. `xml`,
  `function`, `backoff`, `comparator`, `unit`, `concurrent`), `org.springframework.core.env`,
  `org.springframework.core.io` (incl. `support`, `buffer`), `org.springframework.core.convert`
  (incl. `support`, `converter`). 272 main sources, 50.814 kSLOC, 273 top-level compiled target
  classes (451 class files). Rationale: the plan's strings/MIME/charset/env/locale subject —
  `MimeType`, `MediaType` is in `spring-web` and outside the module (see findings); the
  `System.getenv` sites are in `AbstractEnvironment.getSystemEnvironment()` (used by
  `StandardEnvironment`) and `SystemPropertyUtils`; default-charset sites in
  `FastByteArrayOutputStream` and `EncodedResource`; default-locale in
  `LinkedCaseInsensitiveMap`; charset/locale/timezone/currency conversion in
  `core.convert.support`; `Resource`/`EncodedResource`/`PropertiesLoaderSupport`-style IO and
  `StringUtils`/`AntPathMatcher`/`CollectionUtils` in `util`. Kept `core.annotation` (10.8
  kSLOC) and `core.codec`/`core.type`/`core.task` out to stay in the mutant band; 50.8 kSLOC is
  comparable to the `jts`/`netty` scopes. The repackaged third-party packages
  (`org.springframework.asm`, `cglib`, `javapoet`, `objenesis`) and the `aot` package are
  outside the scope, and the multi-release sources under `src/main/java21`/`java24` belong to
  out-of-scope packages (`core.task`, `core.type`).
- Excluded test classes: none.

## `guava` — `base-escape`

- Repo: `https://github.com/google/guava.git`
- Pin: `v33.8.0` → `309d377f8178f54af3e2cf893c3c4d2014e537c5`
- JDK: Temurin 27.0.1.1+4 (`~/.local/jdk-27.0.1.1+4`). The `guava` and `guava-tests` poms pin a
  JDK 27 Maven toolchain (`maven-toolchains-plugin` `<version>27</version>` and
  `toolchains-maven-plugin` vendor `temurin`), and surefire's `jdkToolchain` defaults to
  `${java.specification.version}` of the running Maven JVM. A `~/.m2/toolchains.xml` entry
  mapping version 27 to the installed Temurin 27 satisfies both; without it the
  `toolchains-maven-plugin` tries to download Temurin 27 (network). JDK 25 fails the toolchain
  requirement.
- Build (two invocations: `guava-tests` resolves `guava` and `guava-testlib` from the local
  repository):
  ```sh
  cd $BRADLEY_VET_HOME/src/guava
  JAVA_HOME=~/.local/jdk-27.0.1.1+4 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -Dmaven.javadoc.skip=true -Dmaven.source.skip=true -Danimal.sniffer.skip=true \
    -pl guava,guava-testlib -am install
  JAVA_HOME=~/.local/jdk-27.0.1.1+4 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -Dmaven.javadoc.skip=true -Dmaven.source.skip=true -Danimal.sniffer.skip=true \
    -pl guava-tests test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/guava/cp-raw.txt
  ```
  `classes` receives `guava/target/classes` (all of guava; the `targets` regex narrows
  mutation), `test-classes` receives `guava-tests/target/test-classes`. `cp.txt` is
  `cp-raw.txt` minus `.../guava-33.8.0-jre/guava-33.8.0-jre.jar`: `guava-tests`' own test
  dependency puts the installed copy of the scoped main classes back on the classpath, so it is
  stripped to keep the merged `classes` dir the single copy; `guava-testlib` stays a jar. Full
  recipe in the registry `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/guava
  JAVA_HOME=~/.local/jdk-27.0.1.1+4 ~/.local/apache-maven-3.9.9/bin/mvn -pl guava-tests \
    -Dtest='com.google.common.base.*Test,com.google.common.escape.*Test,!com.google.common.base.PackageSanityTest,!com.google.common.escape.PackageSanityTest' \
    -DfailIfNoTests=false test
  ```
  Both runs green (~7 s): **35 test classes, 656 tests, 0 failures/errors/skips**. The pom's
  surefire `argLine` forces `-Duser.language=hi -Duser.country=IN` on the test JVM (recorded as
  a finding).
- Scope (2 packages, direct packages only): `com.google.common.base` and
  `com.google.common.escape`. 63 main sources (52 + 11), 15.235 kSLOC, 63 top-level compiled
  target classes (178 class files incl. nested; `base.internal.Finalizer` falls outside the
  `targets` regex). Rationale: `base` is the one guava package with both the plan note's
  `System.nanoTime` construct (`Ticker.systemTicker`, used by `Stopwatch`, plus `Suppliers`) and
  the predicate family (`base.Predicate`, `Predicates`) plus 16 vararg declaration sites;
  `escape` is its 1.5 kSLOC text-escaping companion with its own tests. The remaining guava
  packages are over the mutant band (`collect` alone 77.3 kSLOC / 216 sources; `io` 10.0,
  `primitives` 10.5 kSLOC besides), so `base`+`escape` is the smallest deterministic package
  pair covering the plan note's guava constructs. Guava's main sources contain no
  `Charset.defaultCharset()`, `Locale.getDefault()` or `System.getenv()` call anywhere in the
  611-file tree (see census and findings).
- Excluded test classes: `com.google.common.base.PackageSanityTest`,
  `com.google.common.escape.PackageSanityTest` — excluded by the project's own surefire config
  (`%regex[.*PackageSanityTest.class]`; reflection-based sanity checks); mirrored in the `-Dtest`
  filter and the `target_tests` regex.

## `junit-framework` — `jupiter-engine`

- Repo: `https://github.com/junit-team/junit-framework.git`
- Pin: `r6.1.3` (latest 6.x release tag) → `f59f60d2cebdf2224235d81f781b1f310cbc8138`
- Role: reserve subject added by the predicate-family evidence-gap trigger (§6, see "Coverage
  matrix" below). Source: JUnit team (Eclipse Foundation-governed project).
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); Gradle 9.5.1 wrapper, Java 25 toolchain
  (`junitbuild.java-toolchain-conventions` defaults to Java 25; main sources compile with
  `--release 17`, test sources with `--release 25`).
- Build (two modules: `junit-jupiter-engine` main classes and the separate `jupiter-tests` test
  module; the test runtime classpath is printed by the same init-script pattern used for
  `conductor`/`spring-framework`, registering `:jupiter-tests:printTestCp`):
  ```sh
  cd $BRADLEY_VET_HOME/src/junit-framework
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :junit-jupiter-engine:testClasses \
    :jupiter-tests:testClasses -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :jupiter-tests:printTestCp \
    -I $BRADLEY_VET_HOME/junit-framework/printcp.gradle \
    -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 -q > $BRADLEY_VET_HOME/junit-framework/cp-raw.txt
  ```
  `classes` receives `junit-jupiter-engine/build/classes/java/main` and `resources/main`;
  `test-classes` receives `jupiter-tests/build/classes/{java,kotlin,groovy}/test` and
  `resources/test`. `cp.txt` is `cp-raw.txt` minus every `.../src/junit-framework/jupiter-tests/`
  entry (the merged test dirs are the single copy) and minus
  `junit-jupiter-engine/build/libs/junit-jupiter-engine-6.1.3.jar` (the scoped main jar); the
  `junit-jupiter-engine-6.1.3-test-fixtures.jar` stays on the classpath because `jupiter-tests`
  depends on `testFixtures(projects.junitJupiterEngine)`. Full recipe in the registry `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/junit-framework
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :jupiter-tests:cleanTest :jupiter-tests:test \
    --no-build-cache -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 \
    --tests 'org.junit.jupiter.engine.*'
  ```
  Both runs green (~42 s and ~38 s): **103 test classes (`Predictive Test Selection: 103 of 103
  test classes selected`), 1,209 tests, 0 failures/errors, 3 skipped**; the 135 surefire XML files
  include nested-class copies/truncated names, so counts are summed from the XML `<testsuite>`
  attributes, not the file count. `--no-build-cache` is required for a genuine second run, as for
  `spring-framework`.
- Scope (one module): `junit-jupiter-engine` — packages `org.junit.jupiter.engine` plus
  `descriptor` (39 files), `extension` (28), `execution` (18), `discovery` (14), `config` (8),
  `discovery.predicates` (6), `support` (4) and the 3 root-package classes. 121 main sources
  (including `module-info.java`/`package-info.java`), 13.062 kSLOC, 112 top-level target classes
  (171 class files, 50 nested). Whole-project main sources: 896 Java files, 103.126 kSLOC (well
  above the 50 kSLOC project gate). Rationale: the reserve pick with the highest predicate
  candidate-site reserve — 11 executable `java.util.function.Predicate` `.and`/`.or`/`.negate`
  call sites in 5 files (`OpenTest4JAndJUnit4AwareThrowableCollector`, `ExtensionUtils`,
  `TestClassPredicates`, `ClassSelectorResolver`, `DefaultJupiterConfiguration`), compared with 3
  in `assertj-core` main sources (measured on `assertj-build-3.27.7`). The module also contributes
  17 stream-importing files / 27 stream-stage calls and 1 vararg declaration; it has no
  env/charset/locale/clock sites.
- Excluded test classes: none. `exclusions` carries one non-test exclusion:
  `org.junit.jupiter.engine.discovery.JupiterUniqueIdBuilder` — a `testFixtures` helper class
  (`src/testFixtures/java/.../discovery/JupiterUniqueIdBuilder.java`) shipped inside the
  `junit-jupiter-engine-6.1.3-test-fixtures.jar` on the test classpath, in a scoped package but
  not a hand-written main source; it is excluded so the mutation scope stays main-source only.

## Wave 2 — `reactor-core` — `util` and `mutiny` — `operators-core`

Both wave-2 subjects build and pass their scoped suite twice; both are registered in
`scripts/vet-corpus.json`. Reactor's scoped main sources contain 3 executable `SWAP_MAP`
candidate sites (all `Flux.concatMap`); Mutiny's whole `implementation` module contains 0
`SWAP_MAP_MUTINY` candidate sites (`Multi.flatMap`/`Multi.concatMap` are only declared in
`Multi.java`, never called by main code), recorded as the applicability data point per the card.

## `reactor-core` — `util`

- Repo: `https://github.com/reactor/reactor-core.git`
- Pin: `v3.9.0` → `4efb7f76fc9620ad64950d2f8e17a593ff6c3552`
- JDK: Temurin 25.0.5.1+2 running Gradle 9.9.0 (wrapper); the build compiles with Java 25
  targeting 8 and runs tests on a Temurin 8u514-b01 toolchain installed at `~/.local/jdk8`
  (`-Dorg.gradle.java.installations.paths=$HOME/.local/jdk8`). The module's
  `java { toolchain { languageVersion = 8 } }` requires the JDK 8 toolchain; without it the
  foojay resolver downloads one.
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/reactor-core
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :reactor-core:testClasses :reactor-test:jar \
    -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 \
    -Dorg.gradle.java.installations.paths=$HOME/.local/jdk8
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :reactor-core:printTestCp \
    -I $BRADLEY_VET_HOME/reactor-core/printcp.gradle \
    -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 \
    -Dorg.gradle.java.installations.paths=$HOME/.local/jdk8 -q | tail -1 \
    > $BRADLEY_VET_HOME/reactor-core/cp-raw.txt
  ```
  `classes` receives `reactor-core/build/classes/java/main` and `resources/main`; `test-classes`
  receives the `test` source set's classes and resources. `cp.txt` is the classpath line minus
  the `reactor-core/build/` entries (the merged dirs are the single copy); the locally built
  `reactor-test/build/libs/reactor-test-3.9.0.jar` stays on it. Full recipe in the registry
  `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/reactor-core
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ./gradlew :reactor-core:cleanTest :reactor-core:test \
    --no-build-cache -Dorg.gradle.java.home=$HOME/.jdks/jdk-25.0.5.1+2 \
    -Dorg.gradle.java.installations.paths=$HOME/.local/jdk8 --tests 'reactor.util.*'
  ```
  Both runs green (~32 s and ~25 s): **30 test classes, 576 tests, 0 failures/errors/skips**.
  `--no-build-cache` ensures the second run executes rather than restores from cache.
- Scope (one package tree, direct and subpackages): `reactor.util` — root (`Logger`, `Loggers`,
  `Queues`-adjacent utilities), `annotation`, `concurrent`, `context`, `function`, `repeat`,
  `retry`. 40 main sources, 8.080 kSLOC, 46 top-level compiled target classes (65 class files,
  19 nested; `SpscArrayQueue*.java` declares six top-level package-private classes in one file).
  Rationale: the `reactor-core` module is 129 kSLOC and `reactor.core.publisher` alone is 364
  sources / 112 kSLOC, far above the mutant band; `reactor.util` is a self-contained package tree
  that carries the only `Flux.flatMap`/`concatMap` composition sites outside `publisher`
  (`RetrySpec`, `RetryBackoffSpec`, `RepeatSpec`) plus the logging/context/queue/tuple surfaces
  for the other families. PIT `targets` is a `~` regex anchored on the `reactor.util` tree so it
  cannot leak into `reactor.core.publisher` (PIT's `*` crosses package dots).
- Census (comments stripped):
  - env/charset/locale/clock: 0 sites (`Charset.defaultCharset(` 0, `System.getenv(` 0,
    `Locale.getDefault(` 0, `System.currentTimeMillis` 0, `System.nanoTime` 0).
  - stream: 0 (no scoped file imports `java.util.stream`).
  - predicate: 0 executable sites; 22 `Predicate` type mentions in `RepeatSpec`, `RetrySpec`,
    `RetryBackoffSpec`, `ReactorContextAccessor` signatures, 0 `.and(`/`.or(`/`.negate(`/
    `Predicate.not(` calls.
  - vararg: 26 declarations (`Logger` 5, `Loggers` 19, `Tuples.tupleStringRepresentation` 1,
    `Context4.checkKeys` 1).
  - reactive: 4 combinator call sites — `RetrySpec:360` `flux.contextWrite(cv).concatMap(...)`
    (Flux), `RetryBackoffSpec:592` `t.contextWrite(cv).concatMap(...)` (Flux), `RepeatSpec:297`
    `signals.index().map(...).takeWhile(...).concatMap(...)` (Flux) are executable `SWAP_MAP`
    candidates (owner `reactor/core/publisher/Flux`, descriptor `(Function)Flux` = 3 mutants × 2
    alternatives); `RetrySpec:414` `preRetryMono.then(...).flatMap(...)` is a `Mono` receiver, not
    matched by `SWAP_MAP`; 0 `.switchMap(`; 0 `flatMapConcat`/`flatMapMerge`.
- Excluded test classes: none.

## `mutiny` — `operators-core`

- Repo: `https://github.com/smallrye/smallrye-mutiny.git`
- Pin: `3.3.2` → `99de5eb93f11b49183e0f00e26f218465fb443c6`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); pom compiles with `--release 17`.
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/mutiny
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -q -DskipTests \
    -pl implementation -am test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/mutiny/cp-raw.txt
  ```
  `classes` receives `implementation/target/classes`, `test-classes`
  `implementation/target/test-classes`, `cp.txt` the sorted classpath entries (includes
  `test-utils/target/classes` for the local `mutiny-test-utils` test module). Full recipe in the
  registry `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/mutiny
  JAVA_HOME=~/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -pl implementation \
    -Dtest='io.smallrye.mutiny.operators.*Test,io.smallrye.mutiny.operators.multi.*Test' \
    -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false test
  ```
  Both runs green (~2 m 17 s each): **110 test classes (103 + 7), 9,093 tests, 0
  failures/errors/skips**. Surefire writes 126 XML files because nested/abstract test classes get
  their own reports; test class count is the 110 source test classes in the two packages. Note
  surefire `-Dtest` globs do not cross package dots here, so the `operators.multi` pattern is
  explicit (PIT `target_tests` regexes are likewise per-package).
- Scope (two direct packages): `io.smallrye.mutiny.operators` (4 sources: `AbstractMulti`,
  `AbstractUni`, `MultiOperator`, `UniOperator`) and `io.smallrye.mutiny.operators.multi` (65
  sources, including `MultiFlatMapOp`, `MultiConcatMapOp`, `MultiFlatMapOnFailure`,
  `FlatMapManager`, `MultiCombine*`, `MultiRetry*`, `MultiConcatOp`). 69 main sources, 9.323
  kSLOC, 69 top-level target classes (144 class files, 75 nested). Rationale: the operator
  implementation packages are the reactive core of `implementation`; they are small enough for the
  1k–8k mutant band, and their tests sit in the matching packages (`operators` holds the Multi/Uni
  operator behaviour tests, `operators.multi` the internal subscriber/operator tests). `groups`
  (83 sources / 12.6 kSLOC) and the rest of the module were left out to stay in band.
- Census (comments stripped):
  - env/charset/locale/clock: 0 sites.
  - stream: 0.
  - predicate: 0 executable sites; 49 `Predicate` type mentions in operator signatures/fields,
    0 `.and(`/`.or(`/`.negate(`/`Predicate.not(` calls.
  - vararg: 1 declaration (`MultiConcatOp` constructor).
  - reactive: 0 `Multi.flatMap`/`concatMap` call sites. The whole `implementation` module has only
    9 `.flatMap(` calls, all `Uni.flatMap(Function.identity())` in `groups.UniAndGroup*` (outside
    this scope), and `Multi.flatMap`/`Multi.concatMap` are only declared in `Multi.java:384`/`:487`.
    Applicability data point: `SWAP_MAP_MUTINY` has 0 candidate sites in the Mutiny main library.
- Excluded test classes: none.

## `vertx` — `impl-streams`

- Repo: `https://github.com/eclipse-vertx/vert.x.git`
- Pin: `5.2.4` (latest release tag) → `52484be1a68f5edf858809e093ef98453af434e5`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); the root pom's enforcer requires JDK `[21,)`.
- Build:
  ```sh
  cd $BRADLEY_VET_HOME/src/vertx
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -DskipTests \
    -pl vertx-core -am test-compile dependency:build-classpath -Dmdep.includeScope=test \
    -Dmdep.outputFile=$BRADLEY_VET_HOME/vertx/cp-raw.txt
  ```
  `classes` receives `vertx-core/target/classes`, `test-classes` receives
  `vertx-core/target/test-classes`; `cp.txt` is `cp-raw.txt` plus the two test classpath
  directories the pom's surefire config adds (`src/test/classpath/jul`,
  `src/test/classpath/sourceverticle`). Full recipe in the registry `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/vertx
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -pl vertx-core \
    -Dtest='io.vertx.tests.future.*Test,io.vertx.tests.context.*Test,io.vertx.tests.deployment.*Test,io.vertx.tests.concurrent.*Test,io.vertx.tests.streams.*Test,io.vertx.tests.buffer.*Test,io.vertx.tests.parsetools.*Test' \
    -DfailIfNoTests=false test
  ```
  Both runs green (~38 s and ~33 s): **31 test classes, 723 tests, 6 skipped** (4
  `IteratorTest`, 1 `DeploymentTest`, 1 `FutureTest` — project test assumptions).
- Scope (four package trees): `io.vertx.core.impl` (root + `buffer`, `cpu`, `deployment`,
  `future`, `transports`, `utils`, `verticle`), `io.vertx.core.streams` (incl. `.impl`),
  `io.vertx.core.buffer` (incl. `.impl`), `io.vertx.core.parsetools`. 92 main sources,
  13.895 kSLOC, 89 top-level compiled target classes (134 class files). Rationale: the
  `vertx-core` module is dominated by `http` (48 kSLOC) and `net` (21 kSLOC), whose tests are
  socket/network heavy; `impl` carries the event-loop/context/worker/future/verticle
  implementation and the time sites (`HAManager`, `VertxThread`), while `streams`,
  `parsetools` and `buffer` are its data-flow plumbing. The generated codec converters
  (`src/main/generated`) live in `http`, `net`, `file`, `eventbus`, `dns`, `datagram`,
  `metrics`, `tracing` and the root package, so none fall inside scope; `src/main/java21`
  multi-release sources (`json.jackson.*`, `impl.JdkDependent`) are outside the selected
  packages. PIT `targets` is one anchored regex over the four trees.
- Census (comments stripped):
  - env/charset/locale/clock: 6 sites (`System.currentTimeMillis` 3 in `HAManager`,
    `System.nanoTime` 3 in `HAManager` (2) and `VertxThread` (1); 0 `Charset.defaultCharset(`,
    `System.getenv(`, `Locale.getDefault(`).
  - stream: 0 stage calls; 3 files import `java.util.stream` (`SharedResourceHolder`,
    `VertxImpl`, `ReadStream`) and use only `.stream().map().collect()` / `StreamSupport`.
  - predicate: 0 executable sites; 18 `Predicate` mentions, all in
    `streams.impl.MessagePassingQueue` as type/constructor parameters; 0
    `.and(`/`.or(`/`.negate(`/`Predicate.not(`.
  - vararg: 6 declarations (`CompositeFutureImpl` `all`/`any`/`join`/`create`/constructor 5,
    `ConcurrentCyclicSequence` constructor 1); other `...` hits are Javadoc.
  - reactive: 0 `Flux`/`Mono`/`Multi`/`Uni` references and 0 `flatMap`/`concatMap`/
    `switchMap`/`flatMapConcat`/`flatMapMerge` sites — an applicability data point (Vert.x
    implements its own `Future`/`Promise`, not Reactor/Mutiny combinators).
- Excluded test classes: none.

## `jgit` — `util`

- Repo: `https://github.com/eclipse-jgit/jgit.git`
- Pin: `v8.0.0.202612020050-r` (latest release tag) → `d0caa15bda06de136a489c4c2c8c83136b8ba98d`
- JDK: Temurin 25.0.5.1+2 (`~/.jdks/jdk-25.0.5.1+2`); the root pom pins `java.version=25`.
- Build (the test module is reachable only through `-am`, which builds 14 reactor modules):
  ```sh
  cd $BRADLEY_VET_HOME/src/jgit
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn -DskipTests \
    -pl org.eclipse.jgit.test -am test-compile dependency:build-classpath \
    -Dmdep.includeScope=test -Dmdep.outputFile=$BRADLEY_VET_HOME/jgit/cp-raw.txt
  ```
  The core module uses Eclipse layout (`org.eclipse.jgit/src/` as source root); `classes`
  receives `org.eclipse.jgit/target/classes`, `test-classes` receives
  `org.eclipse.jgit.test/target/test-classes`; `cp.txt` drops the duplicate
  `org.eclipse.jgit/target/classes` entry and keeps the other local module `target/classes`
  (junit, junit.ssh, ui, pgm, ...) plus the jars. Full recipe in the registry `build_cmd`.
- Test:
  ```sh
  cd $BRADLEY_VET_HOME/src/jgit
  JAVA_HOME=$HOME/.jdks/jdk-25.0.5.1+2 ~/.local/apache-maven-3.9.9/bin/mvn \
    -pl org.eclipse.jgit.test -am \
    -Dtest='org.eclipse.jgit.util.*Test,org.eclipse.jgit.util.io.*Test,org.eclipse.jgit.util.sha1.*Test' \
    -DfailIfNoTests=false -Dsurefire.failIfNoSpecifiedTests=false test
  ```
  Both runs green (~20 s each): **57 test classes, 531 tests, 0 failures/errors/skips**.
  The test filter covers the `util` package plus the `util.io` and `util.sha1` subpackages
  (the scope's own sources are the direct `util` package only).
- Scope (one direct package): `org.eclipse.jgit.util` — 47 main sources (incl.
  `package-info.java`), 15.047 kSLOC, 46 top-level target classes (91 class files). Rationale:
  `util` holds the text/encoding/IO/locale/charset/clock core (`SystemReader` with 4
  `System.getenv` sites, `Locale.getDefault`, `Charset.defaultCharset`,
  `System.currentTimeMillis`; `GitDateParser` `Locale.getDefault`; `SshSupport` `nanoTime` 2;
  `FileUtils`/`FS`/`IO`/`RawParseUtils`/`QuotedString`/`StringUtils`), and PIT's `targets`
  regex anchors on the direct package so it does not leak into `util.io`/`util.sha1`/`util.time`
  (`util.time` has 3 more millis sites). `org.eclipse.jgit.internal.storage` (201 sources),
  `transport` (126 sources, 38.9 kSLOC) and `internal.storage.file` (78 sources, 24.8 kSLOC)
  are far above the band.
- Census (comments stripped):
  - env/charset/locale/clock: 10 sites — `System.getenv(` 4 (`SystemReader` 3,
    `FS_Win32_Cygwin` 1), `Locale.getDefault(` 2 (`SystemReader`, `GitDateParser`),
    `Charset.defaultCharset(` 1 (`SystemReader:674`), `System.currentTimeMillis` 1
    (`SystemReader:172`), `System.nanoTime` 2 (`SshSupport`).
  - stream: 0 stage calls; 3 files import `java.util.stream` (`FileUtils`, `RefList`,
    `RefMap`; `RefMap` uses `Collectors.collectingAndThen`, and the 2 `.skip(` hits are
    `FileDescriptor.skip` in `IO.java`).
  - predicate: 0 mentions and 0 call sites.
  - vararg: 3 declarations (`FileUtils.move` `CopyOption...`, `FS.searchPath` `String...`,
    `StringUtils.commonPrefix` `String...`); the other `...` hits are comments.
  - reactive: 0 `Flux`/`Mono`/`Multi`/`Uni` references, 0 combinator sites.
- Excluded test classes: none.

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

Wave-1 corpus B, same families and patterns, counted on the scoped `source_dirs` hand-written
sources with comments stripped (generated classes excluded; `stream-importing files` is the
number of files, not import lines):

| Family | Pattern | eclipse-collections | hibernate-validator | jackson-databind |
|---|---|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 0 | 0 | 0 |
| | `System.getenv(` | 0 | 0 | 0 |
| | `Locale.getDefault(` | 0 | 12 | 1 |
| | `System.currentTimeMillis` | 0 | 0 | 0 |
| | `System.nanoTime` | 0 | 0 | 0 |
| stream | `.filter(` | 0 | 10 | 0 |
| | `.distinct(` | 32 | 0 | 0 |
| | `.limit(` | 0 | 0 | 0 |
| | `.skip(` | 0 | 0 | 0 |
| | `.sorted(` | 0 | 0 | 0 |
| | files importing `java.util.stream` | 5 | 19 | 10 |
| predicate | `java.util.function.Predicate` usage | 0 | 0 | 0 |
| | `.and(` | 30 | 0 | 0 |
| | `.or(` | 5 | 0 | 0 |
| | `.negate(` | 0 | 0 | 0 |
| | `Predicate.not(` | 0 | 0 | 0 |
| vararg | method declarations with `...` | 32 | 40 | 93 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny chains | 0 | 0 | 0 |

Census notes (corpus B):

- Counts are comment-stripped and restricted to the registry `source_dirs` packages (hand-written
  sources only), so generated classes do not contribute.
- `eclipse-collections` `.distinct(` 32 hits are Eclipse Collections' own
  `RichIterable.distinct()` calls, not `java.util.stream` pipelines; `.and(` / `.or(` are the
  `Predicates`/`Predicates2` combinators plus one string-builder literal, not
  `java.util.function.Predicate`.
- `hibernate-validator` 12 `Locale.getDefault(` sites and `jackson-databind` 1 site
  (`MapperBuilder`) are executable call sites; Javadoc `{@link Locale#getDefault()}` mentions
  are removed by comment stripping. `jackson-databind` has no `Charset.defaultCharset(` site in
  its whole main source tree at 3.3.1.
- Vararg counts are comment-stripped declaration sites; call sites are not reported.

Wave-1 corpus C, same families and patterns, counted on the scoped `source_dirs` hand-written
sources with comments stripped (`stream-importing files` is the number of files):

| Family | Pattern | netty | conductor |
|---|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 2 | 0 |
| | `System.getenv(` | 0 | 2 |
| | `Locale.getDefault(` | 0 | 0 |
| | `System.currentTimeMillis` | 0 | 60 |
| | `System.nanoTime` | 10 | 0 |
| stream | `.filter(` | 0 | 52 |
| | `.distinct(` | 0 | 2 |
| | `.limit(` | 39 | 1 |
| | `.skip(` | 0 | 0 |
| | `.sorted(` | 0 | 3 |
| | files importing `java.util.stream` | 0 | 22 |
| predicate | `java.util.function.Predicate` usage | 0 | 2 |
| | `.and(` | 0 | 1 |
| | `.or(` | 0 | 0 |
| | `.negate(` | 0 | 0 |
| | `Predicate.not(` | 0 | 0 |
| vararg | method declarations with `...` | 41 | 12 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny names | 0 | 0 |

Census notes (corpus C):

- `netty` `Charset.defaultCharset(` 2 sites are `StringDecoder`/`StringEncoder` charset
  construction; `System.nanoTime` 10 sites are 4 in `HashedWheelTimer` and 2 each in
  `DefaultPromise`, `MultithreadEventExecutorGroup`, `SystemTicker`. The 39 `.limit(` hits are
  not stream pipelines (`java.util.stream` import count is zero — buffer `limit`/size methods
  and comments stripped); another grep false positive for the stream family.
- `conductor` `System.getenv(` 2 sites are both in `common.utils.EnvUtils`;
  `System.currentTimeMillis` 60 sites across execution/service/DAO code; 52 `.filter(` hits
  with 22 files importing `java.util.stream` (a few `.filter(` calls are non-stream callbacks,
  not separated here). No `Charset`/`Locale`/`nanoTime` construct in the scoped sources.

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

Wave-1 corpus D, same families and patterns, counted on the scoped `source_dirs` sources with
comments stripped:

| Family | Pattern | spring-framework |
|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 2 |
| | `System.getenv(` | 2 |
| | `Locale.getDefault(` | 1 |
| | `System.currentTimeMillis` | 0 |
| | `System.nanoTime` | 2 |
| stream | `.filter(` | 6 |
| | `.distinct(` | 1 |
| | `.limit(` | 14 |
| | `.skip(` | 2 |
| | `.sorted(` | 1 |
| | files importing `java.util.stream` | 10 |
| predicate | `java.util.function.Predicate` usage | 9 |
| | `.and(` | 0 |
| | `.or(` | 0 |
| | `.negate(` | 3 |
| | `Predicate.not(` | 0 |
| vararg | method declarations with `...` | 46 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny names | 0 / 39 Flux+`Mono` occurrences |

Census notes (corpus D):

- `spring-framework` `Charset.defaultCharset(` 2 sites are `FastByteArrayOutputStream` and
  `EncodedResource`; `System.getenv(` 2 sites are `AbstractEnvironment.getSystemEnvironment`
  and `SystemPropertyUtils.resolvePlaceholders`; the single `Locale.getDefault(` is
  `LinkedCaseInsensitiveMap`; the 2 `System.nanoTime` sites are both in `util.StopWatch`
  (`start`/`stop`).
- Stream-family hits are real in `StringUtils` (`.skip(`), `SpringFactoriesLoader`
  (`.distinct()`), `PathMatchingResourcePatternResolver` (`.filter`/`.sorted`) and
  `PropertiesPropertySource` (`.filter`); the other `.skip(` hit is `InputStream.skip` in
  `StreamUtils`, the two `.negate(` hits in `NettyDataBuffer` are `IntPredicate.negate()`
  (owner `java/util/function/IntPredicate`, not `java.util.function.Predicate`; corrected in the
  freeze review, see the coverage matrix), and the remaining `.negate(` is `NumberUtils` numeric
  negation; the 9 `java.util.function.Predicate` files use the type as a parameter/field and have
  0 `.and`/`.or`/`.negate`/`Predicate.not` call sites.
- `org.springframework.core.io.buffer` (`DataBufferUtils`, `LimitedDataBufferList`,
  `DefaultDataBuffer`, `PooledDataBuffer`) is reactively aware: 39 `Flux`/`Mono` occurrences
  but 0 `flatMapConcat`/`flatMapMerge` (the reactive `flatMap`/`concatMap` compositions are
  counted by the run, not this grep). The 14 `.limit(` hits are mostly `ByteBuffer.limit()`
  in `core.io.buffer`, a grep false positive for stream pipelines; the 10 files importing
  `java.util.stream` carry the stream-family candidates.
- Vararg count (46) is comment-stripped declaration sites; call sites are not reported.

Wave-1 corpus E, same families and patterns, counted on the 63 scoped `com.google.common.base` +
`com.google.common.escape` main sources with comments stripped:

| Family | Pattern | guava |
|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 0 |
| | `System.getenv(` | 0 |
| | `Locale.getDefault(` | 0 |
| | `System.currentTimeMillis` | 0 |
| | `System.nanoTime` | 2 |
| stream | `.filter(` | 0 |
| | `.distinct(` | 0 |
| | `.limit(` | 1 |
| | `.skip(` | 0 |
| | `.sorted(` | 0 |
| | files importing `java.util.stream` | 2 |
| predicate | `Predicate` usage | 61 (5 files) |
| | `.and(` | 3 |
| | `.or(` | 7 |
| | `.negate(` | 3 |
| | `Predicate.not(` | 0 |
| vararg | method declarations with `...` | 16 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny names | 0 |

Census notes (corpus E):

- `guava` `System.nanoTime` 2 sites are `base.Ticker` (`systemTicker()`, the source behind
  `Stopwatch`) and `base.Suppliers` (memoization expiry). Across the whole 611-file main tree
  `Charset.defaultCharset(`, `Locale.getDefault(` and `System.getenv(` are 0, `System.nanoTime`
  32 in 8 files (`base.Ticker`, `base.Suppliers`, `collect.Queues`, `util.concurrent.*`), and
  `System.currentTimeMillis` 4 (`io.Files`, `io.MoreFiles`, `io.TempFileCreator`,
  `hash.Hashing`).
- The 61 `Predicate` matches are guava's own `@Deprecated com.google.common.base.Predicate` (a
  `java.util.function.Predicate` subinterface) in `Predicate`, `Predicates`, `CharMatcher`,
  `Equivalence` and `Functions`. The `.and(`/`.or(`/`.negate(` calls are `CharMatcher`
  combinators (3/5/3) plus `Optional.or` in `Absent`/`Present` (2); `Predicate`'s own
  `and`/`or`/`negate` are default-method declarations with no direct call sites in scope.
- The 1 `.limit(` hit is `ByteBuffer.limit` in `Java8Compatibility` (grep false positive for
  stream pipelines); the 2 stream-importing files (`Converter`, `Splitter`) return `Stream`
  without `.filter`/`.distinct`/`.sorted` pipelines. `base.internal.Finalizer` (265 lines) is
  outside the scoped packages and its class is filtered out by the `targets` regex.
- Vararg count (16) is comment-stripped declaration sites in 9 files; call sites are not
  reported.

Wave-1 corpus F (reserve subject), same families and patterns, counted on the 121 scoped
`org.junit.jupiter.engine` main sources with comments stripped:

| Family | Pattern | junit-framework |
|---|---|---|
| env/charset/locale/clock | `Charset.defaultCharset(` | 0 |
| | `System.getenv(` | 0 |
| | `Locale.getDefault(` | 0 |
| | `System.currentTimeMillis` | 0 |
| | `System.nanoTime` | 0 |
| stream | `.filter(` | 22 |
| | `.distinct(` | 1 |
| | `.limit(` | 0 |
| | `.skip(` | 3 |
| | `.sorted(` | 1 |
| | files importing `java.util.stream` | 17 |
| predicate | `java.util.function.Predicate` usage | 48 word hits in 13 files |
| | `.and(` | 7 (executable, `java.util.function.Predicate` owner) |
| | `.or(` | 3 (executable, `java.util.function.Predicate` owner) |
| | `.negate(` | 1 (executable, `java.util.function.Predicate` owner) |
| | `Predicate.not(` | 0 |
| vararg | method declarations with `...` | 1 |
| reactive | `flatMapConcat` / `flatMapMerge`; Flux/Mono/Mutiny names | 0 |

Census notes (corpus F):

- Raw grep for `.and(`/`.or(`/`.negate(` over the scoped sources returns 18 lines / 19 call
  expressions; 8 are not `java.util.function.Predicate`: `Optional.or` in `JupiterTestDescriptor`
  (3), `DiscoveryIssueReporter.Condition.and` in `LifecycleMethodUtils` (3) and
  `IsTestableMethod` (2). The remaining 11 executable calls sit on `java.util.function.Predicate`
  receivers in 5 files: `OpenTest4JAndJUnit4AwareThrowableCollector` `.or` 1, `ExtensionUtils`
  `.and` 1, `TestClassPredicates` `.or` 2 + `.and` 3, `ClassSelectorResolver` `.and` 2 +
  `.negate` 1, `DefaultJupiterConfiguration` `.and` 1.
- The single vararg declaration is `MethodSelectorResolver` line 194
  (`String... dynamicDescendantSegmentTypes`); the other `...` hit is Javadoc (comments stripped).
- No env/charset/locale/clock sites; the 22 `.filter(`/3 `.skip(` hits are stream pipelines
  (17 files import `java.util.stream`).

## Acquisition findings

Shortcomings and feature opportunities observed during acquisition are recorded in
`vetting-findings.md` (jacoco/JDK build friction on commons-math3; the `SystemConfiguration`
env-site mislabel in the plan note; harness `--excluded-classes` vs PIT
`--excludedTestClasses`; PIT `*` glob semantics vs surefire test filtering; shallow-clone
committer history; grep census false positives; hibernate-validator Maven-enforcer/wrapper and
`disableDistributionBuild` build friction; annotation-processor-generated and code-generated
main classes sitting inside scoped packages for all three corpus-B projects; multi-module
class-dir merging and duplicate reactor classes on the Maven/Gradle classpath for `netty` and
`conductor`; the Gradle init script needed to extract a test runtime classpath; stale netty
module/package layout in the plan note (`codec.string` is in `codec-base`, `util.*` crosses
into `util.internal` and templated `util.collection`; the large JDK-conditioned skipped share
in netty's buffer suite; the stale spring-framework project note naming `MediaType` (in
`spring-web`, not `spring-core`) and `StandardEnvironment` instead of the
`AbstractEnvironment`/`SystemPropertyUtils` env sites; the Gradle build cache turning a
repeated `cleanTest test` into a cache restore unless `--no-build-cache` is passed; and
Spring's `*Tests` naming plus JUnit `@Nested` surefire XML names inflating the test-class
count from XML files; guava's plan note claiming default charset/locale call sites where the
whole 611-file main tree has zero `Charset.defaultCharset(`/`Locale.getDefault(`/`System.getenv(`
sites; guava requiring a JDK 27 Maven toolchain plus a `~/.m2/toolchains.xml` entry; the
installed `guava-33.8.0-jre.jar` reappearing on the `guava-tests` classpath; and guava's
surefire `argLine` forcing `-Duser.language=hi -Duser.country=IN` on the test JVM). Wave-2
acquisition added: `reactor-core` needing a Java 8 Gradle toolchain alongside Temurin 25 and its
`printTestCp` stdout polluted by build-script `println` lines; `mutiny`'s `SWAP_MAP_MUTINY`
census at zero candidate sites across the whole implementation module; `mutiny`'s randomised
surefire test-class order and ≈975 tests/kSLOC suite cost; and Maven `-am` multi-module
`dependency:build-classpath` output-file and `-Dsurefire.failIfNoSpecifiedTests=false` friction.
Wave-2 extra acquisition added: `vertx`'s surefire config injects test-source and
`src/test/classpath/*` directories as additional classpath elements (and its tests live under
`io.vertx.tests.*`, not the older `io.vertx.test.core`), and the `impl`/`streams`/`parsetools`/
`buffer` scope has 0 `Flux`/`Mono` references and 0 stream-stage/predicate calls; `jgit`'s
Eclipse-layout `src/` source root and its `-am` test build pulling 14 reactor modules to reach
`org.eclipse.jgit.test` (with `org.eclipse.jgit/target/classes` duplicated into `cp-raw.txt`).

## Coverage matrix (wave-1 corpus + §6 reserve)

Scopes × mutator families, compiled from the scoped census tables above. A cell is the number of
candidate sites confirmed as the construct the family targets (grep pass, comments stripped;
`everywhere` = the compiled-site families whose exact reach comes from the PIT run). Family
membership follows `docs/mutators.md`; the env family is the plan's grouped
`env/charset/locale/clock` family.

| Project (scope) | env/charset/locale/clock | stream | predicate | vararg | chain / field / screening / swap | reactive / akka / mutiny |
|---|---|---|---|---|---|---|
| `commons-math3` (`numeric-core`) | 6 (locale) | 0 | 0 | 34 | everywhere | 0 (wave 2) |
| `commons-configuration` (`core-config`) | 2 (getenv) | 8 (`.filter`) | 0 | 17 | everywhere | 0 (wave 2) |
| `jts` (`core-geometry`) | 2 (millis) | 0 | 0 | 0 | everywhere | 0 (wave 2) |
| `eclipse-collections` (`core-collections`) | 0 | 0 | 0 | 32 | everywhere | 0 (wave 2) |
| `hibernate-validator` (`engine-core`) | 12 (locale) | 10 (`.filter`) | 0 | 40 | everywhere | 0 (wave 2) |
| `jackson-databind` (`databind-core`) | 1 (locale) | 0 | 0 | 93 | everywhere | 0 (wave 2) |
| `netty` (`buffer-util`) | 12 (charset 2 + nanoTime 10) | 0 | 0 | 41 | everywhere | 0 (wave 2) |
| `conductor` (`core-engine`) | 62 (getenv 2 + millis 60) | 58 | 1 | 12 | everywhere | 0 (wave 2) |
| `spring-framework` (`core-util-env-io-convert`) | 7 (charset 2 + getenv 2 + locale 1 + nanoTime 2) | 9 | 0 | 46 | everywhere | 0 (wave 2; 39 Flux/Mono refs) |
| `guava` (`base-escape`) | 2 (nanoTime) | 0 | 0 | 16 | everywhere | 0 (wave 2) |
| `junit-framework` (`jupiter-engine`, §6 reserve) | 0 | 27 | 11 | 1 | everywhere | 0 (wave 2) |

Scopes with ≥ 1 candidate site, by family: **env 9, stream 5, predicate 2, vararg 10,
chain/field/screening/swap 11, reactive 0 (wave 2)**.

Matrix notes:

- **predicate** cells count executable calls on `java.util.function.Predicate` receivers (bytecode
  owner `java/util/function/Predicate`, the only sites the Bradley predicate mutators match). The
  earlier census's `java.util.function.Predicate usage` row over-counts: `spring-framework`'s 9
  files and `guava`'s 5 files only use the type as a parameter/field (0 `.and`/`.or`/`.negate`/
  `Predicate.not` call sites; guava's 61 `Predicate` mentions are its own deprecated
  `com.google.common.base.Predicate` subtype and its 3 `.and`/7 `.or`/3 `.negate` grep hits are
  `CharMatcher`/`Optional` combinators), `eclipse-collections`' 30 `.and`/5 `.or` are its own
  `org.eclipse.collections.api.block.predicate.Predicate` combinators, and spring-framework's 2
  `.negate(` grep hits in `NettyDataBuffer` are `IntPredicate.negate()`. Conductor's 1 site is
  `WorkflowExecutor.UNSUCCESSFUL_TERMINAL_TASK.and(...)`; junit-framework's 11 are listed in the
  corpus-F notes.
- **stream** cells count confirmed stream-stage calls. False positives excluded: `jts` 12
  `.filter(` without any `java.util.stream` import, `eclipse-collections` 32
  `RichIterable.distinct()`, `netty` 39 `ByteBuffer.limit()`, `spring-framework`
  14 `ByteBuffer.limit()` (its 9 = `.filter` 6, `.distinct` 1, real `.skip` 1, `.sorted` 1),
  `guava` 1 `ByteBuffer.limit`. `jackson-databind` imports `java.util.stream` in 10 scoped files
  but has no stage calls.
- **env** per-construct executable sites: `Charset.defaultCharset(` 2 scopes (`netty`,
  `spring-framework`), `System.getenv(` 3 (`commons-configuration`, `conductor`,
  `spring-framework`), `Locale.getDefault(` 4 (`commons-math3`, `hibernate-validator`,
  `jackson-databind`, `spring-framework`), `System.currentTimeMillis`/`nanoTime` 5 (`jts`,
  `conductor`, `netty`, `spring-framework`, `guava`). Family union 9 scopes.
- **chain / field / screening / swap**: `everywhere` per the plan's census (compiled-site
  families; exact reach comes from the runs). Sub-mutator `SWAP_ALL_MATCH` has confirmed
  `Stream.allMatch` sites in 2 scopes (`commons-configuration` `CompositeConfiguration`,
  `spring-framework` `ProfilesParser`); `SWAP_PARAMS` is present in all 11.
- **reactive / akka / mutiny**: 0 candidate sites in the wave-1 corpus by design; assigned to
  wave 2 (`reactor/reactor-core` for `SWAP_MAP`, `smallrye/smallrye-mutiny` for
  `SWAP_MAP_MUTINY`, `apache/pekko` Java DSL for `SWAP_MAP_AKKA`, plus `eclipse-vertx/vert.x` as
  the non-Apache reactive alternative, and `eclipse-jgit/jgit` as the other wave-2 extra). Not a
  hole; wave 2 documents applicability at zero reach.

### §2 requirement outcome

| Family | Scopes with candidate sites | Requirement | Outcome |
|---|---|---|---|
| env/charset/locale/clock | 9 | ≥ 3 | met (`CHARSET_*` caveat below) |
| stream | 5 | ≥ 3 | met |
| predicate | 2 | ≥ 3 | **declared gap** — one §6 reserve subject added, hole persists |
| vararg | 10 | ≥ 3 | met |
| chain / field / screening / swap | 11 (`everywhere`) | ≥ 3 | met (`SWAP_ALL_MATCH` caveat below) |
| reactive / akka / mutiny | 0 | wave 2 | recorded as wave 2, not a hole |

§6 evidence-gap trigger applied — predicate family:

- **Seen.** The wave-1 census listed `java.util.function.Predicate` in three scopes (`conductor`
  2, `spring-framework` 9, `guava` 61), but checking the call sites against the mutators' bytecode
  match (`RemovePredicateAndMutator`/`RemovePredicateOrMutator`/`RemovePredicateNegationMutator`
  match owner `java/util/function/Predicate`, opcode `INVOKEINTERFACE` `and`/`or`/`negate` or
  static `not`) leaves only `conductor` with an executable site (1 `.and`). `spring-framework`
  uses the type as a parameter/field with 0 combinator calls (its 2 `.negate(` hits are
  `IntPredicate`), `guava` uses its own subtype with `CharMatcher`/`Optional` combinators, and
  `eclipse-collections` uses its own `Predicate` interface. Predicate was therefore a 1-scope
  family, below the ≥ 3-scope requirement.
- **Trigger.** One §6 evidence-gap reserve subject, chosen by the highest predicate candidate-site
  reserve: `junit-team/junit-framework` (`r6.1.3`), scope `jupiter-engine` (11 executable
  `java.util.function.Predicate` calls; `assertj/assertj` at `assertj-build-3.27.7` measured 3 in
  `assertj-core`). Acquired with the VET 2a recipe (section above, corpus F census).
- **Re-check.** Predicate candidate-site scopes after the reserve: `conductor` (1) +
  `junit-framework` (11) = **2 scopes**, still < 3. One added subject cannot lift a 1-scope
  family to 3.
- **Declared gap.** No second subject added (card limit: one reserve subject per trigger). Next
  reserve in line for predicate: `assertj/assertj` (measured 3 `java.util.function.Predicate`
  call sites in `assertj-core` main sources). Predicate mutators (`REMOVE_PREDICATE_AND/OR/
  NEGATION`, `SWAP_PREDICATE_AND/OR`) carry a declared coverage gap until further scopes are
  added; expectation for the runs is E1-only evidence and no verdict above INSUFFICIENT.

Narrow sub-constructs (recorded, not triggered):

- `CHARSET_ASCII` / `CHARSET_ISO_8859_1` have candidate sites in only 2 scopes (`netty`,
  `spring-framework`). The grouped env family passes the family requirement (9 scopes), so no
  trigger is applied here; if a per-mutator evidence-gap trigger is raised at scoring, the listed
  reserve is `apache/commons-codec` or `apache/commons-text`.
- `SWAP_ALL_MATCH` has confirmed candidate sites in 2 scopes (`commons-configuration`,
  `spring-framework`); the `swap` family passes through `SWAP_PARAMS` (`everywhere`).

### Wave-2 coverage addition (reactive)

| Project (scope) | env/charset/locale/clock | stream | predicate | vararg | chain / field / screening / swap | reactive |
|---|---|---|---|---|---|---|
| `reactor-core` (`util`) | 0 | 0 | 0 | 26 | everywhere | 3 executable `SWAP_MAP` sites (`Flux.concatMap` in `RetrySpec`, `RetryBackoffSpec`, `RepeatSpec`); 0 `SWAP_MAP_AKKA`/`SWAP_MAP_MUTINY` |
| `mutiny` (`operators-core`) | 0 | 0 | 0 | 1 | everywhere | 0 `SWAP_MAP_MUTINY` sites (0 across the whole `implementation` module); 0 `SWAP_MAP`/`SWAP_MAP_AKKA` |
| `vertx` (`impl-streams`) | 6 (millis 3 + nanoTime 3) | 0 | 0 | 6 | everywhere | 0 reactive combinator sites (no `Flux`/`Mono`/`Multi`/`Uni` references); 0 `SWAP_MAP*` |
| `jgit` (`util`) | 10 (getenv 4 + locale 2 + charset 1 + millis 1 + nanoTime 2) | 0 | 0 | 3 | everywhere | 0 reactive combinator sites; 0 `SWAP_MAP*` |

Wave-2 reactive scopes with ≥ 1 candidate site: **`SWAP_MAP` 1 scope (`reactor-core`), `SWAP_MAP_MUTINY` 0 scopes, `SWAP_MAP_AKKA` 0** (`apache/pekko` not acquired in wave 2). `vertx` (`impl`/`streams`/`parsetools`/`buffer` trees) and `jgit` (`util`) also have 0 `Flux`/`Mono`/`Multi`/`Uni` combinator sites. The `mutiny` book records `SWAP_MAP_MUTINY` as an applicability result (the Mutiny main library declares `Multi.flatMap`/`concatMap` but never calls them), not a scope miss; `vertx` extends that applicability result to the application-facing toolkit (its own `Future`/`Promise`, no Reactor/Mutiny combinators). Wave-2 extras also add env-family sites: `vertx` 6 (millis/nanoTime), `jgit` 10 (getenv/locale/charset/millis/nanoTime).
