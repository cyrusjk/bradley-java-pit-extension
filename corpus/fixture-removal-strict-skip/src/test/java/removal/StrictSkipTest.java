package removal;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class StrictSkipTest {

    @Test
    void skipIsObservable() {
        assertEquals(3L, StrictSkip.skippedCount(List.of(3, 1, 3, 2, 3)), "skip drops the head");
    }
}
