/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.RawAnnotation;
import java.util.List;
import java.util.Set;

/** Reads one {@code @Survivable} occurrence into its {@link SurvivableDeclaration} (contract P7.2). */
public final class SurvivableReader implements AnnotationReader<SurvivableDeclaration> {

    @Override
    public String descriptor() {
        return "Lbradley/annotations/Survivable;";
    }

    @Override
    public Class<SurvivableDeclaration> declarationType() {
        return SurvivableDeclaration.class;
    }

    @Override
    public SurvivableDeclaration read(RawAnnotation raw) {
        String[] mutators = raw.strings("mutators");
        Set<String> names = null == mutators ? Set.of() : Set.copyOf(List.of(mutators));
        String text = raw.string("text");
        return new SurvivableDeclaration(null != mutators, names, null == text ? "" : text);
    }
}
