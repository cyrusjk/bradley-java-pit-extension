/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.RawAnnotation;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Reads {@code @Domain} occurrences into their domain-name sets (contract P7.3). A single
 * occurrence is read directly; javac collapses N repeated occurrences into one {@code @Domains}
 * container whose {@code value} is a nested array — the scanner's nested-annotation path collects
 * each nested occurrence through this same reader, so both forms yield one {@code Set<String>}
 * per {@code @Domain}.
 */
public final class DomainReader implements AnnotationReader<Set<String>> {

    @Override
    public String descriptor() {
        return "Lbradley/annotations/Domain;";
    }

    @Override
    @SuppressWarnings("unchecked")
    public Class<Set<String>> declarationType() {
        return (Class<Set<String>>) (Class<?>) Set.class;
    }

    @Override
    public Set<String> read(RawAnnotation raw) {
        Set<String> names = new LinkedHashSet<>();
        String value = raw.string("value");
        if (null != value && !value.isEmpty()) {
            names.add(value);
        }
        return names;
    }
}