# core

PIT-free. `FrameModel` (DESIGN C2), the verifier wrapper, and the `Operator` algebra land here in
P1.2/P1.3. `./gradlew :core:assertNoPitDependency` fails if a PIT type ever appears on its runtime
classpath.
