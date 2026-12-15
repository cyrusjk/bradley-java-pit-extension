package sarif;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class SarifFixtureTest {

    @Test
    void exactValueIsExact() {
        assertEquals(42, SarifTarget.exactValue());
    }

    @Test
    void plainValueIsTouched() {
        SarifTarget.plainValue();
    }

    @Test
    void scanWorkReturnsTheTotal() {
        assertEquals(2 * 499500, SarifTarget.scanWork(2));
    }
}
