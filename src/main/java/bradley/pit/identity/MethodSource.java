/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.Objects;

/**
 * The source-side view of a method: its identity plus the source text the key hashes. Named
 * {@code MethodSource} to avoid colliding with PIT's own {@code org.pitest...gregor.MethodInfo},
 * which is the bytecode-side view and carries no source.
 */
public final class MethodSource {

    private final String className;
    private final String methodName;
    private final String methodDesc;
    private final String sourceText;

    private MethodSource(String className, String methodName, String methodDesc, String sourceText) {
        this.className = className;
        this.methodName = methodName;
        this.methodDesc = methodDesc;
        this.sourceText = sourceText;
    }

    public static MethodSource of(
            String className, String methodName, String methodDesc, String sourceText) {
        return new MethodSource(className, methodName, methodDesc, sourceText);
    }

    public String className() {
        return className;
    }

    public String methodName() {
        return methodName;
    }

    public String methodDesc() {
        return methodDesc;
    }

    public String sourceText() {
        return sourceText;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MethodSource)) {
            return false;
        }
        MethodSource that = (MethodSource) other;
        return className.equals(that.className)
                && methodName.equals(that.methodName)
                && methodDesc.equals(that.methodDesc)
                && sourceText.equals(that.sourceText);
    }

    @Override
    public int hashCode() {
        return Objects.hash(className, methodName, methodDesc, sourceText);
    }

    @Override
    public String toString() {
        return className + "#" + methodName + methodDesc;
    }
}
