/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.Objects;

/**
 * One finding for the SARIF writer: a mutant with its stable identity, its source location, its
 * status, its significance ({@link Stake}), and a human-readable description of the mutation.
 */
public final class MutationFinding {

    private final MutantKey key;
    private final String file;
    private final int line;
    private final MutantStatus status;
    private final String description;
    private final Stake stake;

    private MutationFinding(
            MutantKey key, String file, int line, MutantStatus status, String description, Stake stake) {
        this.key = key;
        this.file = file;
        this.line = line;
        this.status = status;
        this.description = description;
        this.stake = stake;
    }

    public static MutationFinding of(
            MutantKey key, String file, int line, MutantStatus status, String description) {
        return of(key, file, line, status, description, Stake.normal());
    }

    public static MutationFinding of(
            MutantKey key,
            String file,
            int line,
            MutantStatus status,
            String description,
            Stake stake) {
        return new MutationFinding(key, file, line, status, description, stake);
    }

    public MutantKey key() {
        return key;
    }

    public String operatorId() {
        return key.operatorId();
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

    public Stake stake() {
        return stake;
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
                && key.equals(that.key)
                && file.equals(that.file)
                && status == that.status
                && description.equals(that.description)
                && stake.equals(that.stake);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, file, line, status, description, stake);
    }

    @Override
    public String toString() {
        return "MutationFinding{key=" + key
                + ", file='" + file
                + "', line=" + line
                + ", status=" + status
                + ", stake=" + stake
                + '}';
    }
}
