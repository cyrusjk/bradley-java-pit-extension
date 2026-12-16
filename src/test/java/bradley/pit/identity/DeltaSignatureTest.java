/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.OperatorRole;
import bradley.pit.accesspath.TypeRole;
import bradley.pit.history.MutantStatus;
import bradley.pit.report.MutationFinding;
import bradley.pit.report.ReportWriter;
import bradley.pit.bytecode.BytecodeKeyer;
import bradley.pit.report.Taxonomy;
import bradley.pit.stake.Stake;
import bradley.pit.run.ClassPathIndex;
import bradley.pit.stream.RemoveStreamFilterMutator;
import bradley.pit.stream.StrictRemoveStreamFilterMutator;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;
import org.pitest.mutationtest.engine.gregor.mutators.MathMutator;
import org.pitest.mutationtest.engine.gregor.mutators.returns.EmptyObjectReturnValsMutator;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/** The C5 semantic delta signature and its interaction with the P8.6 INEFFECTIVE classification. */
class DeltaSignatureTest {

    private static final String FIELD_WRITES = "bradley.FIELD_WRITES";
    private static final String FIELD_WRITES_STRICT = "bradley.FIELD_WRITES_STRICT";
    private static final MethodSource METHOD =
            MethodSource.of("com.example.Foo", "run", "(I)V", "content-hash");

    private static MutationDetails mutant(
            String operator, String description, int line, int... indexes) {
        Location location =
                new Location(ClassName.fromString("com.example.Foo"), "run", "(I)V");
        MutationIdentifier id = new MutationIdentifier(location, ints(indexes), operator);
        return new MutationDetails(id, "Foo.java", description, line, 0);
    }

    private static List<Integer> ints(int... values) {
        return java.util.Arrays.stream(values).boxed().collect(java.util.stream.Collectors.toList());
    }

    private static MutationFinding finding(
            MutantKey key, MutantStatus status, AccessPathDecision accessPath) {
        return MutationFinding.of(
                key, "Foo.java", 10, status, "desc", Stake.normal(), Set.of(), null, accessPath);
    }

    private static AccessPathDecision fieldFacts() {
        return AccessPathDecision.of(TypeRole.PLAIN_SERVICE, "inferred", OperatorRole.FIELD_WRITE,
                ApplicabilityPolicy.MUTATE, "plain service", null, true);
    }

