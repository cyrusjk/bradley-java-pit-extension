/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

/**
 * The {@code @Survivable} effect for one mutant result: an owning test's in-scope acknowledgement
 * covers the mutant's operator. Its presence in the {@link bradley.pit.annotation.Disposition} is
 * the fact; the conclusion it drives (excluded from the totals) is derived by consumers, never
 * stored (decisions.md, 2026-12-11).
 */
public final class SurvivableAcknowledgement {

    public static final SurvivableAcknowledgement INSTANCE = new SurvivableAcknowledgement();

    private SurvivableAcknowledgement() {}

    @Override
    public String toString() {
        return "SurvivableAcknowledgement";
    }
}