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
 * Declares the significance of a test's outcome (contract P7.1). Placed on a test method or test
 * class; when both are present, the method's annotation overrides the class's. Test-code only —
 * Bradley never requires this annotation in production classes.
 *
 * <p>{@link #level()} is the significance; {@link #mutators()} optionally scopes that level to
 * specific mutation operators (an empty array means "all operators"); {@link #text()} carries a
 * short note that contextualises — never replaces — the mutation's own description.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.CLASS)
public @interface Stake {

    /** The significance level. Defaults to {@link StakeLevel#NORMAL}. */
    StakeLevel level() default StakeLevel.NORMAL;

    /** The operators this level applies to; empty means all. */
    String[] mutators() default {};

    /** A short contextual note. */
    String text() default "";
}
