/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares that specific mutations may survive at this test element (contract P7.2). Placed on a
 * test method or test class; when both are present, the method's annotation overrides the class's.
 * Test-code only — Bradley never requires this annotation in production classes.
 *
 * <p>An in-scope mutant's result — killed, survived, or timed out — leaves the run's totals and
 * belongs to the survivable report section; a kill never fails the run. {@link #mutators()}
 * optionally scopes the acknowledgement to specific operators (omitted means all operators; an
 * explicitly empty array means none — the annotation is inert and a warning is logged);
 * {@link #text()} carries a short note that contextualises — never replaces — the mutation's own
 * description.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.CLASS)
public @interface Survivable {

    /**
     * The operators this acknowledgement covers. Omitted = all operators; an explicitly empty
     * array = none (the annotation is inert and a warning is logged).
     *
     * @return the operator ids the acknowledgement covers
     */
    String[] mutators() default {};

    /**
     * A short contextual note.
     *
     * @return the note, or empty when absent
     */
    String text() default "";
}
