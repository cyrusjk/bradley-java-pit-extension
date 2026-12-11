/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The delta-log wire format is JSONL; a field value containing a reserved or control character must
 * escape so the log parses back to the same string (a lossless record). {@link Json#quote} is the
 * single writer-side escaper (Baseline, DeltaLog and SarifWriter all delegate to it), and
 * {@link Json#parse} is its inverse.
 */
class JsonTest {

    @Test
    void quoteEscapesReservedAndControlCharacters() {
        // spec: P4.1#I2 — a record is delta-encoded JSON; a field value with a quote, backslash or
        // control character must be escaped on write or the log line is no longer parseable JSON.
        assertEquals("\"\"", Json.quote(""));
        assertEquals("\"abc\"", Json.quote("abc"));
        assertEquals("\"a\\\"b\"", Json.quote("a\"b"));
        assertEquals("\"a\\\\b\"", Json.quote("a\\b"));
        assertEquals("\"a\\nb\"", Json.quote("a\nb"));
        assertEquals("\"a\\rb\"", Json.quote("a\rb"));
        assertEquals("\"a\\tb\"", Json.quote("a\tb"));
        assertEquals("\"a\\u0001b\"", Json.quote("a\u0001b"));
        assertEquals("\"\\u001f\"", Json.quote("\u001f"));
    }

    @Test
    void parseUnescapesEveryEscapeQuoteEmits() {
        // spec: P4.1#I2 — the reader must decode each escape the writer emits, so the same string
        // survives a write→read cycle.
        assertEquals("a\"b", Json.parse("\"a\\\"b\""));
        assertEquals("a\\b", Json.parse("\"a\\\\b\""));
        assertEquals("a\nb", Json.parse("\"a\\nb\""));
        assertEquals("a\rb", Json.parse("\"a\\rb\""));
        assertEquals("a\tb", Json.parse("\"a\\tb\""));
        assertEquals("a\u0001b", Json.parse("\"a\\u0001b\""));
        assertEquals("\u001f", Json.parse("\"\\u001f\""));
    }

    @Test
    void quoteThenParseRoundTrips() {
        // spec: P4.1#I2 — for any field value the writer emits, parsing it back must recover the
        // original string; a lossy escape would corrupt the historical record.
        List<String> values = List.of(
                "", "plain", "quo\"te", "back\\slash", "new\nline", "ret\rurn", "tab\there",
                "ctrl\u0000\u0001\u001f", "uni\u00e9code", "both\"and\\slash");
        for (String value : values) {
            assertEquals(value, Json.parse(Json.quote(value)),
                    "round-trip failed for " + value);
        }
    }

    @Test
    void parseHandlesEmptyObject() {
        // spec: P4.1#I2 — an empty object is a valid record shape the writer can emit; the reader
        // must return an empty map, not treat the shape as a parse error. Arrays are not emitted by
        // the delta log (one record per event), so the array path is no longer part of the parser.
        assertEquals(java.util.Map.of(), Json.parse("{}"));
    }

    @Test
    void quoteEscapesC1ControlsAndUnpairedSurrogates() {
        // spec: P4.1#I2 — a C1 control or unpaired surrogate is not legal raw JSON; escaping keeps
        // the line parseable and lossless rather than emitting a control char or a lone surrogate.
        List<String> values = List.of("a\u0085b", "\ud800", "\udc00", "\ud800x");
        for (String value : values) {
            String quoted = Json.quote(value);
            assertTrue(quoted.contains("\\u"), "must escape: " + value);
            assertEquals(value, Json.parse(quoted), "round-trips losslessly: " + value);
        }
        // A valid surrogate pair is one code point and stays raw, not split into two escapes.
        assertEquals("\ud83d\ude00", Json.parse(Json.quote("\ud83d\ude00")));
    }
}