    @Test
    void sameSiteFieldWritesUnderDifferentOperatorsShareTheDeltaAndClassifyIneffective() {
        // spec: C5#O1 — FIELD_WRITES and FIELD_WRITES_STRICT on the same field and line share the
        // semantic delta; two surviving findings sharing method hash + delta classify INEFFECTIVE.
        MutationDetails plain = mutant(FIELD_WRITES, "removed the write to count", 42, 15);
        MutationDetails strict = mutant(FIELD_WRITES_STRICT, "removed the write to count", 42, 16);
        String plainDelta = DeltaSignature.of(plain);
        String strictDelta = DeltaSignature.of(strict);

        assertEquals("sem:field-write-removed:count@L42", plainDelta);
        assertEquals(plainDelta, strictDelta, "same field, same line, different operator: one delta");

        MutantKey plainKey = new DefaultMutantIdentity().key(METHOD, plain);
        MutantKey strictKey = new DefaultMutantIdentity().key(METHOD, strict);
        assertNotEquals(plainKey, strictKey, "operator id keeps the two keys distinct");
        assertEquals(plainDelta, plainKey.getDeltaSignature());
        assertEquals(strictDelta, strictKey.getDeltaSignature());

        MutationFinding first = finding(plainKey, MutantStatus.SURVIVED, fieldFacts());
        MutationFinding second = finding(strictKey, MutantStatus.SURVIVED, fieldFacts());
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(List.of(first, second));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(first, duplicates));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(second, duplicates));
    }

    @Test
    void fieldTargetAndLineAnchorKeepDistinctSitesDistinct() {
        // spec: C5#O2 — different field names or different lines in one method produce distinct
        // signatures and no duplicate; varying only field, then only line, changes the signature.
        String count = DeltaSignature.of(mutant(FIELD_WRITES, "removed the write to count", 42, 1));
        String otherField =
                DeltaSignature.of(mutant(FIELD_WRITES, "removed the write to total", 42, 1));
        String otherLine =
                DeltaSignature.of(mutant(FIELD_WRITES, "removed the write to count", 43, 1));

        assertEquals("sem:field-write-removed:count@L42", count);
        assertNotEquals(count, otherField, "a different field target is a different delta");
        assertNotEquals(count, otherLine, "a different source line is a different site");
        assertNotEquals(otherField, otherLine);

        MutantKey k1 = new DefaultMutantIdentity().key(METHOD,
                mutant(FIELD_WRITES, "removed the write to count", 42, 1));
        MutantKey k2 = new DefaultMutantIdentity().key(METHOD,
                mutant(FIELD_WRITES, "removed the write to total", 42, 1));
        MutantKey k3 = new DefaultMutantIdentity().key(METHOD,
                mutant(FIELD_WRITES, "removed the write to count", 43, 1));
        assertTrue(Taxonomy.duplicateDeltaSignatures(List.of(
                finding(k1, MutantStatus.SURVIVED, fieldFacts()),
                finding(k2, MutantStatus.SURVIVED, fieldFacts()),
                finding(k3, MutantStatus.SURVIVED, fieldFacts()))).isEmpty());
    }

    @Test
    void aDescriptionWithoutATargetFallsBackToPositionalWithItsReason() {
        // spec: C5#O3 — an unrecognised description keeps the positional indexes so distinct sites
        // stay distinct, and records #no-target as why the semantic form was unavailable.
        String first = DeltaSignature.of(mutant("negate", "negated conditional", 42, 10));
        String second = DeltaSignature.of(mutant("negate", "negated conditional", 42, 20));

        assertEquals("pos:10#no-target", first);
        assertEquals("pos:20#no-target", second);
        assertNotEquals(first, second, "fallback keeps the instruction indexes");
    }

    @Test
    void missingDescriptionAndMissingLineFallBackWithDistinctReasons() {
        // spec: C5#O4 — a blank description and line 0 both fall back, record distinct reasons, and
        // still produce non-null keys (the mutant is never dropped).
        MutationDetails noDescription = mutant(FIELD_WRITES, "   ", 42, 10);
        MutationDetails noLine =
                mutant(FIELD_WRITES, "removed the write to count", 0, 10);

        assertEquals("pos:10#no-description", DeltaSignature.of(noDescription));
        assertEquals("pos:10#no-source-line", DeltaSignature.of(noLine));
        assertNotNull(new DefaultMutantIdentity().key(METHOD, noDescription));
        assertNotNull(new DefaultMutantIdentity().key(METHOD, noLine));
    }

    @Test
    void deterministicAcrossRepeatedCallsAndInputOrder() {
        // spec: C5#O5 — same mutants keyed repeatedly and in reverse order produce byte-identical
        // signatures and keys; no map order, clock or nonce enters the derivation.
        MutationDetails first = mutant(FIELD_WRITES, "removed the write to count", 42, 10);
        MutationDetails second = mutant(FIELD_WRITES, "removed the write to count", 43, 11);
        MutantIdentity identity = new DefaultMutantIdentity();

        Set<MutantKey> forward = new LinkedHashSet<>();
        forward.add(identity.key(METHOD, first));
        forward.add(identity.key(METHOD, second));
        Set<MutantKey> reverse = new LinkedHashSet<>();
        reverse.add(identity.key(METHOD, second));
        reverse.add(identity.key(METHOD, first));

        assertEquals(forward, reverse, "key set must not depend on input order");
        assertEquals(identity.key(METHOD, first), identity.key(METHOD, first), "repeatable");
        assertEquals(DeltaSignature.of(first), DeltaSignature.of(first), "repeatable");
    }

    @Test
    void deltaEqualityIsScopedToMethodHashAndDoesNotChangeTheStatusVocabulary() {
        // spec: C5#O6 — same semantic delta in another method does not duplicate; a killed finding
        // sharing a survivor's signature has no classification; MutantStatus remains 9 values.
        MutationDetails details = mutant(FIELD_WRITES, "removed the write to count", 42, 10);
        String delta = DeltaSignature.of(details);
        MutantKey first = MutantKey.of("hash-a", FIELD_WRITES, delta);
        MutantKey duplicate = MutantKey.of("hash-a", FIELD_WRITES_STRICT, delta);
        MutantKey otherMethod = MutantKey.of("hash-b", FIELD_WRITES, delta);
        MutantKey killed = MutantKey.of("hash-a", FIELD_WRITES_STRICT, delta);

        MutationFinding survivor = finding(first, MutantStatus.SURVIVED, fieldFacts());
        MutationFinding pair = finding(duplicate, MutantStatus.SURVIVED, fieldFacts());
        MutationFinding elsewhere = finding(otherMethod, MutantStatus.SURVIVED, fieldFacts());
        MutationFinding dead = finding(killed, MutantStatus.KILLED, fieldFacts());

        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(
                List.of(survivor, pair, elsewhere, dead));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(survivor, duplicates));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(pair, duplicates));
        assertEquals(Taxonomy.SURVIVED, Taxonomy.classify(elsewhere, duplicates),
                "the same delta in another method is not a duplicate");
        assertNull(Taxonomy.classify(dead, duplicates), "a killed finding has no classification");
        assertEquals(9, MutantStatus.values().length, "no new MutantStatus value");
        for (MutantStatus status : MutantStatus.values()) {
            assertNotEquals("INEFFECTIVE", status.name(), "classification stays derived, not a status");
        }
    }

    @Test
    void reportCountsBothDuplicateSurvivorsIneffectiveWithoutDroppingEither() {
        // spec: C5#O7 — a report of the duplicate pair counts two INEFFECTIVE findings and keeps
        // both findings (distinct operator ids, one shared semantic delta).
        String delta = DeltaSignature.of(
                mutant(FIELD_WRITES, "removed the write to count", 42, 15));
        MutationFinding first = finding(
                MutantKey.of("hash-a", FIELD_WRITES, delta), MutantStatus.SURVIVED, fieldFacts());
        MutationFinding second = finding(
                MutantKey.of("hash-a", FIELD_WRITES_STRICT, delta), MutantStatus.SURVIVED,
                fieldFacts());
        List<MutationFinding> findings = List.of(first, second);

        String html = ReportWriter.write(findings);

        assertEquals(2, findings.size(), "both mutants remain in the findings");
        assertTrue(html.contains("data-ineffective=\"2\""),
                "the taxonomy section counts both survivors INEFFECTIVE");
        assertEquals(delta, first.getKey().getDeltaSignature());
        assertEquals(delta, second.getKey().getDeltaSignature());
        assertNotEquals(first.getOperatorId(), second.getOperatorId());
    }

    @Test
    void streamStageUnderTwoOperatorsSharesTheResolvedLambdaTargetDelta() {
        // spec: C5#O8 — the same stream stage under REMOVE_STREAM_FILTER and its strict form
        // resolves the same constant-pool lambda target, so the pair shares one semantic delta and
        // the surviving pair in one method classifies INEFFECTIVE.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails swap = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        MutationDetails strict = onlyInMethod(
                streamMutants(StrictRemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        String expected = "sem:stream-filter-removed:"
                + LambdaIndexPredicates.class.getName() + ".keep@L" + swap.getLineNumber();
        assertEquals(expected, DeltaSignature.of(swap, index));
        assertEquals(expected, DeltaSignature.of(strict, index),
                "both operators on the same stage share the resolved lambda target delta");
        assertNotEquals(swap.getId(), strict.getId(), "the two operators still produce two mutants");

        DefaultMutantIdentity identity = new DefaultMutantIdentity();
        MutantKey swapKey = identity.key(
                methodSource("countMethodReference", swap), swap, index);
        MutantKey strictKey = identity.key(
                methodSource("countMethodReference", strict), strict, index);
        assertNotEquals(swapKey, strictKey, "operator id keeps the keys distinct");
        assertEquals(expected, swapKey.getDeltaSignature());
        assertEquals(expected, strictKey.getDeltaSignature());
        MutationFinding first = finding(swapKey, MutantStatus.SURVIVED, null);
        MutationFinding second = finding(strictKey, MutantStatus.SURVIVED, null);
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(List.of(first, second));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(first, duplicates));
        assertEquals(Taxonomy.INEFFECTIVE, Taxonomy.classify(second, duplicates));
    }

    @Test
    void lambdaAndMethodReferenceTargetsCollapseWithTheStageDeltaAcrossClasses() {
        // spec: C5#O9 — a boolean-return-true mutant inside the synthetic lambda or the cross-class
        // method reference gets the same stream-stage delta as the filter removal consuming it.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");

        MutationDetails methodRefFilter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        String methodRefDelta = DeltaSignature.of(methodRefFilter, index);
        MutationDetails keepTrue = booleanTrueMutant(
                LambdaIndexPredicates.class.getName() + "::keep",
                LambdaIndexPredicates.class.getName(), "keep",
                firstLineOfMethod(
                        rawClassBytes(LambdaIndexPredicates.class.getName()), "keep"),
                17);
        assertEquals(methodRefDelta, DeltaSignature.of(keepTrue, index),
                "a boolean-true mutant in the cross-class method reference collapses with the filter removal");

        MutationDetails inlineFilter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countInlineLambda");
        String inlineDelta = DeltaSignature.of(inlineFilter, index);
        Method lambda = Arrays.stream(LambdaIndexFixture.class.getDeclaredMethods())
                .filter(m -> m.isSynthetic() && m.getName().startsWith("lambda$countInlineLambda$"))
                .findFirst().orElseThrow();
        MutationDetails lambdaTrue = booleanTrueMutant(
                LambdaIndexFixture.class.getName() + "::" + lambda.getName(),
                LambdaIndexFixture.class.getName(), lambda.getName(),
                firstLineOfMethod(
                        rawClassBytes(LambdaIndexFixture.class.getName()), lambda.getName()),
                18);
        assertEquals(inlineDelta, DeltaSignature.of(lambdaTrue, index),
                "a boolean-true mutant inside the inline lambda collapses with its filter removal");
        assertTrue(inlineDelta.startsWith("sem:stream-filter-removed:"
                        + LambdaIndexFixture.class.getName() + ".lambda#L"),
                "the inline lambda target is canonicalised to its source line: " + inlineDelta);
    }

    @Test
    void distinctStagesAndDistinctLambdaTargetsKeepDistinctDeltas() {
        // spec: C5#O10 — varying only the stage or only the lambda target changes the signature;
        // a non-functional stage falls back to the "stream" target and stays stage-distinct.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails methodRefFilter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        MutationDetails inlineFilter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countInlineLambda");
        assertNotEquals(DeltaSignature.of(methodRefFilter, index),
                DeltaSignature.of(inlineFilter, index),
                "two filter calls consuming different lambdas are different deltas");

        MutationDetails skip = mutant(
                "bradley.REMOVE_STREAM_SKIP", "removed the Stream.skip stage", 50, 3);
        MutationDetails distinct = mutant(
                "bradley.REMOVE_STREAM_DISTINCT", "removed the Stream.distinct stage", 50, 3);
        MutationDetails skipOtherLine = mutant(
                "bradley.REMOVE_STREAM_SKIP", "removed the Stream.skip stage", 51, 4);
        assertEquals("sem:stream-skip-removed:stream@L50", DeltaSignature.of(skip, index));
        assertEquals("sem:stream-distinct-removed:stream@L50", DeltaSignature.of(distinct, index));
        assertNotEquals(DeltaSignature.of(skip, index), DeltaSignature.of(distinct, index));
        assertNotEquals(DeltaSignature.of(skip, index), DeltaSignature.of(skipOtherLine, index));
        MutationDetails plain = booleanTrueMutant(
                "com.example.Other::active", "com.example.Other", "active", 12, 5);
        assertEquals("sem:boolean-return-true:com.example.Other.active@L12",
                DeltaSignature.of(plain, index),
                "a boolean-true method not consumed by a stream keeps its own semantic effect");

        MutationDetails variablePredicate = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countWithEarlierLambda");
        assertEquals("sem:stream-filter-removed:stream@L" + variablePredicate.getLineNumber(),
                DeltaSignature.of(variablePredicate, index),
                "a filter fed a predicate variable does not attach an earlier lambda in the method");
    }

    @Test
    void trimmedDescriptionsAndSharedTargetsResolveDeterministically() {
        // spec: C5#O10, C5#O11 — description parsing tolerates surrounding whitespace, the strict
        // stream wording shares the stage delta, and a target reused at two sites picks the
        // lexicographically first site deterministically.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails spacedField = mutant(
                FIELD_WRITES, "  removed the write to  count  ", 42, 1);
        assertEquals("sem:field-write-removed:count@L42", DeltaSignature.of(spacedField, index));
        MutationDetails defaultWrite = mutant(
                FIELD_WRITES_STRICT,
                "replaced the value written to  total  with its default", 42, 1);
        assertEquals("sem:field-default-written:total@L42",
                DeltaSignature.of(defaultWrite, index));
        MutationDetails strictStream = mutant(
                RemoveStreamFilterMutator.ID,
                "removed the Stream.filter stage and its argument", 42, 1);
        assertEquals("sem:stream-filter-removed:stream@L42",
                DeltaSignature.of(strictStream, index));
        MutationDetails spacedBoolean = booleanTrueMutant(
                "  com.example.Other :: active  ", "com.example.Other", "active", 12, 5);
        assertEquals("sem:boolean-return-true:com.example.Other.active@L12",
                DeltaSignature.of(spacedBoolean, index));

        MutationDetails firstSite = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countOther");
        MutationDetails secondSite = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countAlphaOther");
        assertNotEquals(firstSite.getLineNumber(), secondSite.getLineNumber());
        String firstDelta = DeltaSignature.of(firstSite, index);
        String secondDelta = DeltaSignature.of(secondSite, index);
        assertNotEquals(firstDelta, secondDelta,
                "two sites consuming one target stay distinct by their line anchor");
        MutationDetails otherTrue = booleanTrueMutant(
                LambdaIndexPredicates.class.getName() + "::other",
                LambdaIndexPredicates.class.getName(), "other", 7, 9);
        assertEquals(secondDelta, DeltaSignature.of(otherTrue, index),
                "the shared target anchors on the first site in deterministic order");
    }

    @Test
    void bytecodeKeyerPassesTheConstantPoolIndexToTheIdentity() {
        // spec: C5#O8 — the production keyer builds the target index from the project class bytes
        // and passes it through, so a stream mutant's key carries the resolved lambda target.
        byte[] fixtureBytes = rawClassBytes(LambdaIndexFixture.class.getName());
        byte[] predicateBytes = rawClassBytes(LambdaIndexPredicates.class.getName());
        ClassPathIndex classIndex = ClassPathIndex.of(
                name -> LambdaIndexFixture.class.getName().equals(name) ? fixtureBytes
                        : LambdaIndexPredicates.class.getName().equals(name) ? predicateBytes : null,
                name -> null,
                Set.of(LambdaIndexFixture.class.getName(),
                        LambdaIndexPredicates.class.getName()));
        BytecodeKeyer keyer = new BytecodeKeyer(classIndex, new DefaultMutantIdentity());
        MutationDetails filter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        String expected = "sem:stream-filter-removed:"
                + LambdaIndexPredicates.class.getName() + ".keep@L" + filter.getLineNumber();
        assertEquals(expected, keyer.apply(filter).getDeltaSignature());
        assertEquals(expected, keyer.apply(filter).getDeltaSignature(),
                "the lazily built index is cached and stable");
    }

    @Test
    void identityDefaultKeyDelegatesToTheTwoArgumentKey() {
        // spec: C5#O12 — an identity that does not use the constant-pool index keeps the
        // pre-amendment key through the default overload.
        MutantIdentity twoArg = new MutantIdentity() {
            @Override
            public List<MutantAddress> addresses(
                    MethodSource method, List<MutationDetails> mutants) {
                return List.of();
            }

            @Override
            public MutantKey key(MethodSource method, MutationDetails mutant) {
                return MutantKey.of("hash", "op", "fallback");
            }
        };
        MutationDetails details = mutant(FIELD_WRITES, "removed the write to count", 42, 1);
        assertEquals(twoArg.key(METHOD, details),
                twoArg.key(METHOD, details, LambdaTargetIndex.empty()),
                "the default three-argument key delegates to the identity's own key");
    }

    @Test
    void lambdaStreamSignaturesAreDeterministicAndOrderIndependent() {
        // spec: C5#O11 — class scan order and instruction indexes do not enter the signature; two
        // scans of the same classes produce byte-identical deltas.
        List<String> forward = List.of(
                LambdaIndexFixture.class.getName(),
                LambdaIndexPredicates.class.getName());
        List<String> reverse = new ArrayList<>(forward);
        Collections.reverse(reverse);
        LambdaTargetIndex first = LambdaTargetIndex.scan(DeltaSignatureTest::rawClassBytes, forward);
        LambdaTargetIndex second = LambdaTargetIndex.scan(DeltaSignatureTest::rawClassBytes, reverse);

        MutationDetails filter = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countMethodReference");
        String delta = DeltaSignature.of(filter, first);
        assertEquals(delta, DeltaSignature.of(filter, second),
                "class scan order must not change the signature");
        assertEquals(delta, DeltaSignature.of(filter, first), "repeated derivation is byte-identical");
        MutationDetails sameSite = new MutationDetails(
                new MutationIdentifier(
                        filter.getId().getLocation(), ints(999), filter.getId().getMutator()),
                filter.getFilename(), filter.getDescription(), filter.getLineNumber(), 0);
        assertEquals(delta, DeltaSignature.of(sameSite, first),
                "the instruction index does not enter the semantic stream signature");
    }

    @Test
    void streamTargetResolutionFallsBackTotallyWithoutBytesOrIndex() {
        // spec: C5#O12 — no index, an empty index or malformed class bytes still yield a non-empty
        // signature and never throw; missing line and unknown descriptions keep the positional reasons.
        MutationDetails filter = mutant(
                RemoveStreamFilterMutator.ID, "removed the Stream.filter stage", 42, 7);
        assertEquals("sem:stream-filter-removed:stream@L42", DeltaSignature.of(filter));
        LambdaTargetIndex emptyIndex = LambdaTargetIndex.empty();
        assertNull(emptyIndex.lambdaTargetAt("a", "b", "c", 1, "filter"));
        assertNull(emptyIndex.siteOf("a.b"));
        assertEquals("sem:stream-filter-removed:stream@L42",
                DeltaSignature.of(filter, emptyIndex));

        LambdaTargetIndex malformed = LambdaTargetIndex.scan(
                name -> new byte[] {1, 2, 3}, List.of("bad.Class"));
        assertNull(malformed.lambdaTargetAt("bad.Class", "run", "()V", 1, "filter"));
        assertNull(malformed.siteOf("bad.Class.keep"));
        assertEquals("sem:stream-filter-removed:stream@L42",
                DeltaSignature.of(filter, malformed));

        MutationDetails noLine = mutant(
                RemoveStreamFilterMutator.ID, "removed the Stream.filter stage", 0, 7);
        assertEquals("pos:7#no-source-line", DeltaSignature.of(noLine));
        MutationDetails generic = mutant("negate", "negated conditional", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(generic));
        MutationDetails malformedBoolean = mutant(
                "returns", "replaced boolean return with true for nonsense", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(malformedBoolean));
    }

    @Test
    void arithmeticLambdaMutationResolvesTheCanonicalLambdaTarget() {
        // spec: C5#O13 — a MathMutator arithmetic description carries no target, so the
        // target comes from the mutant's own location and a synthetic lambda resolves to its owner
        // and body source line, never the compiler ordinal; the instruction index never enters.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails addition = lambdaMutant(
                mutantsFor(MathMutator.MATH, LambdaIndexFixture.class), "lambda$mapIncrement$");
        assertEquals("Replaced integer addition with subtraction", addition.getDescription());
        String target = LambdaIndexFixture.class.getName() + ".lambda#L"
                + firstLineOfMethod(
                        rawClassBytes(LambdaIndexFixture.class.getName()), addition.getMethod());
        String expected = "sem:arithmetic-replaced-integer-addition-to-subtraction:" + target
                + "@L" + addition.getLineNumber();
        assertEquals(expected, DeltaSignature.of(addition, index));
        MutationDetails otherIndex = new MutationDetails(
                new MutationIdentifier(
                        addition.getId().getLocation(), ints(999), addition.getId().getMutator()),
                addition.getFilename(), addition.getDescription(), addition.getLineNumber(), 0);
        assertEquals(expected, DeltaSignature.of(otherIndex, index),
                "the instruction index does not enter the arithmetic signature");
        assertEquals("sem:arithmetic-replaced-integer-addition-to-subtraction:"
                        + LambdaIndexFixture.class.getName() + "." + addition.getMethod()
                        + "@L" + addition.getLineNumber(),
                DeltaSignature.of(addition),
                "without an index the form stays total using the raw owner.method target");

        MutationDetails plain = mutant(
                "org.pitest.mutationtest.engine.gregor.mutators.MathMutator",
                "Replaced integer addition with subtraction", 42, 3);
        assertEquals("sem:arithmetic-replaced-integer-addition-to-subtraction:com.example.Foo.run@L42",
                DeltaSignature.of(plain, index),
                "a non-lambda method anchors on its own method target");
    }

    @Test
    void nonBooleanReturnDescriptionsResolveCanonicalTargetsAcrossClasses() {
        // spec: C5#O14 — a string-return description from EmptyObjectReturnValsMutator carries the
        // target in its wording; the synthetic lambda target canonicalises to owner + body line and
        // a cross-class method target keeps its dotted owner and method name.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails emptyString = lambdaMutant(
                mutantsFor(EmptyObjectReturnValsMutator.EMPTY_RETURNS, LambdaIndexFixture.class),
                "lambda$mapLabel$");
        assertTrue(emptyString.getDescription().startsWith("replaced return value with \"\" for "),
                emptyString.getDescription());
        String lambdaTarget = LambdaIndexFixture.class.getName() + ".lambda#L"
                + firstLineOfMethod(
                        rawClassBytes(LambdaIndexFixture.class.getName()), emptyString.getMethod());
        assertEquals("sem:return-empty-string:" + lambdaTarget + "@L" + emptyString.getLineNumber(),
                DeltaSignature.of(emptyString, index));

        MutationDetails methodReference = mutant(
                "org.pitest.mutationtest.engine.gregor.mutators.returns.EmptyObjectReturnValsMutator",
                "replaced return value with \"\" for com.example.Other::label", 17, 4);
        assertEquals("sem:return-empty-string:com.example.Other.label@L17",
                DeltaSignature.of(methodReference, index));
        MutationDetails syntheticNamed = new MutationDetails(
                new MutationIdentifier(
                        new Location(
                                ClassName.fromString(LambdaIndexFixture.class.getName()),
                                emptyString.getMethod(),
                                emptyString.getId().getLocation().getMethodDesc()),
                        ints(5),
                        "org.pitest.mutationtest.engine.gregor.mutators.returns.EmptyObjectReturnValsMutator"),
                "Fixture.java",
                "replaced return value with \"\" for " + LambdaIndexFixture.class.getName()
                        + "::" + emptyString.getMethod(),
                31, 0);
        assertEquals("sem:return-empty-string:" + LambdaIndexFixture.class.getName()
                        + ".lambda#L" + firstLineOfMethod(
                                rawClassBytes(LambdaIndexFixture.class.getName()),
                                emptyString.getMethod()) + "@L31",
                DeltaSignature.of(syntheticNamed, index),
                "a description naming a synthetic lambda canonicalises to the body source line");
    }

    @Test
    void nonBooleanEffectsKeepTheirOwnSignatureAndDoNotCollapseWithStageRemoval() {
        // spec: C5#O15 — non-boolean effects are semantic but not equivalent to removing a stream
        // stage; distinct values, targets and lines stay distinct, and the existing boolean-true
        // stage collapse is unchanged.
        LambdaTargetIndex index = lambdaIndex("LambdaIndexFixture", "LambdaIndexPredicates");
        MutationDetails removal = onlyInMethod(
                streamMutants(RemoveStreamFilterMutator.ID, LambdaIndexFixture.class),
                "countInlineLambda");
        String stageDelta = DeltaSignature.of(removal, index);
        Method lambda = Arrays.stream(LambdaIndexFixture.class.getDeclaredMethods())
                .filter(m -> m.isSynthetic() && m.getName().startsWith("lambda$countInlineLambda$"))
                .findFirst().orElseThrow();
        MutationDetails stringInPredicate = new MutationDetails(
                new MutationIdentifier(
                        new Location(
                                ClassName.fromString(LambdaIndexFixture.class.getName()),
                                lambda.getName(), "()Z"),
                        ints(21),
                        "org.pitest.mutationtest.engine.gregor.mutators.returns.EmptyObjectReturnValsMutator"),
                "Fixture.java",
                "replaced return value with \"\" for " + LambdaIndexFixture.class.getName()
                        + "::" + lambda.getName(),
                removal.getLineNumber(), 0);
        String stringDelta = DeltaSignature.of(stringInPredicate, index);
        assertNotEquals(stageDelta, stringDelta,
                "a string-return effect in the predicate is not a filter removal");
        assertTrue(stringDelta.startsWith("sem:return-empty-string:"));

        MutationDetails zero = mutant("returns",
                "replaced int return with 0 for com.example.Other::size", 17, 1);
        MutationDetails boxedZero = mutant("returns",
                "replaced Long return value with 0L for com.example.Other::count", 17, 1);
        MutationDetails falseReturn = mutant("returns",
                "replaced boolean return with false for com.example.Other::active", 17, 1);
        MutationDetails nullReturn = mutant("returns",
                "replaced return value with null for com.example.Other::label", 17, 1);
        MutationDetails emptyList = mutant("returns",
                "replaced return value with Collections.emptyList for com.example.Other::items", 17, 1);
        MutationDetails emptyMap = mutant("returns",
                "replaced return value with Collections.emptyMap for com.example.Other::index", 17, 1);
        MutationDetails emptyOptional = mutant("returns",
                "replaced return value with Optional.empty for com.example.Other::first", 17, 1);
        MutationDetails emptyStream = mutant("returns",
                "replaced return value with Stream.empty for com.example.Other::values", 17, 1);
        assertEquals("sem:return-zero:com.example.Other.size@L17", DeltaSignature.of(zero, index));
        assertEquals("sem:return-zero:com.example.Other.count@L17",
                DeltaSignature.of(boxedZero, index), "primitive and boxed zero share one effect");
        assertEquals("sem:boolean-return-false:com.example.Other.active@L17",
                DeltaSignature.of(falseReturn, index));
        assertEquals("sem:return-null:com.example.Other.label@L17",
                DeltaSignature.of(nullReturn, index));
        assertEquals("sem:return-empty-list:com.example.Other.items@L17",
                DeltaSignature.of(emptyList, index));
        assertEquals("sem:return-empty-map:com.example.Other.index@L17",
                DeltaSignature.of(emptyMap, index));
        assertEquals("sem:return-empty-optional:com.example.Other.first@L17",
                DeltaSignature.of(emptyOptional, index));
        assertEquals("sem:return-empty-stream:com.example.Other.values@L17",
                DeltaSignature.of(emptyStream, index));

        MutationDetails otherLine = mutant("returns",
                "replaced int return with 0 for com.example.Other::size", 18, 1);
        assertNotEquals(DeltaSignature.of(zero, index), DeltaSignature.of(otherLine, index),
                "the source line anchors two returns in one method");
    }

    @Test
    void malformedArithmeticAndReturnDescriptionsKeepThePositionalFallbackTotal() {
        // spec: C5#O16 — unrecognised or malformed arithmetic/return wordings fall back with
        // #no-target (or #no-source-line when the line is missing) and never throw or drop a mutant.
        MutationDetails badReturn = mutant(
                "returns", "replaced int return with 0 for nonsense", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(badReturn));
        MutationDetails badArithmetic = mutant(
                "math", "Replaced BigDecimal#add with BigDecimal#subtract.", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(badArithmetic));
        MutationDetails noTo = mutant("math", "Replaced integer addition with ", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(noTo));
        MutationDetails noLine = mutant("math",
                "Replaced integer addition with subtraction", 0, 7);
        assertEquals("pos:7#no-source-line", DeltaSignature.of(noLine));
        MutationDetails unknown = mutant("negate", "negated conditional", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(unknown));
        MutationDetails blankReturn = mutant("returns",
                "replaced return value with \"\" for  ", 42, 7);
        assertEquals("pos:7#no-target", DeltaSignature.of(blankReturn));
    }

    // ---------------------------------------------------------------- lambda/stream index harness

    private static LambdaTargetIndex lambdaIndex(String... simpleNames) {
        List<String> names = new ArrayList<>();
        for (String simple : simpleNames) {
            names.add("bradley.pit.identity.DeltaSignatureTest$" + simple);
        }
        return LambdaTargetIndex.scan(DeltaSignatureTest::rawClassBytes, names);
    }

    private static byte[] rawClassBytes(String name) {
        return classBytes(name).orElse(null);
    }

    private static Optional<byte[]> classBytes(String name) {
        try (InputStream in = DeltaSignatureTest.class.getResourceAsStream(
                "/" + name.replace('.', '/') + ".class")) {
            return null == in ? Optional.empty() : Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static List<MutationDetails> streamMutants(String operatorId, Class<?> fixture) {
        final MethodMutatorFactory factory = RemoveStreamFilterMutator.ID.equals(operatorId)
                ? new RemoveStreamFilterMutator()
                : new StrictRemoveStreamFilterMutator();
        return mutantsFor(factory, fixture);
    }

    private static List<MutationDetails> mutantsFor(
            MethodMutatorFactory factory, Class<?> fixture) {
        MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return Collections.singletonList(factory);
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration)
                .createMutator(DeltaSignatureTest::classBytes)
                .findMutations(ClassName.fromString(fixture.getName()));
    }

    private static MutationDetails onlyInMethod(List<MutationDetails> mutants, String method) {
        return mutants.stream()
                .filter(m -> method.equals(m.getMethod()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "no mutant in " + method + ": " + mutants));
    }

    private static MutationDetails lambdaMutant(List<MutationDetails> mutants, String prefix) {
        return mutants.stream()
                .filter(m -> m.getMethod().startsWith(prefix))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "no lambda mutant with prefix " + prefix + ": " + mutants));
    }

    private static MethodSource methodSource(String methodName, MutationDetails mutant) {
        return MethodSource.of(
                LambdaIndexFixture.class.getName(),
                methodName,
                mutant.getId().getLocation().getMethodDesc(),
                "closure");
    }

    private static MutationDetails booleanTrueMutant(
            String target, String owner, String methodName, int line, int index) {
        Location location = new Location(ClassName.fromString(owner), methodName, "()Z");
        MutationIdentifier id = new MutationIdentifier(
                location, ints(index),
                "org.pitest.mutationtest.engine.gregor.mutators.returns.BooleanTrueReturnValsMutator");
        return new MutationDetails(
                id, "Fixture.java", "replaced boolean return with true for " + target, line, 0);
    }

    private static int firstLineOfMethod(byte[] bytes, String methodName) {
        final int[] line = {0};
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(
                    int access, String name, String desc, String signature, String[] exceptions) {
                if (!name.equals(methodName)) {
                    return null;
                }
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitLineNumber(int value, Label start) {
                        if (line[0] == 0) {
                            line[0] = value;
                        }
                    }
                };
            }
        }, 0);
        return line[0];
    }

    /** A method reference target in another class: the stream stage resolves across the boundary. */
    static final class LambdaIndexPredicates {

        static boolean keep(int value) {
            return value > 0;
        }

        static boolean other(int value) {
            return value < 10;
        }
    }

    /** A stream fixture with a cross-class method reference and an inline lambda. */
    static final class LambdaIndexFixture {

        static long countMethodReference() {
            return java.util.stream.Stream.of(1, 2, 3)
                    .filter(LambdaIndexPredicates::keep)
                    .count();
        }

        static long countInlineLambda() {
            return java.util.stream.Stream.of(1, 2, 3)
                    .filter(value -> value > 0)
                    .count();
        }

        static long countWithEarlierLambda(java.util.function.Predicate<Integer> predicate) {
            java.util.function.Predicate<Integer> unused = value -> value > 0;
            return java.util.stream.Stream.of(1, 2, 3)
                    .filter(predicate)
                    .count();
        }

        static long countOther() {
            return java.util.stream.Stream.of(7, 8)
                    .filter(LambdaIndexPredicates::other)
                    .count();
        }

        static long countAlphaOther() {
            return java.util.stream.Stream.of(4, 5, 6)
                    .filter(LambdaIndexPredicates::other)
                    .count();
        }

        static java.util.List<Integer> mapIncrement(java.util.List<Integer> values) {
            return values.stream()
                    .map(value -> value + 1)
                    .collect(java.util.stream.Collectors.toList());
        }

        static java.util.List<String> mapLabel(java.util.List<Integer> values) {
            return values.stream()
                    .map(value -> value.toString())
                    .collect(java.util.stream.Collectors.toList());
        }
    }
}
