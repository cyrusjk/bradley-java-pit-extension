#!/usr/bin/env bash
# The tool on its own suite: run Bradley's mutators over Bradley's own operators and report the
# kill rate. A survivor here means a Bradley operator whose own tests do not detect the mutation.
set -euo pipefail
cd "$(dirname "$0")/.."

JAVA_HOME="${JAVA_HOME:-$HOME/.jdks/jdk-25.0.5.1+2}"
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

./gradlew compileJava compileTestJava preparePitestRuntime --quiet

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

java -cp "$RUNTIME_CP" org.pitest.mutationtest.commandline.MutationCoverageReport \
  --reportDir "$REPORT" \
  --targetClasses 'bradley.pit.*' \
  --targetTests 'bradley.pit.*Test' \
  --excludedTestClasses 'bradley.pit.reactive.SwapMapAkkaMutatorTest,bradley.pit.reactive.SwapMapMutatorTest,bradley.pit.screening.ScreeningMutatorTest' \
  --sourceDirs src/main/java \
  --outputFormats bradley,XML \
  --timestampedReports false \
  --threads 8 \
  --mutators "$MUTATORS" \
  "${CLASSPATH_ARGS[@]}"

python3 scripts/dogfood_report.py "$BASELINE"
