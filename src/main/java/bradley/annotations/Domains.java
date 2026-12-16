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
 * The repeatable container for {@link Domain} (contract P7.3). Multiple {@code @Domain}
 * annotations on one element are collected into this container by javac; Bradley reads each
 * occurrence's {@code value} independently.
 */
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.CLASS)
public @interface Domains {

    /**
     * The repeated {@link Domain} occurrences.
     *
     * @return the domain annotations on the element
     */
    Domain[] value();
}