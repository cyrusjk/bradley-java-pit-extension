/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.annotations;

/**
 * What {@link Mutate#operators()} does to the operators on the code a test covers (contract P7.4):
 *
 * <ul>
 *   <li>{@link #NARROW} — only the listed operators apply (the default);</li>
 *   <li>{@link #WIDEN} — the listed operators are added to the run's configured operator set.</li>
 * </ul>
 */
public enum MutateScope {
    /** Only the listed operators apply (the default). */
    NARROW,
    /** The listed operators are added to the run's configured operator set. */
    WIDEN
}
