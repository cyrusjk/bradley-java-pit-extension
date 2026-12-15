package mutate;

import bradley.annotations.Mutate;
import bradley.annotations.MutateScope;
import org.junit.jupiter.api.Test;

class MutatePolicyTest {

    @Test
    @Mutate(operators = {"MATH"})
    void narrowedValue() {
        MutateTarget.narrowed(5);
    }

    @Test
    @Mutate(operators = {"CONDITIONALS_BOUNDARY"}, scope = MutateScope.WIDEN)
    void widenedComparison() {
        MutateTarget.widened(1, 2);
    }

    @Test
    void unannotatedValue() {
        MutateTarget.unannotated(5);
    }

    @Test
    @Mutate(operators = {"MATH"})
    void overlapFirst() {
        MutateTarget.overlap(1);
    }

    @Test
    @Mutate(operators = {"bradley.SCREENING_ZERO"})
    void overlapSecond() {
        MutateTarget.overlap(2);
    }
}
