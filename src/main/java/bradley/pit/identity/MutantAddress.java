/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.Objects;

/**
 * A mutant's human-facing location. {@code ordinalWithinLine} disambiguates several mutants of the
 * same operator on one source line, so a report can say "the second {@code FIELD_WRITES} mutant on
 * line 42" without flapping between runs.
 */
public final class MutantAddress {

    private final String className;
    private final String methodName;
    private final String methodDesc;
    private final int sourceLine;
    private final String operatorId;
    private final int ordinalWithinLine;

    private MutantAddress(
            String className,
            String methodName,
            String methodDesc,
            int sourceLine,
            String operatorId,
            int ordinalWithinLine) {
        this.className = className;
        this.methodName = methodName;
        this.methodDesc = methodDesc;
        this.sourceLine = sourceLine;
        this.operatorId = operatorId;
        this.ordinalWithinLine = ordinalWithinLine;
    }

    public static MutantAddress of(
            String className,
            String methodName,
            String methodDesc,
            int sourceLine,
            String operatorId,
            int ordinalWithinLine) {
        return new MutantAddress(
                className, methodName, methodDesc, sourceLine, operatorId, ordinalWithinLine);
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

    public int getSourceLine() {
        return sourceLine;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public int getOrdinalWithinLine() {
        return ordinalWithinLine;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutantAddress)) {
            return false;
        }
        MutantAddress that = (MutantAddress) other;
        return sourceLine == that.sourceLine
                && ordinalWithinLine == that.ordinalWithinLine
                && className.equals(that.className)
                && methodName.equals(that.methodName)
                && methodDesc.equals(that.methodDesc)
                && operatorId.equals(that.operatorId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                className, methodName, methodDesc, sourceLine, operatorId, ordinalWithinLine);
    }

    @Override
    public String toString() {
        return className
                + "#"
                + methodName
                + methodDesc
                + ":"
                + sourceLine
                + " "
                + operatorId
                + "#"
                + ordinalWithinLine;
    }
}
