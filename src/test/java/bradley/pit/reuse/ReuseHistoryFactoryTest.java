/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reuse;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Acceptance tests for the P6.5 {@code verifyRate} feature-parameter parsing in
 * {@link ReuseHistoryFactory}, derived from {@code docs/history/contracts/P6.5.md}. Each test names the
 * contract clause it encodes — {@code P6.5 failure behaviour} — in its {@code spec:} line.
 */
class ReuseHistoryFactoryTest {

    @Test
    void nanRateIsTreatedAsZero() {
        // spec: P6.5 failure behaviour — a not-a-number verifyRate is treated as 0 (off), never NaN.
        assertEquals(0.0, ReuseHistoryFactory.parseRate("NaN"));
    }

    @Test
    void unparsableRateIsTreatedAsZero() {
        // spec: P6.5 failure behaviour — an unparsable verifyRate is treated as 0 (off).
        assertEquals(0.0, ReuseHistoryFactory.parseRate("not-a-number"));
    }
}
