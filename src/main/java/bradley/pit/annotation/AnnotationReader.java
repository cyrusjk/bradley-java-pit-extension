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
 *
 * @param <D> the annotation's typed declaration
 */
public interface AnnotationReader<D> {

    /**
     * The annotation's JVM type descriptor, e.g. {@code "Lbradley/annotations/Stake;"}.
     *
     * @return the JVM type descriptor
     */
    String descriptor();

    /**
     * The declaration type this reader produces, used as the scan's map key.
     *
     * @return the declaration class
     */
    Class<D> declarationType();

    /**
     * Maps one occurrence's raw members to its typed declaration — the declared fact, uninterpreted
     * (no warning, no method-over-class resolution; those belong to the consumer).
     *
     * @param raw the raw member values collected from bytecode
     * @return the typed declaration
     */
    D read(RawAnnotation raw);
}
