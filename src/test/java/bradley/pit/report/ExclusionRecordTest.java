/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.history.MutantStatus;
import org.junit.jupiter.api.Test;

/** The exclusion record's value semantics and rendering (contract P3.5). */
class ExclusionRecordTest {

    private static ExclusionRecord record(String pattern, String className, String methodName) {
        return ExclusionRecord.of(
                pattern, className, methodName, "bradley.FIELD_WRITES", MutantStatus.KILLED);
    }

    @Test
    void valueEqualityAndHashCodeFollowAllFiveFields() {
        // spec: P3.5#O5, P3.5 Surface — the record is an immutable value over all five fields,
        // its address is Class#method, and its hashCode derives from the fields.
        // spec: P3.5#O10 — the exclusion record carries pattern, address, operator and status.
        ExclusionRecord base = record("com.example.*", "com.example.Foo", "run");
        assertEquals(base, record("com.example.*", "com.example.Foo", "run"));
        assertEquals(base.hashCode(), record("com.example.*", "com.example.Foo", "run").hashCode());
        assertTrue(base.hashCode() != 0, "hashCode is derived from the fields, not zero");
        assertNotEquals(base, record("com.other.*", "com.example.Foo", "run"));
        assertNotEquals(base, record("com.example.*", "com.example.Bar", "run"));
        assertEquals("com.example.Foo#run", base.getAddress());
    }

    @Test
    void toStringRendersPatternAddressOperatorAndStatus() {
        // spec: P3.5#O5, P3.5 Surface — the record's toString carries the reason, target, operator
        // and status it recorded.
        // spec: P3.5#O10 — the trace record renders the exclusion fields.
        String text = record("com.example.*", "com.example.Foo", "run").toString();
        assertTrue(text.contains("pattern='com.example.*'"), text);
        assertTrue(text.contains("address='com.example.Foo#run'"), text);
        assertTrue(text.contains("operatorId='bradley.FIELD_WRITES'"), text);
        assertTrue(text.contains("status=KILLED"), text);
    }
}
