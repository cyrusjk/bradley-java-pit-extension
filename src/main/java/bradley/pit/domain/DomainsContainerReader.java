/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.RawAnnotation;
import java.util.Set;

/**
 * Registers the {@code @Domains} repeatable container so the scanner visits its array (contract
 * P7.3). javac collapses N repeated {@code @Domain} occurrences into one {@code @Domains} container;
 * without a registered reader for the container, ASM skips it entirely and the nested occurrences
 * are never visited. This reader produces no declaration of its own — the nested {@code @Domain}s
 * are collected through the {@link DomainReader} via the scanner's nested-annotation path.
 */
public final class DomainsContainerReader implements AnnotationReader<Set<String>> {

    @Override
    public String descriptor() {
        return "Lbradley/annotations/Domains;";
    }

    @Override
    @SuppressWarnings("unchecked")
    public Class<Set<String>> declarationType() {
        return (Class<Set<String>>) (Class<?>) Set.class;
    }

    @Override
    public Set<String> read(RawAnnotation raw) {
        // The container carries no declaration of its own; the nested @Domain occurrences are
        // collected through the DomainReader via the scanner's nested-annotation path. This
        // reader exists only so the scanner visits the container's array.
        return Set.of();
    }
}