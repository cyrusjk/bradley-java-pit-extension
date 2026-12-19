/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.domain;

import bradley.pit.annotation.AnnotationScanner;
import bradley.pit.annotation.ScannedClass;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads the package-level {@code @Domain} declarations from {@code package-info.class} (contract
 * P7.3). A package annotation lands in {@code package-info.class} as a class-level annotation, read
 * identically to a class-level annotation on any test class (probe-verified 2026-12-12). The
 * package name is the class name's package portion ({@code com.example.Foo} → {@code com.example});
 * the {@code package-info} class name is that package plus {@code .package-info}.
 */
public final class DomainPackageReader {

    private static final AnnotationScanner SCANNER = AnnotationScanner.of(new DomainReader());

    private final Function<String, byte[]> classBytes;

    public DomainPackageReader(Function<String, byte[]> classBytes) {
        this.classBytes = classBytes;
    }

    /**
     * The package-level domain set for {@code packageName}, or an empty set when the package
     * carries no {@code @Domain} (or no {@code package-info.class} is reachable).
     */
    @SuppressWarnings("unchecked")
    public Set<String> read(String packageName) {
        byte[] bytes = classBytes.apply(packageName + ".package-info");
        if (null == bytes) {
            return new LinkedHashSet<>();
        }
        ScannedClass scanned = SCANNER.scan(bytes);
        Set<String> names = new LinkedHashSet<>();
        for (Object domainSet : scanned.classLevelAll(Set.class)) {
            names.addAll((Set<String>) domainSet);
        }
        return names;
    }
}