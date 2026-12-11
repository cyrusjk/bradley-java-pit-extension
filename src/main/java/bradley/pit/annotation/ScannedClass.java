/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One test class's Bradley declarations: class-level values, plus one entry per method. */
public final class ScannedClass {

    private final Map<Class<?>, Object> classLevel;
    private final List<MethodDeclaration> methods;

    ScannedClass() {
        this.classLevel = new LinkedHashMap<>();
        this.methods = new ArrayList<>();
    }

    /** The class-level declaration for {@code type}, or {@code null} when the class does not carry it. */
    @SuppressWarnings("unchecked")
    public <D> D classLevel(Class<D> type) {
        return (D) classLevel.get(type);
    }

    /** Every method, in declaration order. */
    public List<MethodDeclaration> methods() {
        return List.copyOf(methods);
    }

    void putClassLevel(AnnotationReader<?> reader, Object declaration) {
        classLevel.put(reader.declarationType(), declaration);
    }

    MethodDeclaration newMethod(String name, String descriptor) {
        MethodDeclaration method = new MethodDeclaration(name, descriptor);
        methods.add(method);
        return method;
    }
}
