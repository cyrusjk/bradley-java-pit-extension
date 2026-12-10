/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.metrics;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Tests for the P6.6 coverage-event value object: it carries one class's raw line-coverage facts,
 * from which any ratio or run-level aggregate is derived downstream.
 */
class CoverageEventTest {

    @Test
    void accessorsReturnTheStoredValues() {
        // spec: P6.6#O9 — a coverage event carries the class name and its raw covered/total line
        // counts, so a caller can build the per-class line from them.
        CoverageEvent event =
                CoverageEvent.of("2026-12-10T14:03:22Z", "abc123", "stake.Staked", 10, 25);

        assertEquals("2026-12-10T14:03:22Z", event.timestamp());
        assertEquals("abc123", event.commit());
        assertEquals("stake.Staked", event.className());
        assertEquals(10, event.coveredLines());
        assertEquals(25, event.totalLines());
    }
}
