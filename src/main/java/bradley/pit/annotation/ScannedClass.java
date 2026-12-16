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
    private final Map<Class<?>, List<Object>> classLevelLists;
    private final List<MethodDeclaration> methods;

    ScannedClass() {
        this.classLevel = new LinkedHashMap<>();
        this.classLevelLists = new LinkedHashMap<>();
        this.methods = new ArrayList<>();
    }

    /**
     * The class-level declaration for {@code type}, or {@code null} when the class does not carry
     * it.
     *
     * @param type the declaration type
     * @param <D> the declaration type
     * @return the declaration, or {@code null}
     */
    @SuppressWarnings("unchecked")
    public <D> D classLevel(Class<D> type) {
        return (D) classLevel.get(type);
    }

    /**
     * Every class-level declaration of {@code type}, in bytecode order — for a repeatable
     * annotation whose occurrences javac collapses into one container (contract P7.3). Returns the
     * single class-level value (if any) plus any list values, so a non-repeatable annotation's
     * class-level declaration is also visible through this seam.
     *
     * @param type the declaration type
     * @param <D> the declaration type
     * @return the declarations, empty when none
     */
    @SuppressWarnings("unchecked")
    public <D> List<D> classLevelAll(Class<D> type) {
        List<D> result = new ArrayList<>();
        Object single = classLevel.get(type);
        if (null != single) {
            result.add((D) single);
        }
        List<Object> values = classLevelLists.get(type);
        if (null != values) {
            for (Object value : values) {
                result.add((D) value);
            }
        }
        return result;
    }

    /**
     * Every method, in declaration order.
     *
     * @return the methods
     */
    public List<MethodDeclaration> getMethods() {
        return List.copyOf(methods);
    }

    void putClassLevel(AnnotationReader<?> reader, Object declaration) {
        classLevel.put(reader.declarationType(), declaration);
    }

    void addClassLevel(AnnotationReader<?> reader, Object declaration) {
        classLevelLists
                .computeIfAbsent(reader.declarationType(), t -> new ArrayList<>())
                .add(declaration);
    }

    MethodDeclaration newMethod(String name, String descriptor) {
        MethodDeclaration method = new MethodDeclaration(name, descriptor);
        methods.add(method);
        return method;
    }
}
