/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

/**
 * Reads one Bradley annotation type from test bytecode into its typed declaration. Implemented in
 * the annotation's own package ({@code StakeReader} in {@code bradley.pit.stake},
 * {@code SurvivableReader} in {@code bradley.pit.survivable}), so the scanner stays
 * annotation-agnostic and a new annotation adds a reader beside its handler, not a new visitor.
 */
public interface AnnotationReader<D> {

    /** The annotation's JVM type descriptor, e.g. {@code "Lbradley/annotations/Stake;"}. */
    String descriptor();

    /** The declaration type this reader produces, used as the scan's map key. */
    Class<D> declarationType();

    /**
     * Maps one occurrence's raw members to its typed declaration — the declared fact, uninterpreted
     * (no warning, no method-over-class resolution; those belong to the consumer).
     */
    D read(RawAnnotation raw);
}
