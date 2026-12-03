#!/usr/bin/env bash
# The cheapest oracle in the suite: revert the implementation, keep the tests, and the tests must
# fail. Catches the whole class of tests that assert nothing.
#
#   check_revert.sh <path> [<path> ...]     e.g. check_revert.sh */src/main
# Exit: 0 tests failed as required, 1 tests still passed (no real test), 2 usage/precondition.
set -euo pipefail

[ $# -gt 0 ] || { echo "usage: $0 <main-source-path>..." >&2; exit 2; }
git rev-parse --git-dir >/dev/null 2>&1 || { echo "check_revert: not a git repo" >&2; exit 2; }

if [ -z "$(git status --porcelain -- "$@")" ]; then
  echo "check_revert: nothing to revert in $* — run this after S5, not before." >&2
  exit 2
fi

git stash push -q -- "$@"
restore() { git stash pop -q || echo "check_revert: WARNING — stash restore failed, run git stash list" >&2; }
trap restore EXIT

if ./gradlew test --console=plain >/tmp/check_revert.log 2>&1; then
  echo "check_revert: FAILED — tests pass without the implementation." >&2
  exit 1
fi
echo "check_revert: ok — removing the implementation made the tests fail."
