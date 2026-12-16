/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P4.4 structural-analyses contract, derived from
 * {@code docs/history/contracts/P4.4.md} and the public types only. Test-cluster redundancy is deferred
 * (the single killing test yields disjoint kill sets, so "identical kill sets" cannot fire), so
 * these cover orphan tests, equivalence clusters, and the operator-role matrix. Each test names
 * the contract row it encodes — {@code P4.4#O<n>} or {@code P4.4#I<n>} — in its {@code spec:} line.
 */
class StructuralAnalysesTest {

    private static final String ORDER = "ORDER";

    private static MutantKey key(String hash, String op, String sig) {
        return MutantKey.of(hash, op, sig);
    }

    private static MutantAddress addr(String className, String op) {
        return MutantAddress.of(className, "run", "()V", 10, op, 0);
    }

    // --- SurvivalRate (green) -------------------------------------------------------------

    @Test
    void survivalRateRatioIsSurvivedOverTotal() {
        // spec: P4.4 — ratio() is survived / (killed + survived).
        assertEquals(0.8, SurvivalRate.of(2, 8).getRatio(), 1e-9, "2 killed, 8 survived -> 0.8");
        assertEquals(0.0, SurvivalRate.of(5, 0).getRatio(), 1e-9, "all killed -> 0.0");
        assertEquals(1.0, SurvivalRate.of(0, 3).getRatio(), 1e-9, "all survived -> 1.0");
    }

    @Test
    void survivalRateOfZeroZeroIsNotANumber() {
        // spec: P4.4 — a (class, operator) cell with no scorable mutants (killed == survived == 0)
        // is NaN, never 0.0 or a division-by-zero error.
        assertTrue(Double.isNaN(SurvivalRate.of(0, 0).getRatio()), "0 killed + 0 survived -> NaN");
    }

    // --- O2: orphan tests ----------------------------------------------------------------

    @Test
    void testKillingNothingIsAnOrphan() {
        // spec: P4.4#O1 — a test killing no mutant is an orphan; allTests supplies the orphan even
        // though no mutant names it as its killer. A test that kills a mutant is not an orphan.
        MutantKey m1 = key("h1", "bradley.FIELD_WRITES", "s1");
        Map<MutantKey, MutantResult> results =
                Map.of(m1, MutantResult.of(MutantStatus.KILLED, "T1"));
        Map<MutantKey, MutantAddress> addresses =
                Map.of(m1, addr("com.example.Foo", "bradley.FIELD_WRITES"));

        StructuralAnalyses a = StructuralAnalyses.of(results, addresses, Set.of("T1", "T2"));

        assertTrue(a.getOrphanTests().contains("T2"), "T2 kills nothing -> orphan");
        assertFalse(a.getOrphanTests().contains("T1"), "T1 kills a mutant -> not an orphan");
    }

    // --- O3: equivalence clusters --------------------------------------------------------

    @Test
    void survivorsSharingOneDeltaSignatureFormOneEquivalenceCluster() {
        // spec: P4.4#O2, P4.4#I2 — N survivors sharing one delta signature yield one equivalence
        // cluster of size N (one adjudication, not N). Distinct methodContentHash/operatorId keep
        // the keys distinct so only the shared deltaSignature can bind them.
        MutantKey s1 = key("h1", "bradley.FIELD_WRITES", "sig-shared");
        MutantKey s2 = key("h2", "bradley.FIELD_WRITES", "sig-shared");
        MutantKey s3 = key("h3", "bradley.FIELD_WRITES", "sig-shared");
        Map<MutantKey, MutantResult> results =
                Map.of(
                        s1, MutantResult.of(MutantStatus.SURVIVED, null),
                        s2, MutantResult.of(MutantStatus.SURVIVED, null),
                        s3, MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantAddress> addresses =
                Map.of(
                        s1, addr("com.example.Foo", "bradley.FIELD_WRITES"),
                        s2, addr("com.example.Foo", "bradley.FIELD_WRITES"),
                        s3, addr("com.example.Foo", "bradley.FIELD_WRITES"));

        StructuralAnalyses a = StructuralAnalyses.of(results, addresses, Set.of());
        List<Set<MutantKey>> clusters = a.equivalenceClusters();

        assertEquals(1, clusters.size(), "one shared delta signature -> one cluster");
        assertEquals(
                Set.of(s1, s2, s3), clusters.get(0), "that cluster holds all three survivors");
    }

    // --- O4: operator-role matrix --------------------------------------------------------

    @Test
    void classWithAllOrderRoleMutantsSurvivingShowsHundredPercentCell() {
        // spec: P4.4#O3 — a class whose ORDER-role mutants all survive must show a 100%-survived
        // cell for (class, ORDER), keyed by MutantAddress.getClassName() then the key's operatorId.
        MutantKey o1 = key("h1", ORDER, "s1");
        MutantKey o2 = key("h2", ORDER, "s2");
        Map<MutantKey, MutantResult> results =
                Map.of(
                        o1, MutantResult.of(MutantStatus.SURVIVED, null),
                        o2, MutantResult.of(MutantStatus.SURVIVED, null));
        Map<MutantKey, MutantAddress> addresses =
                Map.of(o1, addr("com.example.Ordered", ORDER), o2,
                        addr("com.example.Ordered", ORDER));

        StructuralAnalyses a = StructuralAnalyses.of(results, addresses, Set.of());
        Map<String, Map<String, SurvivalRate>> matrix = a.operatorRoleMatrix();

        SurvivalRate cell = matrix.get("com.example.Ordered").get(ORDER);
        assertEquals(0, cell.getKilled(), "no ORDER mutant is killed");
        assertEquals(2, cell.getSurvived(), "both ORDER mutants survive");
        assertEquals(1.0, cell.getRatio(), 1e-9, "100% survived for (class, ORDER)");
    }
}
