package domain;

import bradley.annotations.Domain;
import org.junit.jupiter.api.Test;

class DomainGroupingTest {

    @Test
    @Domain("payments")
    void paymentsSurvivorIsLabelled() {
        // Call the method but don't assert, so the mutant survives. The @Domain labels it.
        DomainTarget.paymentsSurvivor();
    }

    @Test
    @Domain("critical")
    void criticalSurvivorIsLabelled() {
        // Call the method but don't assert, so the mutant survives. The @Domain labels it.
        DomainTarget.criticalSurvivor();
    }

    @Test
    void ungroupedSurvivorHasNoLabel() {
        // Call the method but don't assert, so the mutant survives. No @Domain, so it is ungrouped.
        DomainTarget.ungroupedSurvivor();
    }

    @Test
    void serviceSurvivorInheritsPackageDomain() {
        // Call the method but don't assert, so the mutant survives. The package-level @Domain
        // ("service") from package-info.java applies.
        DomainTarget.serviceSurvivor();
    }
}