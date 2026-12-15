/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.MutateScope;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Unit tests for the @Mutate declaration reader and policy combination (contract P7.4). */
class MutatePolicyTest {

    private static final MutatePolicy.OperatorResolver RESOLVER = name -> {
        if ("MATH".equals(name)) {
            return Set.of("guid.MATH");
        }
        if ("BRADLEY_ZERO".equals(name)) {
            return Set.of("guid.ZERO");
        }
        if ("BOUNDARY".equals(name)) {
            return Set.of("guid.BOUNDARY");
        }
        return Set.of();
    };

    private static MutateDeclaration narrow(String... operators) {
        return new MutateDeclaration(true, Set.of(operators), MutateScope.NARROW);
    }

    private static MutateDeclaration widen(String... operators) {
        return new MutateDeclaration(true, Set.of(operators), MutateScope.WIDEN);
    }

    @Test
    void descriptorIsMutate() {
        // spec: P7.4#O1 — the reader is registered on the @Mutate descriptor.
        assertEquals("Lbradley/annotations/Mutate;", new MutateReader().descriptor());
        assertEquals(MutateDeclaration.class, new MutateReader().declarationType());
    }

    @Test
    void narrowKeepsOnlyListedOperator() {
        // spec: P7.4#O1 — a NARROW declaration keeps only the listed operator's mutants.
        MutatePolicy policy = MutatePolicy.of(List.of(narrow("MATH")), RESOLVER);
        assertTrue(policy.isNarrowed());
        assertTrue(policy.allows("guid.MATH", Set.of("guid.MATH", "guid.ZERO")));
        assertFalse(policy.allows("guid.ZERO", Set.of("guid.MATH", "guid.ZERO")));
    }

    @Test
    void unionOfDisjointNarrowListsIsOrderIndependent() {
        // spec: P7.4#O5 — overlapping covering tests' narrow lists union, independent of order.
        List<MutateDeclaration> forward = List.of(narrow("MATH"), narrow("BRADLEY_ZERO"));
        List<MutateDeclaration> backward = List.of(narrow("BRADLEY_ZERO"), narrow("MATH"));
        for (List<MutateDeclaration> order : List.of(forward, backward)) {
            MutatePolicy policy = MutatePolicy.of(order, RESOLVER);
            assertTrue(policy.allows("guid.MATH", Set.of()));
            assertTrue(policy.allows("guid.ZERO", Set.of()));
            assertFalse(policy.allows("guid.BOUNDARY", Set.of()));
        }
    }

    @Test
    void narrowingIsOverriddenByUnionWithWidening() {
        // spec: P7.4#O10 — a widen declaration unions with a covering test's narrow declaration.
        MutatePolicy policy = MutatePolicy.of(List.of(narrow("MATH"), widen("BOUNDARY")), RESOLVER);
        assertTrue(policy.allows("guid.MATH", Set.of()));
        assertTrue(policy.allows("guid.BOUNDARY", Set.of()));
        assertFalse(policy.allows("guid.ZERO", Set.of()));
    }

    @Test
    void wideningAddsToDefaultWithoutNarrowing() {
        // spec: P7.4#O2 — widen adds the named operator to the configured default set.
        MutatePolicy policy = MutatePolicy.of(List.of(widen("BOUNDARY")), RESOLVER);
        assertFalse(policy.isNarrowed());
        assertTrue(policy.allows("guid.MATH", Set.of("guid.MATH")));
        assertTrue(policy.allows("guid.BOUNDARY", Set.of("guid.MATH")));
        assertFalse(policy.allows("guid.ZERO", Set.of("guid.MATH")));
    }

    @Test
    void unknownNameIsRecordedAndContributesNothing() {
        // spec: P7.4#O9 — an unknown operator name is recorded and contributes nothing.
        MutatePolicy policy = MutatePolicy.of(List.of(narrow("NOPE", "MATH")), RESOLVER);
        assertEquals(Set.of("NOPE"), policy.getUnknownNames());
        assertTrue(policy.allows("guid.MATH", Set.of()));
        assertFalse(policy.allows("guid.ZERO", Set.of()));
    }

    @Test
    void allUnknownNarrowIsInertNeverNarrowingToNothing() {
        // spec: P7.4#O9 — an all-unknown narrow list is inert, never narrowing to nothing.
        MutatePolicy policy = MutatePolicy.of(List.of(narrow("NOPE")), RESOLVER);
        assertFalse(policy.isNarrowed());
        assertEquals(Set.of("NOPE"), policy.getUnknownNames());
        assertTrue(policy.allows("guid.MATH", Set.of("guid.MATH")));
    }

    @Test
    void explicitlyEmptyDeclarationIsInert() {
        // spec: P7.4#O8 — an explicitly empty operators array is inert.
        MutateDeclaration empty = new MutateDeclaration(true, Set.of(), MutateScope.NARROW);
        MutatePolicy policy = MutatePolicy.of(List.of(empty), RESOLVER);
        assertFalse(policy.isNarrowed());
        assertTrue(empty.getExplicitlyEmpty());
        assertTrue(empty.isInert());
    }

    @Test
    void registryResolvesKnownPitOperatorAndRejectsUnknown() {
        // spec: P7.4#O9 — operator names resolve against PIT's registry; unknown names resolve to nothing.
        assertEquals(1, MutateInterceptor.resolveGuids("MATH").size());
        assertTrue(MutateInterceptor.resolveGuids("MATH").contains(
                "org.pitest.mutationtest.engine.gregor.mutators.MathMutator"));
        assertTrue(MutateInterceptor.resolveGuids("NOT_AN_OPERATOR").isEmpty());
        // bare-name fallback for a Bradley operator id
        assertEquals(MutateInterceptor.resolveGuids("bradley.SCREENING_ZERO"),
                MutateInterceptor.resolveGuids("SCREENING_ZERO"));
    }
}
