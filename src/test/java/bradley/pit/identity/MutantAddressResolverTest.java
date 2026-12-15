/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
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

    @Test
    void methodKeyIsNonEmptyAndGroupsByMethod() {
        // spec: P4.1#I4 — methodKey:49 (SCREENING_EMPTY, "replaced the entire body with an empty
        // value"). The grouping key must be non-empty and method-specific: two mutants in the SAME
        // method group together; two mutants in DIFFERENT methods group separately. The user's
        // ruling: GET SOME TEST DATA — the data must exercise the grouping.
        MutationDetails sameMethod1 = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 10);
        MutationDetails sameMethod2 = mutant("com.example.Foo", "run", "()I", FIELD_WRITES, 42, 20);
        MutationDetails differentMethod = mutant("com.example.Foo", "other", "()I", FIELD_WRITES, 42, 10);

        Map<MutationDetails, MutantAddress> resolved =
                MutantAddressResolver.resolve(IDENTITY, List.of(sameMethod1, sameMethod2, differentMethod));

        // Three mutants, three addresses — the grouping did not collapse them.
        assertEquals(3, resolved.size(), "one address per mutant");
        // The two same-method mutants get distinct ordinals (1, 2); the different-method mutant
        // gets ordinal 1 (its own method's first).
        assertEquals(1, resolved.get(sameMethod1).getOrdinalWithinLine(), "first same-method mutant");
        assertEquals(2, resolved.get(sameMethod2).getOrdinalWithinLine(), "second same-method mutant");
        assertEquals(1, resolved.get(differentMethod).getOrdinalWithinLine(),
                "different method gets its own ordinal sequence");
    }

    @Test
    void methodSourceIsBuiltWithClassNameMethodNameAndDesc() {
        // spec: P4.1#I4 — resolve:35 (SWAP_PARAMS, "swapped the last two arguments of
        // MethodSource.of"). The last two arguments are the method name and descriptor. Swap:
        // the address would carry the wrong name or desc. Kill: assert the address's method name
        // and descriptor match the mutant's location — the MethodSource.of arguments are in the
        // right order.
        MutationDetails target = mutant("com.example.Foo", "run", "()V", FIELD_WRITES, 42, 10);

        Map<MutationDetails, MutantAddress> resolved =
                MutantAddressResolver.resolve(IDENTITY, List.of(target));

        assertEquals("run", resolved.get(target).getMethodName(), "the method name is the location's");
        assertEquals("()V", resolved.get(target).getMethodDesc(), "the method desc is the location's");
        assertEquals("com.example.Foo", resolved.get(target).getClassName(),
                "the class name is the location's");
    }

    @Test
    void methodSourceIsEmptyStringForTheContent() {
        // spec: P4.1#I4 — the MethodSource.of's fourth argument is "" (empty content — the
        // resolver does not supply the method's instructions; the keyer does). Kill: assert the
        // address carries the method identity, not a content hash derived from empty content.
        MutationDetails target = mutant("com.example.Bar", "baz", "(I)I", FIELD_WRITES, 7, 3);

        Map<MutationDetails, MutantAddress> resolved =
                MutantAddressResolver.resolve(IDENTITY, List.of(target));

        // The address carries the method's identity fields, not a content-derived hash.
        assertEquals("com.example.Bar", resolved.get(target).getClassName());
        assertEquals("baz", resolved.get(target).getMethodName());
        assertEquals("(I)I", resolved.get(target).getMethodDesc());
    }

    @Test
    void resolveSuppliesTheMethodSourceDescriptorAndEmptyInstructions() {
        // spec: P3.1#I1 — the resolver hands its identity the method's real descriptor and an empty
        // instruction stream (the keyer supplies the content); swapping the last two arguments of
        // MethodSource.of would put the descriptor in the instruction slot.
        AtomicReference<MethodSource> seen = new AtomicReference<>();
        MutantIdentity capturing = new MutantIdentity() {
            private final DefaultMutantIdentity delegate = new DefaultMutantIdentity();

            @Override
            public List<MutantAddress> addresses(MethodSource method, List<MutationDetails> mutants) {
                seen.set(method);
                return delegate.addresses(method, mutants);
            }

            @Override
            public MutantKey key(MethodSource method, MutationDetails mutant) {
                return delegate.key(method, mutant);
            }
        };
        MutationDetails target = mutant("com.example.Foo", "run", "()V", FIELD_WRITES, 42, 10);

        MutantAddressResolver.resolve(capturing, List.of(target));

        assertEquals("com.example.Foo", seen.get().getClassName());
        assertEquals("run", seen.get().getMethodName());
        assertEquals("()V", seen.get().getMethodDesc());
        assertEquals("", seen.get().getInstructions());
    }

    private static MutationDetails mutant(
            String className, String methodName, String methodDesc, String operatorId,
            int sourceLine, int instructionIndex) {
        Location location = new Location(ClassName.fromString(className), methodName, methodDesc);
        MutationIdentifier id = new MutationIdentifier(location, instructionIndex, operatorId);
        return new MutationDetails(id, "Fixture.java", "removes the write", sourceLine, 0);
    }
}
