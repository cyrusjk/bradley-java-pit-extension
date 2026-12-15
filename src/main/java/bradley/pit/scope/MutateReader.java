/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import bradley.annotations.MutateScope;
import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.RawAnnotation;
import java.util.LinkedHashSet;
import java.util.Set;

/** Reads one {@code @Mutate} occurrence into its {@link MutateDeclaration} (contract P7.4). */
public final class MutateReader implements AnnotationReader<MutateDeclaration> {

    @Override
    public String descriptor() {
        return "Lbradley/annotations/Mutate;";
    }

    @Override
    public Class<MutateDeclaration> declarationType() {
        return MutateDeclaration.class;
    }

    @Override
    public MutateDeclaration read(RawAnnotation raw) {
        String scopeName = raw.has("scope") ? raw.string("scope") : null;
        MutateScope scope = null == scopeName ? MutateScope.NARROW : MutateScope.valueOf(scopeName);
        String[] operators = raw.strings("operators");
        Set<String> names = new LinkedHashSet<>();
        if (null != operators) {
            for (String operator : operators) {
                if (null != operator && !operator.isEmpty()) {
                    names.add(operator);
                }
            }
        }
        return new MutateDeclaration(null != operators, names, scope);
    }
}
