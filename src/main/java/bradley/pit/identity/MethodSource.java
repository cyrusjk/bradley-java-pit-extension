/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.Objects;

/**
 * The method-side view for keying: its identity plus the content the key hashes. Named
 * {@code MethodSource} to avoid colliding with PIT's own {@code org.pitest...gregor.MethodInfo},
 * which is the bytecode-side view and carries no canonical instruction stream. The content field is
 * still named {@code instructions} for historical reasons, but since P6.2 it carries the method's
 * dependency-closure hash (see {@code ClosureHash}), not a raw instruction stream.
 */
public final class MethodSource {

    private final String className;
    private final String methodName;
    private final String methodDesc;
    private final String instructions;

    private MethodSource(String className, String methodName, String methodDesc, String instructions) {
        this.className = className;
        this.methodName = methodName;
        this.methodDesc = methodDesc;
        this.instructions = instructions;
    }

    public static MethodSource of(
            String className, String methodName, String methodDesc, String instructions) {
        return new MethodSource(className, methodName, methodDesc, instructions);
    }

    public String getClassName() {
        return className;
    }

    public String getMethodName() {
        return methodName;
    }

    public String getMethodDesc() {
        return methodDesc;
    }

    public String getInstructions() {
        return instructions;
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
                && instructions.equals(that.instructions);
    }

    @Override
    public int hashCode() {
        return Objects.hash(className, methodName, methodDesc, instructions);
    }

    @Override
    public String toString() {
        return className + "#" + methodName + methodDesc;
    }
}
