/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.List;

/**
 * One annotation's interpretation, implemented in the annotation's own package ({@code StakeHandler}
 * in {@code bradley.pit.stake}). The coordinator dispatches to it uniformly and carries no annotation
 * knowledge itself: {@link #effective} resolves a test method's declaration (method-over-class and
 * the annotation's own convention), {@link #decide} turns the owning tests' declarations into
 * per-result effects in the {@link Disposition}.
 */
public interface TestAnnotationHandler<D> {

    /** The reader that discovers this annotation's declarations during the scan. */
    AnnotationReader<D> reader();

    /**
     * Additional readers the annotation needs registered beside its own — e.g. a repeatable
     * annotation's container ({@code @Domains}), which the scanner must visit so the nested
     * occurrences are collected (contract P7.3). Empty by default.
     */
    default List<AnnotationReader<?>> additionalReaders() {
        return List.of();
    }

    /**
     * The effective declaration for a test method — method-over-class plus the annotation's
     * empty/omitted convention — or {@code null} when the element carries no effective declaration
     * (e.g. the explicitly-empty form, which is warned about and treated as absent). The class name
     * is supplied so a handler can read sibling bytecode (e.g. {@code package-info.class} for a
     * package-level annotation, contract P7.3).
     */
    D effective(ScannedClass classDeclarations, String className, String methodName, String paramDescriptor);

    /**
     * Emits this annotation's effect(s) for one mutant result, given the effective declarations of
     * the result's owning tests. Aggregation is the handler's (max stake, any acknowledgement).
     */
    void decide(List<D> effectiveDeclarations, String operator, Disposition disposition);
}
