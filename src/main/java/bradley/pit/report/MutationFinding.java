/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import java.util.Objects;

/**
 * One finding for the SARIF writer: a mutant with its operator, source location, status, and a
 * human-readable description of the mutation.
 */
public final class MutationFinding {

    private final String operatorId;
    private final String file;
    private final int line;
    private final MutantStatus status;
    private final String description;

    private MutationFinding(
            String operatorId, String file, int line, MutantStatus status, String description) {
        this.operatorId = operatorId;
        this.file = file;
        this.line = line;
        this.status = status;
        this.description = description;
    }

    public static MutationFinding of(
            String operatorId, String file, int line, MutantStatus status, String description) {
        return new MutationFinding(operatorId, file, line, status, description);
    }

    public String operatorId() {
        return operatorId;
    }

    public String file() {
        return file;
    }

    public int line() {
        return line;
    }

    public MutantStatus status() {
        return status;
    }

    public String description() {
        return description;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutationFinding)) {
            return false;
        }
        MutationFinding that = (MutationFinding) other;
        return line == that.line
                && operatorId.equals(that.operatorId)
                && file.equals(that.file)
                && status == that.status
                && description.equals(that.description);
    }

    @Override
    public int hashCode() {
        return Objects.hash(operatorId, file, line, status, description);
    }

    @Override
    public String toString() {
        return "MutationFinding{operatorId='" + operatorId
                + "', file='" + file
                + "', line=" + line
                + ", status=" + status
                + '}';
    }
}
