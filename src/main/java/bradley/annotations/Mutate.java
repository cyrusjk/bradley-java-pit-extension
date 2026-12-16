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
 * Narrows or widens the mutation operators applied to the code a test covers (contract P7.4,
 * <strong>experimental</strong>). Placed on a test class or test method; when both are present,
 * the method's annotation overrides the class's. Test-code only — Bradley never requires this
 * annotation in production classes.
 *
 * <p>{@link #operators()} names operators by id (as in {@code docs/operators.md}); an omitted or
 * explicitly empty array is inert (the explicit empty form logs a warning). {@link #scope()} is
 * {@link MutateScope#NARROW} by default: only the listed operators apply to the covered code.
 * {@link MutateScope#WIDEN} adds the listed operators to the run's configured set for the covered
 * code, including operators the configured engine did not generate mutations for.
 *
 * <p>The policy resolves per mutant from its covering tests; policies from overlapping tests
 * combine by union (contract P7.4, Invariant 3). Experimental: enable/disable with PIT's
 * {@code --features -bradley-scope} switch; feedback is being gathered before any ruling.
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.CLASS)
public @interface Mutate {

    /**
     * Operator ids (e.g. {@code MATH}, {@code bradley.SCREENING_ZERO}). Omitted or explicitly
     * empty = inert (the explicit empty form logs a warning).
     *
     * @return the operator ids to narrow or widen with
     */
    String[] operators() default {};

    /**
     * What {@code operators} does: narrow (default) or widen.
     *
     * @return the scope applied to the listed operators
     */
    MutateScope scope() default MutateScope.NARROW;
}
