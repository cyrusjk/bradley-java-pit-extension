/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import java.util.Objects;

/**
 * One excluded mutant (contract P3.5): the glob {@code pattern} that matched it — the reason, the
 * first in configured order — the mutant's {@code className}, {@code methodName} and
 * {@code operatorId}, and the {@code status} the result carried. An excluded mutant is diverted
 * from the findings and result streams, so this record is the only trace of it; the report and the
 * explain trace render it, and over-matching stays visible rather than silent.
 */
public final class ExclusionRecord {

    private final String pattern;
    private final String className;
    private final String methodName;
    private final String operatorId;
    private final MutantStatus status;

    private ExclusionRecord(
            String pattern, String className, String methodName, String operatorId,
            MutantStatus status) {
        this.pattern = Objects.requireNonNull(pattern, "pattern");
        this.className = Objects.requireNonNull(className, "className");
        this.methodName = Objects.requireNonNull(methodName, "methodName");
        this.operatorId = Objects.requireNonNull(operatorId, "operatorId");
        this.status = Objects.requireNonNull(status, "status");
    }

    public static ExclusionRecord of(
            String pattern, String className, String methodName, String operatorId,
            MutantStatus status) {
        return new ExclusionRecord(pattern, className, methodName, operatorId, status);
    }

    /** The glob pattern that matched — the recorded reason. */
    public String getPattern() {
        return pattern;
    }

    public String getClassName() {
        return className;
    }

    public String getMethodName() {
        return methodName;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public MutantStatus getStatus() {
        return status;
    }

    /** The class-qualified method address — the report's and the trace's rendering of the target. */
    public String getAddress() {
        return className + "#" + methodName;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ExclusionRecord)) {
            return false;
        }
        ExclusionRecord that = (ExclusionRecord) other;
        return pattern.equals(that.pattern) && className.equals(that.className)
                && methodName.equals(that.methodName) && operatorId.equals(that.operatorId)
                && status == that.status;
    }

    @Override
    public int hashCode() {
        return Objects.hash(pattern, className, methodName, operatorId, status);
    }

    @Override
    public String toString() {
        return "ExclusionRecord{pattern='" + pattern + "', address='" + getAddress()
                + "', operatorId='" + operatorId + "', status=" + status + '}';
    }
}
