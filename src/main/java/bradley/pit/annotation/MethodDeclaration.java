/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.LinkedHashMap;
import java.util.Map;

/** The declarations carried by one method (name + JVM descriptor), keyed by declaration type. */
public final class MethodDeclaration {

    private final String name;
    private final String descriptor;
    private final Map<Class<?>, Object> declarations;

    MethodDeclaration(String name, String descriptor) {
        this.name = name;
        this.descriptor = descriptor;
        this.declarations = new LinkedHashMap<>();
    }

    public String name() {
        return name;
    }

    /** The method's JVM descriptor, e.g. {@code "()V"} or {@code "(I)V"}. */
    public String descriptor() {
        return descriptor;
    }

    /** The typed declaration for {@code type}, or {@code null} when the method does not carry it. */
    @SuppressWarnings("unchecked")
    public <D> D declaration(Class<D> type) {
        return (D) declarations.get(type);
    }

    void put(AnnotationReader<?> reader, Object declaration) {
        declarations.put(reader.declarationType(), declaration);
    }
}
