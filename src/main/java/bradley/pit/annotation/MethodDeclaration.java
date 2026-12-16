/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The declarations carried by one method (name + JVM descriptor), keyed by declaration type. */
public final class MethodDeclaration {

    private final String name;
    private final String descriptor;
    private final Map<Class<?>, Object> declarations;
    private final Map<Class<?>, List<Object>> declarationLists;

    MethodDeclaration(String name, String descriptor) {
        this.name = name;
        this.descriptor = descriptor;
        this.declarations = new LinkedHashMap<>();
        this.declarationLists = new LinkedHashMap<>();
    }

    /**
     * The method name.
     *
     * @return the method name
     */
    public String getName() {
        return name;
    }

    /**
     * The method's JVM descriptor, e.g. {@code "()V"} or {@code "(I)V"}.
     *
     * @return the JVM descriptor
     */
    public String getDescriptor() {
        return descriptor;
    }

    /**
     * The typed declaration for {@code type}, or {@code null} when the method does not carry it.
     *
     * @param type the declaration type
     * @param <D> the declaration type
     * @return the declaration, or {@code null}
     */
    @SuppressWarnings("unchecked")
    public <D> D declaration(Class<D> type) {
        Object single = declarations.get(type);
        if (null != single) {
            return (D) single;
        }
        List<Object> values = declarationLists.get(type);
        if (null != values && !values.isEmpty()) {
            return (D) values.get(0);
        }
        return null;
    }

    /**
     * Every declaration of {@code type} the method carries, in bytecode order — for a repeatable
     * annotation (contract P7.3). Returns the single declaration (if any) plus any list values, so
     * a non-repeatable annotation's method-level declaration is also visible through this seam.
     *
     * @param type the declaration type
     * @param <D> the declaration type
     * @return the declarations, empty when none
     */
    @SuppressWarnings("unchecked")
    public <D> List<D> declarations(Class<D> type) {
        List<D> result = new ArrayList<>();
        Object single = declarations.get(type);
        if (null != single) {
            result.add((D) single);
        }
        List<Object> values = declarationLists.get(type);
        if (null != values) {
            for (Object value : values) {
                result.add((D) value);
            }
        }
        return result;
    }

    void put(AnnotationReader<?> reader, Object declaration) {
        declarations.put(reader.declarationType(), declaration);
    }

    void add(AnnotationReader<?> reader, Object declaration) {
        declarationLists
                .computeIfAbsent(reader.declarationType(), t -> new ArrayList<>())
                .add(declaration);
    }
}
