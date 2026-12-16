/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.annotations;

import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Names a capability a test element covers (contract P7.3) — DB access, payments, service,
 * critical, or any project-specific name. Placed on a test package, test class, or test method;
 * multiple domains may apply to one element (repeatable). Test-code only — Bradley never requires
 * this annotation in production classes.
 *
 * <p>The annotation is a <em>grouping fact</em>, not a control: it labels the results the owning
 * tests produce so the reporting layer can group per domain. It does not scope discovery, narrow
 * operators, or exclude mutants. An element carrying no {@code @Domain} contributes no label; a
 * mutant result's domains are the union of its owning tests' domain sets. A per-domain fail
 * threshold is a config-policy concern ({@code domainFailThreshold}), not an annotation member.
 */
@Repeatable(Domains.class)
@Target({ElementType.PACKAGE, ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.CLASS)
public @interface Domain {

    /**
     * The capability name. An open string — Bradley does not enumerate domains.
     *
     * @return the capability label
     */
    String value();
}