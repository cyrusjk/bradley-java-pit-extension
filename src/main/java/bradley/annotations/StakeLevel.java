/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.annotations;

/**
 * The significance of a test's outcome, in ascending order of severity. A test's level drives how
 * its findings are surfaced (contract P7.1):
 *
 * <ul>
 *   <li>{@link #IGNORABLE} — reported as ignored, excluded from the main stats;</li>
 *   <li>{@link #NORMAL} — a plain finding (the implicit default);</li>
 *   <li>{@link #IMPORTANT} — a top-of-report callout;</li>
 *   <li>{@link #CRITICAL} — fails the build, after all mutation tests complete.</li>
 * </ul>
 *
 * <p>Declaration order is the severity order, so {@link #compareTo} yields {@code IGNORABLE < NORMAL
 * < IMPORTANT < CRITICAL}.
 */
public enum StakeLevel {
    /** Reported as ignored, excluded from the main stats. */
    IGNORABLE,
    /** A plain finding (the implicit default). */
    NORMAL,
    /** A top-of-report callout. */
    IMPORTANT,
    /** Fails the build, after all mutation tests complete. */
    CRITICAL;
}
