/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.Disposition;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.annotation.TestAnnotationHandler;
import bradley.pit.domain.DomainPackageReader;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * {@code @Survivable}'s handler in the annotation pipeline: the effective acknowledgement scope per
 * test method (delegating to {@link SurvivableResolver#declaration} for method-over-class and the
 * empty/omitted convention), and the per-result acknowledgement effect — emitted when any owning
 * test's scope covers the mutant's operator, carrying the declaring element, the author's text and
 * the element's {@code @Domain} labels (contract P8.1). The effect is the fact; the exclusion
 * conclusion is derived by consumers downstream.
 */
public final class SurvivableHandler implements TestAnnotationHandler<SurvivableDeclaration> {

    private static final SurvivableReader READER = new SurvivableReader();

    private final DomainPackageReader packageReader;

    /** A handler with no package-level domains (unit use of the handler alone). */
    public SurvivableHandler() {
        this(new DomainPackageReader(name -> null));
    }

    public SurvivableHandler(DomainPackageReader packageReader) {
        this.packageReader = Objects.requireNonNull(packageReader, "packageReader");
    }

    @Override
    public AnnotationReader<SurvivableDeclaration> reader() {
        return READER;
    }

    @Override
    public SurvivableDeclaration effective(
            ScannedClass classDeclarations, String className, String methodName, String paramDescriptor) {
        Set<String> packageDomains = packageReader.read(packageOf(className));
        return SurvivableResolver.declaration(
                classDeclarations, className, methodName, paramDescriptor, packageDomains);
    }

    @Override
    public void decide(
            List<SurvivableDeclaration> effectiveDeclarations,
            String operator,
            Disposition disposition) {
        for (SurvivableDeclaration declaration : effectiveDeclarations) {
            if (SurvivableResolver.covers(declaration, operator)) {
                disposition.add(new SurvivableAcknowledgement(
                        declaration.getElement(), declaration.getText(), declaration.getDomains()));
                return;
            }
        }
    }

    private static String packageOf(String className) {
        int lastDot = className.lastIndexOf('.');
        return lastDot < 0 ? "" : className.substring(0, lastDot);
    }
}
