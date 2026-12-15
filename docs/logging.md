# Logging — convention and critical flow points

Bradley logs through the SLF4J facade; Lombok's `@Slf4j` generates the `log` field on each
logging class. Logger names are the `bradley.pit.*` class names. The plugin ships the facade
only — the host JVM supplies the binding (none found → SLF4J's documented NOP default), so a
run that wants the console diagnostics puts a binding on PIT's classpath.

## Level convention

Matching PIT's own pattern:

| Level | Use |
|---|---|
| INFO | Major milestones |
| DEBUG | Detailed flow — what Bradley is doing and when, for a user debugging a run |
| WARNING | Recoverable issues — a wrong or ambiguous annotation, an unreadable resource |

The DEBUG channel is for the operator, not for the developer: it stays out of a default run
and appears only when the user enables verbose logging. With the `slf4j-jdk14` bridge, SLF4J
DEBUG maps to JUL FINE — raise the `bradley.pit` logger level to FINE to see the flow.

## Message style

Parameterized messages only — `{}` placeholders, never string concatenation, so a disabled
level costs nothing beyond the argument evaluation.

## Critical flow points

The flow points below are logged at DEBUG. They answer "what and when is Bradley doing" for a
run the user is trying to understand.

| Flow point | Class | Logged |
|---|---|---|
| Run lifecycle | `bradley.pit.run.CollectorListenerFactory` | thread count and report directory at start; mutant count at end; report path before the write |
| Config load | `bradley.pit.report.ReportConfig` | the loaded file and the explicit keys it validated |
| Report write | `bradley.pit.report.ReportWriter` | the enabled report sections |
| Delta log append | `bradley.pit.history.DeltaLog` | the history log path and the config hash |
| Reuse decisions | `bradley.pit.reuse.ReuseHistory` | the per-mutant reuse verdict (reused status, or re-run); the verification sample size at close |
| `@Survivable` resolution | `bradley.pit.survivable.SurvivableResolver` | the element and its mutator scope (or `none`) |
| `@Stake` resolution | `bradley.pit.stake.StakeHandler` | the element and its resolved level (or `none`) |
| `@Domain` grouping | `bradley.pit.domain.DomainHandler` | the element and its domain union |

Generation-time skip reasons (why a mutant was *not* produced) stay on the WARNING channel —
`AbstractFrameMutator.warnSkipped()` and the per-operator warnings — they are not flow detail.

---

*Related:* `reporting.md §2` (observability of a mutation scenario), contract `P3.2.md`
(the explain surface — the per-mutant provenance channel for "why did this survive").
