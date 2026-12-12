/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.Disposition;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.annotation.TestAnnotationHandler;
import java.util.List;

/**
 * {@code @Survivable}'s handler in the annotation pipeline: the effective acknowledgement scope per
 * test method (delegating to {@link SurvivableResolver#declaration} for method-over-class and the
 * empty/omitted convention), and the per-result acknowledgement effect — emitted when any owning
 * test's scope covers the mutant's operator. The effect is the fact; the exclusion conclusion is
 * derived by consumers downstream.
 */
public final class SurvivableHandler implements TestAnnotationHandler<SurvivableDeclaration> {

    private static final SurvivableReader READER = new SurvivableReader();

    @Override
    public AnnotationReader<SurvivableDeclaration> reader() {
        return READER;
    }

    @Override
    public SurvivableDeclaration effective(
            ScannedClass classDeclarations, String className, String methodName, String paramDescriptor) {
        return SurvivableResolver.declaration(classDeclarations, methodName, paramDescriptor);
    }

    @Override
    public void decide(
            List<SurvivableDeclaration> effectiveDeclarations,
            String operator,
            Disposition disposition) {
        for (SurvivableDeclaration declaration : effectiveDeclarations) {
            if (SurvivableResolver.covers(declaration, operator)) {
                disposition.add(SurvivableAcknowledgement.INSTANCE);
                return;
            }
        }
    }
}