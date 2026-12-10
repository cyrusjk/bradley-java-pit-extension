/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import bradley.pit.history.MutantStatus;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P6.6 metrics-event value object, derived from
 * {@code docs/contracts/P6.6.md} and the S1 skeleton's public API only. Every test that reaches
 * {@link MetricsEvent#of} is red with {@link UnsupportedOperationException} until S5 lands.
 */
class MetricsEventTest {

    private static Map<MutantStatus, Integer> statuses(Object... pairs) {
        Map<MutantStatus, Integer> map = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((MutantStatus) pairs[i], (Integer) pairs[i + 1]);
        }
        return map;
    }

    // ---------------------------------------------------------------- O7

    @Test
    void ofRejectsMutantTotalDisagreeingWithStatusSum() {
        // spec: P6.6#O7 — mutantTotal must equal the sum of the statuses counts; a mismatch throws
        // IllegalArgumentException rather than producing an event that disagrees with itself.
        assertThrows(IllegalArgumentException.class,
                () -> MetricsEvent.of("2026-12-10T14:03:22Z", "abc123", 100L, 3, 0.5, 0.8,
                        statuses(MutantStatus.KILLED, 1, MutantStatus.SURVIVED, 1)),
                "mutantTotal 3 != sum 2 must be rejected");
    }

    @Test
    void ofAcceptsMutantTotalMatchingStatusSum() {
        // spec: P6.6#O7 — a well-formed event (mutantTotal equals the sum of the statuses counts) is
        // accepted, never rejected as a false positive.
        MetricsEvent event = MetricsEvent.of("2026-12-10T14:03:22Z", "abc123", 100L, 3, 0.5, 0.8,
                statuses(MutantStatus.KILLED, 2, MutantStatus.SURVIVED, 1));
        assertEquals(3, event.mutantTotal(), "the sum 2 + 1 == 3 matches mutantTotal");
    }

    // --------------------------------------------------------------- Surface

    @Test
    void accessorsReturnTheStoredValues() {
        // spec: P6.6#O1 — the value object returns exactly the values given to of(), so a caller can
        // build the JSON line from them.
        Map<MutantStatus, Integer> statuses =
                statuses(MutantStatus.KILLED, 2, MutantStatus.SURVIVED, 1);
        MetricsEvent event = MetricsEvent.of(
                "2026-12-10T14:03:22Z", "abc123", 150L, 3, 0.6666667, 0.85, statuses);

        assertEquals("2026-12-10T14:03:22Z", event.timestamp());
        assertEquals("abc123", event.commit());
        assertEquals(150L, event.durationMs());
        assertEquals(3, event.mutantTotal());
        assertEquals(0.6666667, event.score(), 1e-9);
        assertEquals(0.85, event.coverage(), 1e-9);
        assertEquals(statuses, event.statuses());
    }

    @Test
    void commitMayBeNull() {
        // spec: P6.6#O5 — commit is nullable (null when git is unavailable); of() accepts null and
        // commit() returns it, so the line can carry "commit": null.
        MetricsEvent event = MetricsEvent.of("2026-12-10T14:03:22Z", null, 100L, 1, 0.0, 0.0,
                statuses(MutantStatus.SURVIVED, 1));
        assertNull(event.commit());
    }

    @Test
    void scoreStoresTheValueItIsGiven() {
        // spec: P6.6#O2 — the event stores the score it is handed, whatever it is; the
        // killed/(killed+survived) computation is the listener's wiring, not this value object.
        MetricsEvent event = MetricsEvent.of("2026-12-10T14:03:22Z", "abc123", 100L, 2, 0.5, 0.0,
                statuses(MutantStatus.KILLED, 1, MutantStatus.SURVIVED, 1));
        assertEquals(0.5, event.score(), 1e-9);
    }
}
