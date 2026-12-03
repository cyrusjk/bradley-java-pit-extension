#!/usr/bin/env bash
# Fail unless the suite is RED for the expected reason. Used at S4: the tests must fail before
# any implementation exists, otherwise "green" later proves nothing.
#
#   check_red_first.sh --expect "some message" [-- command ...]
# Exit: 0 as expected (red, matching), 1 wrong (green, or red for another reason), 2 usage.
set -uo pipefail

expect=""
cmd=()
while [ $# -gt 0 ]; do
  case "$1" in
    --expect) expect="${2:-}"; shift 2 ;;
    --) shift; cmd=("$@"); break ;;
    *) echo "usage: $0 --expect <substring> [-- cmd...]" >&2; exit 2 ;;
  esac
done
[ -n "$expect" ] || { echo "usage: $0 --expect <substring> [-- cmd...]" >&2; exit 2; }
[ ${#cmd[@]} -gt 0 ] || cmd=(./gradlew test --console=plain)

out=$("${cmd[@]}" 2>&1)
rc=$?
if [ $rc -eq 0 ]; then
  echo "check_red_first: FAILED — suite passed before the implementation exists." >&2
  echo "  A test that passes on an empty implementation asserts nothing." >&2
  exit 1
fi
if ! grep -qF -- "$expect" <<<"$out"; then
  echo "check_red_first: FAILED — red, but not for the expected reason." >&2
  echo "  expected substring: $expect" >&2
  printf '%s\n' "$out" | tail -20 >&2
  exit 1
fi
echo "check_red_first: ok — red, and for the stated reason."
