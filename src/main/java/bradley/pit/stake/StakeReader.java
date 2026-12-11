/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.annotations.StakeLevel;
import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.RawAnnotation;
import java.util.List;
import java.util.Set;

/** Reads one {@code @Stake} occurrence into its {@link StakeDeclaration} (contract P7.1). */
public final class StakeReader implements AnnotationReader<StakeDeclaration> {

    @Override
    public String descriptor() {
        return "Lbradley/annotations/Stake;";
    }

    @Override
    public Class<StakeDeclaration> declarationType() {
        return StakeDeclaration.class;
    }

    @Override
    public StakeDeclaration read(RawAnnotation raw) {
        StakeLevel level =
                raw.has("level") ? StakeLevel.valueOf(raw.string("level")) : StakeLevel.NORMAL;
        String text = raw.string("text");
        String[] mutators = raw.strings("mutators");
        Set<String> names = null == mutators ? Set.of() : Set.copyOf(List.of(mutators));
        return new StakeDeclaration(level, null != mutators, names, null == text ? "" : text);
    }
}
