# core

PIT-free. `./gradlew :core:assertNoPitDependency` fails if a PIT type ever appears on its runtime
classpath, and the guard is proven by planting one.

Landed: `FrameModel` (operand-stack view behind probes that return empty rather than throw) and
`TypeHierarchy` (assignability, asked of the adapter because `core` cannot resolve classes).

Pending: the `Operator`/`Rewrite` algebra. Deliberately deferred to P1.5 — the emitter decides what a
rewrite must carry (a removal is not the same shape as a call substitution), and inventing that shape
before the first real operator exists would be a guess the operator then has to work around.
