/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.accesspath;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The collection-seam resolver (contract P8.6): the field-read fact is resolved over the analysed
 * classes, not only the declaring class, and the field name comes from the operator description.
 */
class AccessPathResolverTest {

    /** Declares the field and writes it; never reads it. */
    static class Writer {
        private int hidden;

        void setHidden(int value) {
            hidden = value;
        }
    }

    /** A sibling class reading Writer.hidden directly. */
    static class Reader {
        int read(Writer writer) {
            return writer.hidden;
        }
    }

    private static byte[] bytesOf(Class<?> type) throws IOException {
        String path = "/" + type.getName().replace('.', '/') + ".class";
        try (java.io.InputStream in = type.getResourceAsStream(path)) {
            if (null == in) {
                throw new IOException("no bytes for " + type.getName());
            }
            return in.readAllBytes();
        }
    }

    @Test
    void stateIsReadWhenASiblingClassReadsTheField() throws IOException {
        // spec: P8.6#O6 — the read fact scans every analysed class: a field read by a sibling is
        // read; with only the declaring class analysed it is not.
        String writer = Writer.class.getName();
        String reader = Reader.class.getName();
        Map<String, byte[]> bytes = Map.of(writer, bytesOf(Writer.class), reader, bytesOf(Reader.class));

        AccessPathDecision withSibling = new AccessPathResolver(bytes::get, List.of(writer, reader))
                .decide(writer, "bradley.FIELD_WRITES", "removed the write to hidden");
        assertTrue(withSibling.isStateRead());
        assertFalse(withSibling.getTypeRole() == TypeRole.PLAIN_SERVICE);

        AccessPathDecision declaringOnly = new AccessPathResolver(bytes::get, List.of(writer))
                .decide(writer, "bradley.FIELD_WRITES", "removed the write to hidden");
        assertFalse(declaringOnly.isStateRead());
    }

    @Test
    void theFieldNameIsReadFromTheOperatorDescription() {
        // spec: P8.6#O6 — both field-write descriptions name the field; a description without a
        // field name yields null (no read claim, no DEAD).
        assertEquals("count", AccessPathResolver.fieldNameOf("removed the write to count"));
        assertEquals("total", AccessPathResolver.fieldNameOf(
                "replaced the value written to total with its default"));
        assertNull(AccessPathResolver.fieldNameOf("replaced the entire body with zero"));
        assertNull(AccessPathResolver.fieldNameOf(
                "replaced the value written to total without a suffix"));
        assertNull(AccessPathResolver.fieldNameOf(null));
    }

    @Test
    void aNonFieldWriteMutantKeepsStateReadTrueAndAnUnknownClassIsUnclassified() {
        // spec: P8.6#I1 — a screening mutant has no field-read fact (state stays read, no DEAD
        // claim), and an unknown class resolves as unclassified rather than failing.
        AccessPathResolver resolver = new AccessPathResolver(name -> null, List.of());
        AccessPathDecision screening = resolver.decide(
                "no.such.Type", "bradley.SCREENING_ZERO", "replaced the entire body with zero");
        assertEquals(OperatorRole.SCREENING, screening.getOperatorRole());
        assertEquals(TypeRole.UNCLASSIFIED, screening.getTypeRole());
        assertEquals("class bytes unavailable", screening.getTypeRoleReason());
        assertTrue(screening.isStateRead());
        assertEquals(ApplicabilityPolicy.MUTATE, screening.getPolicy());
    }
}
