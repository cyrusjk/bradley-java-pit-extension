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

    // ===== Kill tests for the TIMED_OUT "removed the write to i" mutants =====
    // The user's ruling: GET SOME TEST DATA. The mutant removes `i++` — the parser stops
    // advancing. The test data must be the case where that write is the ONLY advance:
    // a one-character number, a single-whitespace input, and a single-character string.

    @Test
    void numberScanAdvancesForASingleDigit() {
        // spec: P4.1#I2 — Json.number:193 (FIELD_WRITES, "removed the write to i"). The scan
        // loop's i++ is the only thing that advances past a number. Kill: a one-digit number
        // must parse — without the write, the loop never advances and the parse stalls.
        assertEquals(7L, Json.parse("7"));
        // A two-digit number exercises the loop twice: the mutant survives on one iteration
        // only if the write is removed (the loop would re-read the same digit forever).
        assertEquals(42L, Json.parse("42"));
    }

    @Test
    void numberScanTerminatesOnNonNumericAfterDigits() {
        // spec: P4.1#I2 — the scan must stop at the first non-numeric character and the parse
        // must then see the terminator. Kill: a number inside an object — the closing brace
        // ends the scan; without the write, the scan never reaches it.
        assertEquals(java.util.Map.of("n", 5L), Json.parse("{\"n\":5}"));
    }

    @Test
    void stringScanAdvancesForASingleCharacter() {
        // spec: P4.1#I2 — Json.string:149 (FIELD_WRITES, "removed the write to i"). The
        // string loop's i++ is the only advance. Kill: a one-character string must parse.
        assertEquals("a", Json.parse("\"a\""));
        // A two-character string exercises the loop twice.
        assertEquals("ab", Json.parse("\"ab\""));
    }

    @Test
    void stringScanTerminatesOnEscapeAndQuote() {
        // spec: P4.1#I2 — the string scan must advance past the escape and the closing quote.
        // Kill: an escaped character followed by the quote — without the write, the scan
        // never reaches the quote.
        assertEquals("a\"b", Json.parse("\"a\\\"b\""));
        // A trailing escape: the scan must advance past the backslash to the escaped char.
        assertEquals("x", Json.parse("\"\\u0078\""));
    }

    @Test
    void skipWhitespaceAdvancesForASingleSpace() {
        // spec: P4.1#I2 — Json.skipWhitespace:232 (FIELD_WRITES, "removed the write to i").
        // The whitespace loop's i++ is the only advance. Kill: whitespace between tokens
        // must be skipped — without the write, the parser stalls on the whitespace.
        assertEquals(1L, Json.parse(" 1"));
        assertEquals(java.util.Map.of("k", 1L), Json.parse("{\"k\": 1}"));
        // Multiple whitespace characters: the loop must advance past each.
        assertEquals(java.util.Map.of("k", 1L), Json.parse("{ \"k\" : 1 }"));
    }
}
