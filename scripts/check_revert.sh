#!/usr/bin/env bash
# The cheapest oracle in the suite: remove the implementation, keep the tests, and the tests must
# fail. Catches the class of test that asserts nothing.
#
# Known limit: this proves nothing for a *new* type, because removing the class breaks compilation
# rather than the assertions — that case reports inconclusive and must be graded by check_mutation.
# It works when an existing body gains behaviour: the signature survives, the tests must notice.
#
#   check_revert.sh <path> [<path> ...]     e.g. check_revert.sh '*/src/main'
# Exit: 0 tests failed as required, 1 tests still passed, 2 usage/precondition/inconclusive.
set -euo pipefail

[ $# -gt 0 ] || { echo "usage: $0 <main-source-path>..." >&2; exit 2; }
git rev-parse --git-dir >/dev/null 2>&1 || { echo "check_revert: not a git repo" >&2; exit 2; }

if [ -z "$(git status --porcelain -- "$@")" ]; then
  echo "check_revert: nothing to revert in $* — run this after S5, not before." >&2
  exit 2
fi

git stash push -q -u -- "$@"
restore() { git stash pop -q || echo "check_revert: WARNING — stash restore failed, run git stash list" >&2; }
trap restore EXIT

if ./gradlew test --console=plain >/tmp/check_revert.log 2>&1; then
  echo "check_revert: FAILED — tests pass without the implementation." >&2
  exit 1
fi

if grep -qE "compileJava FAILED|cannot find symbol|error: package .* does not exist" /tmp/check_revert.log; then
  echo "check_revert: INCONCLUSIVE — removing the implementation broke compilation, so the tests" >&2
  echo "  were never executed. This gate cannot grade a new type; use check_mutation for that." >&2
  exit 2
fi

echo "check_revert: ok — with the implementation gone, the tests failed on their assertions."
