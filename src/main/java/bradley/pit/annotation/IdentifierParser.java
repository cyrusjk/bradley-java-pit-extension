/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

/**
 * Parses a PIT/JUnit test identifier — {@code className.[engine:…]/[class:…]/[method:name(params)]}
 * — into the class name, the method name (parameters stripped) and the JVM parameter descriptor, so
 * a test's declaration can be resolved by method (overloads disambiguated by descriptor).
 */
public final class IdentifierParser {

    private IdentifierParser() {}

    /**
     * The class name (everything before the {@code .[engine:} segment).
     *
     * @param identifier the PIT/JUnit test identifier
     * @return the class name
     */
    public static String classNameOf(String identifier) {
        int engine = identifier.indexOf(".[engine:");
        return engine < 0 ? identifier : identifier.substring(0, engine);
    }

    /**
     * The {@code [method:…]} segment's method name, parameters stripped; {@code ""} when absent.
     *
     * @param identifier the PIT/JUnit test identifier
     * @return the method name, or empty when the identifier carries none
     */
    public static String methodNameOf(String identifier) {
        String segment = methodSegmentOf(identifier);
        if (null == segment) {
            return "";
        }
        int open = segment.indexOf('(');
        return open < 0 ? segment : segment.substring(0, open);
    }

    /**
     * The {@code [method:…]} segment's parameter types as a JVM parameter descriptor, or {@code
     * null}.
     *
     * @param identifier the PIT/JUnit test identifier
     * @return the descriptor (e.g. {@code "(I)"}), or {@code null} when no parameters are present
     */
    public static String paramDescriptorOf(String identifier) {
        String segment = methodSegmentOf(identifier);
        if (null == segment) {
            return null;
        }
        int open = segment.indexOf('(');
        int close = segment.lastIndexOf(')');
        if (open < 0 || close <= open) {
            return null;
        }
        String params = segment.substring(open + 1, close);
        StringBuilder descriptor = new StringBuilder("(");
        if (!params.isEmpty()) {
            for (String type : params.split(",", -1)) {
                descriptor.append(typeDescriptor(type));
            }
        }
        descriptor.append(')');
        return descriptor.toString();
    }

    /** The {@code [method:…]} segment of a PIT/JUnit identifier, or {@code null} when absent. */
    private static String methodSegmentOf(String identifier) {
        String prefix = "[method:";
        int start = identifier.indexOf(prefix);
        if (start < 0) {
            return null;
        }
        start += prefix.length();
        int end = identifier.indexOf(']', start);
        return end < 0 ? identifier.substring(start) : identifier.substring(start, end);
    }

    /** An erased type name ({@code int}, {@code java.lang.String}, {@code int[]}) as a JVM type descriptor. */
    private static String typeDescriptor(String type) {
        int dims = 0;
        String baseType = type;
        while (baseType.endsWith("[]")) {
            dims++;
            baseType = baseType.substring(0, baseType.length() - 2);
        }
        String base;
        switch (baseType) {
            case "void": base = "V"; break;
            case "boolean": base = "Z"; break;
            case "byte": base = "B"; break;
            case "char": base = "C"; break;
            case "short": base = "S"; break;
            case "int": base = "I"; break;
            case "long": base = "J"; break;
            case "float": base = "F"; break;
            case "double": base = "D"; break;
            default: base = "L" + baseType.replace('.', '/') + ";";
        }
        StringBuilder descriptor = new StringBuilder();
        for (int i = 0; i < dims; i++) {
            descriptor.append('[');
        }
        return descriptor.append(base).toString();
    }
}
