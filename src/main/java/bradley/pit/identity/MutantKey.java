/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.Objects;

/**
 * A mutant's refactor-stable identity. Content-addressed: the key carries neither a class name,
 * method name, nor line number, so a rename leaves it unchanged while the {@link MutantAddress}
 * moves. The {@code methodContentHash} is the SHA-256 of the method's closure content — the
 * enclosing method's canonical instruction stream folded with everything it references (see
 * {@code ClosureHash}) — never source text, which is not available to the collector (it works from
 * class bytes).
 */
public final class MutantKey {

    private final String methodContentHash;
    private final String operatorId;
    private final String deltaSignature;

    private MutantKey(String methodContentHash, String operatorId, String deltaSignature) {
        this.methodContentHash = methodContentHash;
        this.operatorId = operatorId;
        this.deltaSignature = deltaSignature;
    }

    public static MutantKey of(String methodContentHash, String operatorId, String deltaSignature) {
        return new MutantKey(methodContentHash, operatorId, deltaSignature);
    }

    public String getMethodContentHash() {
        return methodContentHash;
    }

    public String getOperatorId() {
        return operatorId;
    }

    public String getDeltaSignature() {
        return deltaSignature;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutantKey)) {
            return false;
        }
        MutantKey that = (MutantKey) other;
        return methodContentHash.equals(that.methodContentHash)
                && operatorId.equals(that.operatorId)
                && deltaSignature.equals(that.deltaSignature);
    }

    @Override
    public int hashCode() {
        return Objects.hash(methodContentHash, operatorId, deltaSignature);
    }

    @Override
    public String toString() {
        return methodContentHash + " " + operatorId + " " + deltaSignature;
    }
}
