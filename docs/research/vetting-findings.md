# Mutator vetting findings

Running register of what the vetting work (`mutator-vetting.md`) finds: shortcomings and feature opportunities, appended per card.

## Shortcomings

- **`OperatorTable` exposes no list accessor.** The vetting harness needs the 35 Bradley mutator ids; `bradley.pit.OperatorTable` only renders `docs/mutators.md` via its `main`, so `scripts/eval_external.py --mutator-set bradley-all` parses the generated markdown table instead of asking the code. Works because `:checkOperatorTable` keeps the table in sync, but any non-Java consumer has to scrape prose. Fix: a small static `OperatorTable.ids()` (or a generated plain-text/JSON ids file) for harnesses.
- **The vetting plan names one `run.json` per scope directory while two mutator sets write into that directory.** `mutator-vetting.md` §3 fixes `runs/<project>/<scope>/{(bradley-all|pit-defaults).xml,.jsonl,run.json}`, which collides when both sets run in the same scope. Implemented in `scripts/vet_run.py` as `run.json` holding `{"runs": {"<set>[-<tag>]": {…summary…}}}` so resume can check each set independently. Fix: clarify the plan's path sentence to name the per-set keying.

## Feature opportunities
