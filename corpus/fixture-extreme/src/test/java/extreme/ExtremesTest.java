package extreme;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ExtremesTest {

    @Test
    void extremeMutantsReturnTheLatticeValue() {
        assertEquals(42, Extremes.count(), "EXTREME_ZERO returns 0");
        assertEquals(7L, Extremes.total(), "EXTREME_ZERO returns 0L");
        assertTrue(Extremes.ready(), "EXTREME_BOOLEAN returns false");
        assertEquals("hello", Extremes.label(), "EXTREME_EMPTY returns \"\"");
        assertEquals(2, Extremes.names().size(), "EXTREME_EMPTY returns an empty list");
        assertNotNull(Extremes.nothing(), "EXTREME_NULL returns null");
        Extremes.seen = 0; // deterministic: the coverage phase may have already run reset()
        Extremes.reset();
        assertEquals(1, Extremes.seen, "EXTREME_VOID removes the side effect");
    }
}
