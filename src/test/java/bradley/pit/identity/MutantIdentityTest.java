/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

/**
 * Blind acceptance tests for the P3.1 mutant-identity contract, derived from
 * {@code docs/contracts/P3.1.md} and the S1 skeleton's public types only. The derivation
 * ({@link DefaultMutantIdentity}) throws, so every test is red until S5 lands it. Each test names
 * the contract row it encodes — {@code P3.1#O<n>} or {@code P3.1#I<n>} — in its {@code spec:} line.
 */
class MutantIdentityTest {

    private static final MutantIdentity IDENTITY = new DefaultMutantIdentity();

    private static final String FIELD_WRITES = "bradley.FIELD_WRITES";
    private static final String SWAP_PARAMS = "bradley.SWAP_PARAMS";

    private static final String ONE_LINE_SRC = "value = 1; value = 2;\nreturn value;";

    @Test
    void twoMutantsOnOneLineGetDistinctStableOrdinals() {
        // spec: P3.1#O1, P3.1#I1, P3.1#I2 — two mutants of the same operator on one line are told
        // apart only by ordinalWithinLine; the ordinal is assigned by instruction index, so the two
        // runs (calls) below must agree on which mutant gets which ordinal.
        MethodSource method = MethodSource.of("com.example.Foo", "run", "()I", ONE_LINE_SRC);
        MutationDetails first = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 10);
        MutationDetails second = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 20);

        List<MutantAddress> runOne = IDENTITY.addresses(method, List.of(first, second));
        List<MutantAddress> runTwo = IDENTITY.addresses(method, List.of(first, second));

        assertEquals(2, runOne.size(), "one address per mutant");
        assertNotEquals(runOne.get(0).ordinalWithinLine(), runOne.get(1).ordinalWithinLine(),
                "two mutants on one line must carry distinct ordinals");

        // I1: identical in every field but the ordinal.
        assertEquals(runOne.get(0).className(), runOne.get(1).className());
        assertEquals(runOne.get(0).methodName(), runOne.get(1).methodName());
        assertEquals(runOne.get(0).methodDesc(), runOne.get(1).methodDesc());
        assertEquals(runOne.get(0).sourceLine(), runOne.get(1).sourceLine());
        assertEquals(runOne.get(0).operatorId(), runOne.get(1).operatorId());

        // I2: deterministic across calls — same assignment on every call.
        assertEquals(runOne, runTwo, "the ordinal assignment must not flap between calls");
    }

    @Test
    void differentOperatorsOnTheSameContentYieldDifferentKeys() {
        // spec: P3.1#O2, P3.1#I4 — same method content mutated by two operators: the operatorId in
        // the key differs, so the keys never collide.
        MethodSource method = MethodSource.of("com.example.Foo", "run", "()I", ONE_LINE_SRC);
        MutationDetails fieldWrite = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 10);
        MutationDetails swap = mutant("com.example.Foo", "run", "()I", SWAP_PARAMS, 42, 10);

        MutantKey fieldWriteKey = IDENTITY.key(method, fieldWrite);
        MutantKey swapKey = IDENTITY.key(method, swap);

        assertNotEquals(fieldWriteKey, swapKey, "two operators never share a key on the same content");
        assertNotEquals(fieldWriteKey.operatorId(), swapKey.operatorId(),
                "the operatorId is what distinguishes them");
    }

    @Test
    void aPureRenameLeavesTheKeyUnchanged() {
        // spec: P3.1#O5, P3.1#I3, P3.1#I5 — a rename changes class and method name but not the key:
        // the key is content-addressed and carries neither name. instructions is the method's
        // instruction stream (name-free, I7), so a rename does not change it; the name fields are
        // address, not identity.
        String src = "return value;";
        MethodSource before = MethodSource.of("com.example.Foo", "run", "()I", src);
        MutationDetails beforeMutant = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 7, 3);

        MethodSource after = MethodSource.of("com.example.Bar", "renamed", "()I", src);
        MutationDetails afterMutant = mutant("com.example.Bar", "renamed", "()I", FIELD_WRITES, 7, 3);

        assertEquals(IDENTITY.key(before, beforeMutant), IDENTITY.key(after, afterMutant),
                "a rename must leave the key byte-identical");
    }

    @Test
    void changingTheMethodBodyChangesTheContentHash() {
        // spec: P3.1#O6 — any change to the method body changes the source-text hash, so a stale
        // hash cannot reuse a dead identity.
        MethodSource before = MethodSource.of("com.example.Foo", "run", "()I", "return 1;");
        MethodSource after = MethodSource.of("com.example.Foo", "run", "()I", "return 2;");
        MutationDetails mutant = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 7, 3);

        assertNotEquals(IDENTITY.key(before, mutant).methodContentHash(),
                IDENTITY.key(after, mutant).methodContentHash(),
                "a changed body must change the content hash");
    }

    @Test
    void aMutantWithNoInstructionIndexesIsStillAddressed() {
        // spec: P3.1 failure-behaviour — a reported mutant must never crash or drop the derivation,
        // even with an empty instruction-index list (the list constructor allows it).
        MethodSource method = MethodSource.of("com.example.Foo", "run", "()I", ONE_LINE_SRC);
        Location location = new Location(ClassName.fromString("com.example.Foo"), "run", "()I");
        MutationIdentifier id = new MutationIdentifier(location, List.of(), FIELD_WRITES);
        MutationDetails emptyIndexes = new MutationDetails(id, "Fixture.java", "desc", 42, 0);

        List<MutantAddress> addresses = IDENTITY.addresses(method, List.of(emptyIndexes));

        assertEquals(1, addresses.size(), "a mutant with empty indexes must still be addressed");
        assertEquals(42, addresses.get(0).sourceLine());
        assertEquals(FIELD_WRITES, addresses.get(0).operatorId());
    }

    @Test
    void theAddressCarriesTheMutantAndMethodFieldsVerbatim() {
        // spec: P3.1#I1 — the address is total and carries the method identity plus the mutant's
        // line and operator verbatim, nothing derived or re-encoded.
        MethodSource method = MethodSource.of("com.example.Foo", "run", "(I)I", ONE_LINE_SRC);
        MutationDetails mutant = mutant("com.example.Foo", "run", "(I)I", FIELD_WRITES, 42, 10);

        MutantAddress address = IDENTITY.addresses(method, List.of(mutant)).get(0);

        assertEquals("com.example.Foo", address.className());
        assertEquals("run", address.methodName());
        assertEquals("(I)I", address.methodDesc());
        assertEquals(42, address.sourceLine());
        assertEquals(FIELD_WRITES, address.operatorId());
    }

    @Test
    void methodSourceRoundTripsItsFields() {
        // spec: P3.1#I1 — the method-side view carries the class, method name, descriptor and
        // canonical instruction stream; all four must round-trip through {@code of}, or the key's
        // hash would be built from the wrong method.
        MethodSource method = MethodSource.of("com.example.Foo", "run", "(I)I", "ILOAD 0");

        assertEquals("com.example.Foo", method.className());
        assertEquals("run", method.methodName());
        assertEquals("(I)I", method.methodDesc());
        assertEquals("ILOAD 0", method.instructions());
    }

    private static MutationDetails mutant(
            String className, String methodName, String methodDesc, String operatorId,
            int sourceLine, int instructionIndex) {
        Location location = new Location(ClassName.fromString(className), methodName, methodDesc);
        MutationIdentifier id = new MutationIdentifier(location, instructionIndex, operatorId);
        return new MutationDetails(id, "Fixture.java", "removes the write", sourceLine, 0);
    }
}
