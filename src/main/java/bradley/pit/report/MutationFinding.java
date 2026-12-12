/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

/**
 * One finding for the SARIF writer: a mutant with its stable identity, its source location, its
 * status, its significance ({@link Stake}), the domain labels its owning tests confer (contract
 * P7.3), and a human-readable description of the mutation.
 */
public final class MutationFinding {

    private final MutantKey key;
    private final String file;
    private final int line;
    private final MutantStatus status;
    private final String description;
    private final Stake stake;
    private final Set<String> domains;

    private MutationFinding(
            MutantKey key, String file, int line, MutantStatus status, String description,
            Stake stake, Set<String> domains) {
        this.key = key;
        this.file = file;
        this.line = line;
        this.status = status;
        this.description = description;
        this.stake = stake;
        this.domains = Set.copyOf(Objects.requireNonNull(domains, "domains"));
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
        return of(key, file, line, status, description, stake, Collections.emptySet());
    }

    public static MutationFinding of(
            MutantKey key,
            String file,
            int line,
            MutantStatus status,
            String description,
            Stake stake,
            Set<String> domains) {
        return new MutationFinding(key, file, line, status, description, stake, domains);
    }

    public MutantKey getKey() {
        return key;
    }

    public String getOperatorId() {
        return key.getOperatorId();
    }

    public String getFile() {
        return file;
    }

    public int getLine() {
        return line;
    }

    public MutantStatus getStatus() {
        return status;
    }

    public String getDescription() {
        return description;
    }

    public Stake getStake() {
        return stake;
    }

    /**
     * The domain labels the finding's owning tests confer (contract P7.3) — the union of their
     * effective domain sets. Empty when no owning test carries a {@code @Domain}. The grouping is a
     * fact; the per-domain threshold conclusion is derived by consumers.
     */
    public Set<String> getDomains() {
        return domains;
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
                && stake.equals(that.stake)
                && domains.equals(that.domains);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, file, line, status, description, stake, domains);
    }

    @Override
    public String toString() {
        return "MutationFinding{key=" + key
                + ", file='" + file
                + "', line=" + line
                + ", status=" + status
                + ", stake=" + stake
                + ", domains=" + domains
                + '}';
    }
}
