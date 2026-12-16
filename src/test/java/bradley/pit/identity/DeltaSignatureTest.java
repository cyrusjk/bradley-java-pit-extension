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
import bradley.pit.report.Taxonomy;
import bradley.pit.stake.Stake;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.MutationIdentifier;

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
}
