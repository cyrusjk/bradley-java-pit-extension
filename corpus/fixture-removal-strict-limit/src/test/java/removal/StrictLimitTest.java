package removal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class StrictLimitTest {

    @Test
    void limitIsObservable() {
        assertEquals(2L, StrictLimit.limitedCount(List.of(3, 1, 3, 2, 3)), "limit truncates");
    }
}
