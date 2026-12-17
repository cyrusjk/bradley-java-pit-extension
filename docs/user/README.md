# Bradley user documentation

Bradley is a suite of PIT plugins: mutation mutators, annotation-driven policy, history and
incremental reuse, and reporting. The engine is PIT — Bradley plugs into it, it does not replace
it.

| Page | What it covers |
|---|---|
| [Getting started](getting-started.md) | What Bradley is for, how to add it to a project (Gradle plugin or PIT command line), and what a first run produces. |
| [How a run tests mutations](how-mutation-testing-works.md) | The mechanics behind the report: the coverage pass, one mutant at a time, covering-test selection, what each mutant record attributes, and why mutations are not applied all at once. |
| [Usage](usage.md) | The `bradley` feature parameters, the `bradley.toml` config file, annotations, exclusions, `--explain`, and the other features (`bradley-reuse`, `bradley-scope`, sets, profiles). |
| [Interpreting the report](interpreting-the-report.md) | The status taxonomy and remediation, the HTML report's tabs and sections, and the `baseline.jsonl` / `findings.jsonl` / `bradley.sarif` files. |

Related references: [`docs/annotations.md`](../annotations.md) (annotation design),
[`docs/mutators.md`](../mutators.md) (the full mutator table, generated),
[`docs/reporting.md`](../reporting.md) (the reporting/config design record), and
[`README.md`](../../README.md) (the capability table — what is shipped, partial or planned).
