#!/usr/bin/env bash
# The tool on its own suite: run Bradley's mutators over Bradley's own operators and report the
# kill rate. A survivor here means a Bradley operator whose own tests do not detect the mutation.
set -euo pipefail
cd "$(dirname "$0")/.."

JAVA_HOME="${JAVA_HOME:-$HOME/.jdks/jdk-25.0.5.1+2}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

# When invoked from the :checkDogfood task, Gradle has already built the classes and the runtime;
# a nested Gradle invocation would rewrite build/pitest-runtime while sibling verify tasks read it.
if [ "${BRADLEY_SKIP_GRADLE:-0}" != "1" ]; then
  ./gradlew compileJava compileTestJava preparePitestRuntime --quiet
fi

CLASSES=build/classes/java/main
TESTS=build/classes/java/test
RESOURCES=build/resources/main
RUNTIME=build/pitest-runtime
REPORT=build/dogfood
BASELINE="$REPORT/baseline.jsonl"

rm -rf "$REPORT"; mkdir -p "$REPORT"
RUNTIME_CP=$(ls "$RUNTIME"/*.jar | paste -sd: -)

MUTATORS=bradley.FIELD_WRITES,bradley.FIELD_WRITES_STRICT,bradley.SWAP_PARAMS,bradley.SWAP_ALL_MATCH,bradley.REMOVE_CHAINED_CALL,bradley.REMOVE_PREDICATE_AND,bradley.REMOVE_PREDICATE_OR,bradley.REMOVE_PREDICATE_NEGATION,bradley.SWAP_PREDICATE_AND,bradley.SWAP_PREDICATE_OR,bradley.REMOVE_STREAM_FILTER,bradley.REMOVE_STREAM_DISTINCT,bradley.REMOVE_STREAM_LIMIT,bradley.REMOVE_STREAM_SORTED,bradley.REMOVE_STREAM_SKIP,bradley.SCREENING_NULL,bradley.SCREENING_ZERO,bradley.SCREENING_EMPTY

# PIT takes one --classPath per entry (like corpus.py), not a colon-joined string.
CLASSPATH_ARGS=(--classPath "$CLASSES" --classPath "$TESTS" --classPath "$RESOURCES")
for jar in "$RUNTIME"/*.jar; do
  CLASSPATH_ARGS+=(--classPath "$jar")
done

# Dogfood the application logic, not the mutation engine. Mutating the engine (frame, field, swap,
# chain, predicate, stream, screening, reactive, vararg, env) is self-referential: those classes are
# the base of every mutator, so a mutant there breaks the very harness PIT uses to run the other
# mutants (cascading RUN_ERROR). The leaf packages are pure data/logic whose tests never re-enter
# PIT, so a mutant there is a genuine, testable defect.
TARGET_PACKAGES='bradley.pit.baseline.*,bradley.pit.bytecode.*,bradley.pit.collect.*,bradley.pit.history.*,bradley.pit.identity.*,bradley.pit.report.*,bradley.pit.run.*,bradley.pit.scope.*'
TARGET_TESTS='bradley.pit.baseline.*Test,bradley.pit.bytecode.*Test,bradley.pit.collect.*Test,bradley.pit.history.*Test,bradley.pit.identity.*Test,bradley.pit.killrate.*Test,bradley.pit.report.*Test,bradley.pit.run.*Test,bradley.pit.scope.*Test'
# The test classes share their package with the production classes and sit on the classpath, so a
# bare package glob would mutate them too. Mutating a test helper to null throws an unexpected NPE
# (RUN_ERROR, not a clean kill) and a crashing minion poisons the siblings in its batch. Exclude the
# tests (and the one non-*Test test helper) from mutation.
EXCLUDED_CLASSES="$TARGET_TESTS,*Test\$*,bradley.pit.report.Json"

java -cp "$RUNTIME_CP" org.pitest.mutationtest.commandline.MutationCoverageReport \
  --reportDir "$REPORT" \
  --targetClasses "$TARGET_PACKAGES" \
  --targetTests "$TARGET_TESTS" \
  --excludedClasses "$EXCLUDED_CLASSES" \
  --sourceDirs src/main/java \
  --outputFormats bradley,XML \
  --timestampedReports false \
  --threads 8 \
  --mutators "$MUTATORS" \
  "${CLASSPATH_ARGS[@]}"

# Gate on regressions against the committed baseline: a mutant non-KILLED now that was KILLED (or
# absent) in the last known-good run fails the build, so a new or re-introduced survivor cannot
# ship unexamined. After a deliberate change to the operator set or leaf logic, regenerate the
# baseline by copying the fresh run: cp build/dogfood/baseline.jsonl docs/dogfood-baseline.jsonl
COMMITTED_BASELINE=docs/dogfood-baseline.jsonl
python3 scripts/dogfood_report.py "$BASELINE" "$COMMITTED_BASELINE"
