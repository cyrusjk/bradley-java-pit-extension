package removal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class StagesTest {

    private static final List<Integer> XS = List.of(3, 1, 3, 2, 3);

    @Test
    void sortedIsObservable() {
        assertEquals(List.of(1, 2, 3, 3, 3), Stages.sortedOnes(XS), "sorted reorders");
    }

    @Test
    void distinctIsObservable() {
        assertEquals(3L, Stages.distinctCount(XS), "distinct collapses duplicates");
    }

    @Test
    void limitIsObservable() {
        assertEquals(2L, Stages.limitedCount(XS), "limit truncates");
    }

    @Test
    void skipIsObservable() {
        assertEquals(3L, Stages.skippedCount(XS), "skip drops the head");
    }
}
