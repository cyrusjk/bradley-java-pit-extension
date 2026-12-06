package screening;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ScreeningsTest {

    @Test
    void screeningMutantsReturnTheLatticeValue() {
        assertEquals(42, Screenings.count(), "SCREENING_ZERO returns 0");
        assertEquals(7L, Screenings.total(), "SCREENING_ZERO returns 0L");
        assertTrue(Screenings.ready(), "SCREENING_BOOLEAN returns false");
        assertEquals("hello", Screenings.label(), "SCREENING_EMPTY returns \"\"");
        assertEquals(2, Screenings.names().size(), "SCREENING_EMPTY returns an empty list");
        assertNotNull(Screenings.nothing(), "SCREENING_NULL returns null");
        Screenings.seen = 0; // deterministic: the coverage phase may have already run reset()
        Screenings.reset();
        assertEquals(1, Screenings.seen, "SCREENING_VOID removes the side effect");
    }
}
