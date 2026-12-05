#!/usr/bin/env bash
# Compare a captured mutant list against the committed one. Captures are sorted text, so the diff
# reads as a change in what the tool produces.
#
#   check_corpus.sh <expected.txt> <actual.txt>
set -euo pipefail
[ $# -eq 2 ] || { echo "usage: $0 <expected> <actual>" >&2; exit 2; }
[ -s "$1" ] || { echo "check_corpus: FAILED — expected baseline is empty ($1)" >&2; exit 1; }
[ -s "$2" ] || { echo "check_corpus: FAILED — captured baseline is empty ($2)" >&2; exit 1; }
if diff -u <(sort "$1") <(sort "$2"); then
  echo "check_corpus: ok — identical to the captured baseline."
else
  echo "check_corpus: FAILED — mutant list changed. Explain it in the evidence block or fix it." >&2
  exit 1
fi
