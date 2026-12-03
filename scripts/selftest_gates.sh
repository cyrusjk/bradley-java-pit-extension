#!/usr/bin/env bash
# Every guard in this repository is run against a planted violation and must produce the exit code it
# claims. A check that has never been seen to fail is a check nobody can trust.
#
#   selftest_gates.sh
# Exit: 0 all guards behaved, 1 at least one did not, 2 usage.
set -uo pipefail
cd "$(dirname "$0")/.." || exit 2

pass=0
fail=0

# expect <name> <expected-exit> <cmd...>
expect() {
  local name="$1" want="$2"; shift 2
  "$@" >/tmp/gate.out 2>&1
  local got=$?
  if [ "$got" = "$want" ]; then
    pass=$((pass + 1)); printf 'ok    %-42s exit %s\n' "$name" "$got"
  else
    fail=$((fail + 1)); printf 'FAIL  %-42s exit %s, wanted %s\n' "$name" "$got" "$want"
    sed 's/^/        /' /tmp/gate.out | tail -4
  fi
}

oracle=scripts/fixtures/oracle
expect "check_oracle: planted annotation, no oracle" 1 \
  python3 scripts/check_oracle.py "$oracle/BadTest.java"
expect "check_oracle: a test that states its oracle" 0 \
  python3 scripts/check_oracle.py "$oracle/GoodTest.java"
expect "check_oracle: a path that matches nothing" 2 \
  python3 scripts/check_oracle.py "$oracle/does-not-exist"

expect "check_red_first: suite passes" 1 \
  bash scripts/check_red_first.sh --expect "boom" -- bash -c 'exit 0'
expect "check_red_first: red for the right reason" 0 \
  bash scripts/check_red_first.sh --expect "boom" -- bash -c 'echo boom >&2; exit 3'
expect "check_red_first: red for another reason" 1 \
  bash scripts/check_red_first.sh --expect "boom" -- bash -c 'echo other >&2; exit 3'

expect "check_corpus: identical lists" 0 \
  bash scripts/check_corpus.sh "$oracle/../corpus/expected.txt" "$oracle/../corpus/expected.txt"
expect "check_corpus: a drifted line" 1 \
  bash scripts/check_corpus.sh "$oracle/../corpus/expected.txt" "$oracle/../corpus/drifted.txt"

# A path with no uncommitted change: the gate must refuse, not silently pass.
expect "check_revert: nothing to revert" 2 \
  bash scripts/check_revert.sh 'scripts/fixtures/corpus/expected.txt'
expect "check_contract: untagged trap" 1 \
  python3 scripts/check_contract.py "$oracle/../contracts-bad/Untagged.md" 2>/dev/null

expect "check_mutation: a test that kills a mutant" 0 \
  python3 scripts/check_mutation.py fixture-modern heaviestIsTheMostExpensiveLine
expect "check_mutation: a test that kills nothing" 1 \
  python3 scripts/check_mutation.py fixture-modern noSuchTestMethod
expect "check_dogfood: unimplemented must not pass" 2 bash scripts/check_dogfood.sh

echo "selftest_gates: $pass ok, $fail failed"
[ "$fail" -eq 0 ]
