/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.Disposition;
import bradley.pit.annotation.RawAnnotation;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.annotation.TestAnnotationHandler;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code @Domain}'s handler in the annotation pipeline: the effective domain set per test method
 * (delegating to {@link DomainResolver#declaration} for method-over-class and the package union),
 * and the per-result grouping effect — the union of the owning tests' domain sets, emitted when any
 * owning test carries a non-empty domain. The effect is the fact; the per-domain grouping and the
 * fail threshold are derived by consumers downstream.
 *
 * <p>The package-level domains are read from {@code package-info.class} through the
 * {@link DomainPackageReader}, keyed by the test class's package portion (the class name is supplied
 * by the coordinator).
 */
@Slf4j
public final class DomainHandler implements TestAnnotationHandler<Set<String>> {

    private final DomainPackageReader packageReader;

    /**
     * @param packageReader reads the package-level domain set from {@code package-info.class}
     */
    public DomainHandler(DomainPackageReader packageReader) {
        this.packageReader = packageReader;
    }

    @Override
    public AnnotationReader<Set<String>> reader() {
        return new DomainReader();
    }

    @Override
    public List<AnnotationReader<?>> additionalReaders() {
        return List.of(new DomainsContainerReader());
    }

    @Override
    public Set<String> effective(
            ScannedClass classDeclarations, String className, String methodName, String paramDescriptor) {
        int lastDot = className.lastIndexOf('.');
        String packageName = lastDot < 0 ? "" : className.substring(0, lastDot);
        Set<String> packageDomains = packageReader.read(packageName);
        Set<String> domains =
                DomainResolver.declaration(classDeclarations, methodName, paramDescriptor, packageDomains);
        log.debug("Domain union for {}#{}: {}", className, methodName, domains);
        return domains;
    }

    @Override
    public void decide(
            List<Set<String>> effectiveDeclarations, String operator, Disposition disposition) {
        Set<String> union = new LinkedHashSet<>();
        for (Set<String> domains : effectiveDeclarations) {
            union.addAll(domains);
        }
        if (!union.isEmpty()) {
            disposition.add(new DomainEffect(union));
        }
    }
}