package survivable;

import bradley.annotations.Survivable;
import org.junit.jupiter.api.Test;

class SurvivableExclusionTest {

    @Test
    @Survivable(mutators = {"bradley.SCREENING_ZERO"})
    void listedSurvivorIsAcknowledged() {
        // Call the method but don't assert, so the mutant survives. The annotation acknowledges it.
        SurvivableTarget.listedSurvivor();
    }

    @Test
    @Survivable(mutators = {"bradley.SCREENING_EMPTY"})
    void unlistedSurvivorStillCounts() {
        // Call the method but don't assert, so the mutant survives. The annotation lists a different operator.
        SurvivableTarget.unlistedSurvivor();
    }

    @Test
    @Survivable(mutators = {})
    void emptyAnnotationIsInert() {
        // Call the method but don't assert, so the mutant survives. The annotation is empty, so it is inert.
        SurvivableTarget.emptyAnnotationSurvivor();
    }

    @Test
    void unannotatedSurvivorCounts() {
        // Call the method but don't assert, so the mutant survives. No annotation, so it counts normally.
        SurvivableTarget.unannotatedSurvivor();
    }
}