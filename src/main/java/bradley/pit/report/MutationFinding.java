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

    /**
     * A finding with no access path attached: a normal stake with no domains or acknowledgement.
     *
     * @param key the stable mutant identity triple
     * @param file the source file the mutant sits in
     * @param line the source line
     * @param status the mutant's result status
     * @param description the mutation operator's own description
     * @return the finding
     */
    public static MutationFinding of(
            MutantKey key, String file, int line, MutantStatus status, String description) {
        return of(key, file, line, status, description, Stake.normal());
    }

    /**
     * A finding with its stake, no domains, acknowledgement or access-path facts.
     *
     * @param key the stable mutant identity triple
     * @param file the source file the mutant sits in
     * @param line the source line
     * @param status the mutant's result status
     * @param description the mutation operator's own description
     * @param stake the finding's significance
     * @return the finding
     */
    public static MutationFinding of(
            MutantKey key,
            String file,
            int line,
            MutantStatus status,
            String description,
            Stake stake) {
        return of(key, file, line, status, description, stake, Collections.emptySet());
    }

    /**
     * A finding with its stake and domain labels, no acknowledgement or access-path facts.
     *
     * @param key the stable mutant identity triple
     * @param file the source file the mutant sits in
     * @param line the source line
     * @param status the mutant's result status
     * @param description the mutation operator's own description
     * @param stake the finding's significance
     * @param domains the owning tests' domain labels
     * @return the finding
     */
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

    /**
     * A finding with its survivable acknowledgement but no access-path facts.
     *
     * @param key the stable mutant identity triple
     * @param file the source file the mutant sits in
     * @param line the source line
     * @param status the mutant's result status
     * @param description the mutation operator's own description
     * @param stake the finding's significance
     * @param domains the owning tests' domain labels
     * @param acknowledgement the {@code @Survivable} acknowledgement, or {@code null}
     * @return the finding
     */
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

    /**
     * The P8.6 access-path facts on the finding: type role, matrix policy and its recorded reason.
     *
     * @param key the stable mutant identity triple
     * @param file the source file the mutant sits in
     * @param line the source line
     * @param status the mutant's result status
     * @param description the mutation operator's own description
     * @param stake the finding's significance
     * @param domains the owning tests' domain labels
     * @param acknowledgement the {@code @Survivable} acknowledgement, or {@code null}
     * @param accessPath the access-path decision, or {@code null} when none was attached
     * @return the finding
     */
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

    /**
     * The stable identity triple (method content hash, operator id, delta signature).
     *
     * @return the mutant key
     */
    public MutantKey getKey() {
        return key;
    }

    /**
     * The operator id, the second component of the key.
     *
     * @return the operator id
     */
    public String getOperatorId() {
        return key.getOperatorId();
    }

    /**
     * The source file the mutant sits in.
     *
     * @return the source file
     */
    public String getFile() {
        return file;
    }

    /**
     * The source line the mutant sits on.
     *
     * @return the source line
     */
    public int getLine() {
        return line;
    }

    /**
     * The mutant's result status.
     *
     * @return the result status
     */
    public MutantStatus getStatus() {
        return status;
    }

    /**
     * The mutation operator's own description of what it changed.
     *
     * @return the mutation description
     */
    public String getDescription() {
        return description;
    }

    /**
     * The finding's significance from the owning test's {@code @Stake}.
     *
     * @return the stake
     */
    public Stake getStake() {
        return stake;
    }

    /**
     * The domain labels the finding's owning tests confer (contract P7.3) — the union of their
     * effective domain sets. Empty when no owning test carries a {@code @Domain}. The grouping is a
     * fact; the per-domain threshold conclusion is derived by consumers.
     *
     * @return the domain labels
     */
    public Set<String> getDomains() {
        return domains;
    }

    /**
     * The {@code @Survivable} acknowledgement covering this result (contract P8.1) — the declaring
     * test element, the author's text and that element's domain labels — or {@code null} when the
     * result is not acknowledged.
     *
     * @return the acknowledgement, or {@code null}
     */
    public @Nullable SurvivableAcknowledgement getAcknowledgement() {
        return acknowledgement;
    }

    /**
     * The mutant's access-path facts (contract P8.6) — its type's inferred role, the operator's
     * matrix column, the decided policy with its reason — or {@code null} when no access-path
     * model was attached to the run.
     *
     * @return the access-path decision, or {@code null}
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
