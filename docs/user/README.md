# Bradley user documentation

Bradley is a suite of PIT plugins: mutation operators, annotation-driven policy, history and
incremental reuse, and reporting. The engine is PIT — Bradley plugs into it, it does not replace
it.

| Page | What it covers |
|---|---|
| [Getting started](getting-started.md) | What Bradley is for, how to add it to a project (Gradle plugin or PIT command line), and what a first run produces. |
| [Usage](usage.md) | The `bradley` feature parameters, the `bradley.toml` config file, annotations, exclusions, `--explain`, and the other features (`bradley-reuse`, `bradley-scope`, sets, profiles). |
| [Interpreting the report](interpreting-the-report.md) | The status taxonomy and remediation, the HTML report's tabs and sections, and the `baseline.jsonl` / `findings.jsonl` / `bradley.sarif` files. |

Related references: [`docs/annotations.md`](../annotations.md) (annotation design),
[`docs/operators.md`](../operators.md) (the full operator list, generated),
[`docs/reporting.md`](../reporting.md) (the reporting/config design record), and
[`README.md`](../../README.md) (the capability table — what is shipped, partial or planned).
