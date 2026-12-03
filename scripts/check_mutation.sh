#!/usr/bin/env bash
# Acceptance oracle for generated tests: a test is accepted only if it kills a mutant and passes
# on unmutated code. Needs a running PIT, so it lands with P1.5.
echo "check_mutation: not implemented until P1.5 (needs a PIT run) — refusing to report success" >&2
exit 2
