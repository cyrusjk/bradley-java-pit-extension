/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.MethodDeclaration;
import bradley.pit.annotation.ScannedClass;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Reads {@code @Domain} from test bytecode and resolves the effective domain set for a test method
 * (contract P7.3). The annotation is a grouping fact, not a control: the resolver attaches domain
 * labels, it does not scope discovery or narrow operators. A method carrying its own domains
 * overrides the class-level ones; the package-level domains (read from {@code package-info.class}
 * by {@link DomainPackageReader}) union with the class's own. An empty domain name is inert
 * (filtered, never grouped). The bytecode scan is the shared {@link AnnotationScanner}; this class
 * is the {@code @Domain} interpretation library the {@link DomainHandler} delegates to.
 */
public final class DomainResolver {

    private DomainResolver() {}

    /**
     * The effective domain set for a test method — the union of the package-level domains and the
     * class-level domains, overridden by the method's own domains when it carries any non-empty set.
     * Empty when no element carries a non-empty domain.
     *
     * @param packageDomains the package-level domains (from {@code package-info.class}), or empty
     */
    public static Set<String> declaration(
            ScannedClass scanned,
            String methodName,
            String paramDescriptor,
            Set<String> packageDomains) {
        Set<String> methodDomains = methodDomains(scanned, methodName, paramDescriptor);
        if (null != methodDomains) {
            Set<String> effective = new LinkedHashSet<>(packageDomains);
            effective.addAll(methodDomains);
            return effective;
        }
        return classElementDomains(scanned, packageDomains);
    }

    /**
     * The domain labels a test class element carries: the package-level domains unioned with the
     * class-level ones. A method-level override does not alter the class element (contract P8.1).
     *
     * @param packageDomains the package-level domains (from {@code package-info.class}), or empty
     */
    @SuppressWarnings("unchecked")
    public static Set<String> classElementDomains(
            ScannedClass scanned, Set<String> packageDomains) {
        Set<String> effective = new LinkedHashSet<>(packageDomains);
        for (Object domainSet : scanned.classLevelAll(Set.class)) {
            effective.addAll((Set<String>) domainSet);
        }
        return effective;
    }

    /**
     * The method-level domain set, or {@code null} when the method carries no non-empty domain
     * (the override does not fire). Disambiguates overloads by {@code paramDescriptor}.
     */
    @SuppressWarnings("unchecked")
    private static Set<String> methodDomains(
            ScannedClass scanned, String methodName, String paramDescriptor) {
        Set<String> names = null;
        int matches = 0;
        for (MethodDeclaration method : scanned.getMethods()) {
            if (!methodName.equals(method.getName())) {
                continue;
            }
            if (null != paramDescriptor && !method.getDescriptor().startsWith(paramDescriptor)) {
                continue;
            }
            matches++;
            for (Object methodNames : method.declarations(Set.class)) {
                names = null == names ? new LinkedHashSet<>() : names;
                names.addAll((Set<String>) methodNames);
            }
        }
        return matches == 1 ? names : null;
    }
}
