package report;

import static org.junit.jupiter.api.Assertions.assertEquals;

import bradley.annotations.Domain;
import bradley.annotations.Survivable;
import org.junit.jupiter.api.Test;

class ReportFixtureTest {

    @Test
    void exactValueIsExact() {
        assertEquals(42, ReportTarget.exactValue());
    }

    @Test
    @Domain("payments")
    @Survivable(mutators = {"bradley.SCREENING_ZERO"}, text = "summary figure stays until the redesign")
    void acknowledgedValueIsTouched() {
        ReportTarget.acknowledgedValue();
    }

    @Test
    void plainValueIsTouched() {
        ReportTarget.plainValue();
    }

    @Test
    @Survivable(text = "the scan is bounded by its limit")
    void scanWorkReturnsTheTotal() {
        assertEquals(2 * 499500, ReportTarget.scanWork(2));
    }
}
