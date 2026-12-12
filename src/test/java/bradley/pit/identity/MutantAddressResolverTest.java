/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

/** Unit tests for the P4.1 address resolver (I4): every mutant is addressed for the delta log. */
class MutantAddressResolverTest {

    private static final MutantIdentity IDENTITY = new DefaultMutantIdentity();
    private static final String FIELD_WRITES = "bradley.FIELD_WRITES";

    @Test
    void resolveMapsEachMutantToItsAddress() {
        // spec: P4.1#I4 — every mutant is addressed, so the delta log can navigate to each mutant's
        // location; the resolver zips each mutant back to its resolved address, assigning distinct
        // ordinals to two mutants on one line.
        MutationDetails first = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 10);
        MutationDetails second = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 20);

        Map<MutationDetails, MutantAddress> resolved =
                MutantAddressResolver.resolve(IDENTITY, List.of(first, second));

        assertEquals(2, resolved.size(), "one address per mutant");
        assertEquals("com.example.Foo", resolved.get(first).getClassName());
        assertEquals("run", resolved.get(first).getMethodName());
        assertEquals(42, resolved.get(first).getSourceLine());
        assertEquals(FIELD_WRITES, resolved.get(first).getOperatorId());
        assertEquals(42, resolved.get(second).getSourceLine());
        assertNotEquals(
                resolved.get(first).getOrdinalWithinLine(),
                resolved.get(second).getOrdinalWithinLine(),
                "two mutants on one line carry distinct ordinals");
    }

    private static MutationDetails mutant(
            String className, String methodName, String methodDesc, String operatorId,
            int sourceLine, int instructionIndex) {
        Location location = new Location(ClassName.fromString(className), methodName, methodDesc);
        MutationIdentifier id = new MutationIdentifier(location, instructionIndex, operatorId);
        return new MutationDetails(id, "Fixture.java", "removes the write", sourceLine, 0);
    }
}
