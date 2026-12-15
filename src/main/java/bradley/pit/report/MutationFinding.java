/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * One finding for the report writers: a mutant with its stable identity, its source location, its
 * status, its significance ({@link Stake}), the domain labels its owning tests confer (contract
 * P7.3), its survivable acknowledgement when one applies (contract P8.1), and a human-readable
 * description of the mutation.
 */
public final class MutationFinding {

    private final MutantKey key;
    private final String file;
    private final int line;
    private final MutantStatus status;
    private final String description;
    private final Stake stake;
    private final Set<String> domains;
    private final @Nullable SurvivableAcknowledgement acknowledgement;
    private final @Nullable AccessPathDecision accessPath;

    private MutationFinding(
            MutantKey key, String file, int line, MutantStatus status, String description,
            Stake stake, Set<String> domains,
            @Nullable SurvivableAcknowledgement acknowledgement,
            @Nullable AccessPathDecision accessPath) {
        this.key = key;
        this.file = file;
        this.line = line;
        this.status = status;
        this.description = description;
        this.stake = stake;
        this.domains = Set.copyOf(Objects.requireNonNull(domains, "domains"));
        this.acknowledgement = acknowledgement;
        this.accessPath = accessPath;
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
        return new MutationFinding(key, file, line, status, description, stake, domains, null, null);
    }

    public static MutationFinding of(
            MutantKey key,
            String file,
            int line,
            MutantStatus status,
            String description,
            Stake stake,
            Set<String> domains,
            @Nullable SurvivableAcknowledgement acknowledgement) {
        return new MutationFinding(
                key, file, line, status, description, stake, domains, acknowledgement, null);
    }

    /** The P8.6 access-path facts on the finding: type role, matrix policy and its recorded reason. */
    public static MutationFinding of(
            MutantKey key,
            String file,
            int line,
            MutantStatus status,
            String description,
            Stake stake,
            Set<String> domains,
            @Nullable SurvivableAcknowledgement acknowledgement,
            @Nullable AccessPathDecision accessPath) {
        return new MutationFinding(
                key, file, line, status, description, stake, domains, acknowledgement, accessPath);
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

    /**
     * The {@code @Survivable} acknowledgement covering this result (contract P8.1) — the declaring
     * test element, the author's text and that element's domain labels — or {@code null} when the
     * result is not acknowledged.
     */
    public @Nullable SurvivableAcknowledgement getAcknowledgement() {
        return acknowledgement;
    }

    /**
     * The mutant's access-path facts (contract P8.6) — its type's inferred role, the operator's
     * matrix column, the decided policy with its reason — or {@code null} when no access-path
     * model was attached to the run.
     */
    public @Nullable AccessPathDecision getAccessPath() {
        return accessPath;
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
                && domains.equals(that.domains)
                && Objects.equals(acknowledgement, that.acknowledgement)
                && Objects.equals(accessPath, that.accessPath);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, file, line, status, description, stake, domains, acknowledgement,
                accessPath);
    }

    @Override
    public String toString() {
        return "MutationFinding{key=" + key
                + ", file='" + file
                + "', line=" + line
                + ", status=" + status
                + ", stake=" + stake
                + ", domains=" + domains
                + ", acknowledgement=" + acknowledgement
                + ", accessPath=" + accessPath
                + '}';
    }
}
