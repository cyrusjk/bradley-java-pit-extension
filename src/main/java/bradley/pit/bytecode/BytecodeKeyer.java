/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import bradley.pit.identity.LambdaTargetIndex;
import bradley.pit.identity.MethodSource;
import bradley.pit.identity.MutantIdentity;
import bradley.pit.identity.MutantKey;
import bradley.pit.run.ClassPathIndex;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The keyer handed to the collector and the reuse engine: resolves a {@link MutationDetails} to its
 * method's closure-aware content hash (P6.2) and derives the content-addressed key. A change to a
 * transitively-referenced project method, a referenced dependency jar, a field owner, or a lambda
 * body changes the hash, so the mutant re-runs instead of reusing a stale verdict.
 *
 * <p>The closure hash is itself a SHA-256; {@code MutantIdentity.key} hashes it once more, which is
 * harmless — the key stays deterministic, rename-stable, and collision-resistant.
 */
public final class BytecodeKeyer implements Function<MutationDetails, MutantKey> {

    private final ClassPathIndex index;
    private final MutantIdentity identity;
    // One closure hash per method per keyer: a method's closure is fixed for a run, so every
    // mutant in the same method shares it (the closure walk is the dominant listener cost).
    private final Map<String, String> closures = new ConcurrentHashMap<>();
    private volatile LambdaTargetIndex lambdaTargets;

    public BytecodeKeyer(ClassPathIndex index, MutantIdentity identity) {
        this.index = index;
        this.identity = identity;
    }

    @Override
    public MutantKey apply(MutationDetails mutant) {
        Location location = mutant.getId().getLocation();
        String className = location.getClassName().asJavaName();
        String methodName = location.getMethodName();
        String methodDesc = location.getMethodDesc();
        String closure = closures.computeIfAbsent(
                className + "\u0000" + methodName + "\u0000" + methodDesc,
                cacheKey -> ClosureHash.compute(
                        index.getProjectClasses(),
                        index.getJarHash(),
                        index.getProjectClassNames(),
                        index.getRtaPolicy(),
                        className,
                        methodName,
                        methodDesc));
        MethodSource method = MethodSource.of(className, methodName, methodDesc, closure);
        return identity.key(method, mutant, lambdaTargets());
    }

    /** The constant-pool lambda/stream target index, scanned once from the project classes. */
    private LambdaTargetIndex lambdaTargets() {
        LambdaTargetIndex current = lambdaTargets;
        if (null == current) {
            synchronized (this) {
                current = lambdaTargets;
                if (null == current) {
                    current = LambdaTargetIndex.scan(
                            index.getProjectClasses(), index.getProjectClassNames());
                    lambdaTargets = current;
                }
            }
        }
        return current;
    }
}
