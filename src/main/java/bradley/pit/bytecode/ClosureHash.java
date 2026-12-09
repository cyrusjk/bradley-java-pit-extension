/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import java.util.function.Function;

/**
 * Computes a method's closure-aware content hash (P6.2): the enclosing method's canonical
 * instruction stream folded with the transitive content of everything it references. A change to a
 * referenced project method, or to a referenced dependency jar's bytes, changes the hash; a change
 * to an unreferenced method or an uninstantiated subtype does not.
 *
 * <p>The walk is bounded. Project classes are resolved through {@code projectClasses} and walked at
 * method granularity (recursively, so a transitive callee change propagates). Dependency classes are
 * resolved through {@code jarHash} and contribute their jar's content hash as a leaf — the walk does
 * not recurse into a jar's own transitive dependencies.
 */
public final class ClosureHash {

    private ClosureHash() {}

    /**
     * Computes the closure-aware content hash of a method.
     *
     * @param projectClasses resolves a project class name to its class bytes; returns {@code null}
     *     for any name that is not a project class (a dependency or unresolvable)
     * @param jarHash resolves a dependency class name to the content hash of the jar that contains
     *     it; returns {@code null} for any name it cannot place
     * @param className the enclosing class of the method to hash (a project class)
     * @param methodName the method's name
     * @param methodDesc the method's descriptor
     * @return the closure-aware content hash of the method
     */
    @SuppressWarnings("DoNotCallSuggester") // S1 skeleton: the throw is replaced by S5
    public static String compute(
            Function<String, byte[]> projectClasses,
            Function<String, String> jarHash,
            String className,
            String methodName,
            String methodDesc) {
        throw new UnsupportedOperationException("P6.2 S1 skeleton — compute() is S5");
    }
}
