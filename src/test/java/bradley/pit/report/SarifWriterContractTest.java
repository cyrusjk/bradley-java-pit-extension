/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P5.2 SARIF-writer contract, derived only from
 * {@code docs/history/contracts/P5.2.md} and the public API of the S1 skeleton. Every test that reaches
 * {@link SarifWriter#write} is expected to fail (red) with {@link UnsupportedOperationException}
 * until the writer is implemented — that is the correct failure mode of the skeleton. Assertions
 * are structural (over a parsed tree) rather than exact-string, because SARIF prescribes no key
 * order.
 */
class SarifWriterContractTest {

    private static final String TOOL_NAME = "bradley";

    private static MutationFinding finding(
            String operatorId, String file, int line, MutantStatus status, String description) {
        return MutationFinding.of(
                MutantKey.of("hash-of-" + operatorId, operatorId, "<none>"),
                file, line, status, description);
    }

    // ---- JSON tree helpers -------------------------------------------------

    @SuppressWarnings("unchecked")
    private static Map<String, Object> object(Object o) {
        return (Map<String, Object>) o;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object o) {
        return (List<Object>) o;
    }

    private static int integer(Object o) {
        return ((Number) o).intValue();
    }

    private static Map<String, Object> parse(String json) {
        return object(Json.parse(json));
    }

    /** The single run of a SARIF document. */
    private static Map<String, Object> run(Map<String, Object> doc) {
        List<Object> runs = list(doc.get("runs"));
        assertEquals(1, runs.size(), "a SARIF document has exactly one run");
        return object(runs.get(0));
    }

    private static List<Object> rules(Map<String, Object> run) {
        return list(object(object(run.get("tool")).get("driver")).get("rules"));
    }

    private static List<Object> results(Map<String, Object> run) {
        return list(run.get("results"));
    }

    private static Map<String, Object> result(List<Object> results, int index) {
        return object(results.get(index));
    }

    // ---------------------------------------------------------------- O1

    @Test
    void survivingMutantEmitsOneResultWithRuleLevelMessageAndLocation() {
        // spec: P5.2#O1, P5.2#I1 — a single SURVIVED mutant yields one result carrying the operator
        // as ruleId, the significance as level (NORMAL -> "note"), the description as message.text,
        // and the file/line location.
        String json = SarifWriter.write(
                List.of(finding("OP", "Foo.java", 42, MutantStatus.SURVIVED, "changed + to -")),
                TOOL_NAME);
        Map<String, Object> doc = parse(json);

        assertEquals("2.1.0", doc.get("version"), "top-level version is SARIF 2.1.0");
        Map<String, Object> run = run(doc);
        assertEquals(TOOL_NAME, object(object(run.get("tool")).get("driver")).get("name"),
                "tool.driver.name is the tool name");

        List<Object> results = results(run);
        assertEquals(1, results.size(), "one surviving mutant yields exactly one result");
        Map<String, Object> result = result(results, 0);
        assertEquals("OP", result.get("ruleId"), "ruleId is the operator id");
        assertEquals("note", result.get("level"), "a NORMAL-stake finding is severity note");
        assertEquals("changed + to -", object(result.get("message")).get("text"),
                "message.text is the mutant description");

        Map<String, Object> physicalLocation =
                object(object(list(result.get("locations")).get(0)).get("physicalLocation"));
        assertEquals("Foo.java",
                object(physicalLocation.get("artifactLocation")).get("uri"),
                "artifactLocation.uri is the source file");
        assertEquals(42, integer(object(physicalLocation.get("region")).get("startLine")),
                "region.startLine is the source line");
    }

    @Test
    void mutantsOnDifferentLinesKeepTheirOwnStartLine() {
        // spec: P5.2#O1 — the trap "the result is emitted but the location is the class rather than
        // the line": two mutants in one file on different lines must each report its own line.
        String json = SarifWriter.write(
                List.of(
                        finding("OP", "Foo.java", 10, MutantStatus.SURVIVED, "a"),
                        finding("OP", "Foo.java", 20, MutantStatus.SURVIVED, "b")),
                TOOL_NAME);
        List<Object> results = results(run(parse(json)));

        assertEquals(2, results.size());
        assertEquals(10, startLineOf(result(results, 0)));
        assertEquals(20, startLineOf(result(results, 1)));
    }

    // -------------------------------------------------- O1 (uri encoding)

    @Test
    void spaceInFilePathIsPercentEncodedInUri() {
        // spec: P5.2#O1 — the uri is the source file; a space in the path is %-encoded (%20) so the
        // emitted artifactLocation.uri stays a valid URI-reference rather than a raw path.
        String json = SarifWriter.write(
                List.of(finding("OP", "src/main/java/Foo Bar.java", 42, MutantStatus.SURVIVED, "changed")),
                TOOL_NAME);
        Map<String, Object> result = result(results(run(parse(json))), 0);

        assertEquals("src/main/java/Foo%20Bar.java", uriOf(result),
                "a space in the path is %-encoded, not left raw");
    }

    @Test
    void nonAsciiCharInFilePathIsPercentEncodedInUri() {
        // spec: P5.2#O1 — a non-ASCII source path is %-encoded byte-by-byte (UTF-8) so the uri stays
        // ASCII and a scanner can still reopen the file.
        String json = SarifWriter.write(
                List.of(finding("OP", "src/Caf\u00e9.java", 42, MutantStatus.SURVIVED, "changed")),
                TOOL_NAME);
        Map<String, Object> result = result(results(run(parse(json))), 0);

        assertEquals("src/Caf%C3%A9.java", uriOf(result),
                "the non-ASCII 'é' (U+00E9) is encoded as its UTF-8 bytes %C3%A9");
    }

    // ---------------------------------------------------------------- O2

    @Test
    void killedMutantProducesNoResult() {
        // spec: P5.2#O2, P5.2#I2 — a killed mutant is not a finding and contributes no result.
        String json = SarifWriter.write(
                List.of(finding("OP", "Foo.java", 42, MutantStatus.KILLED, "removed a call")),
                TOOL_NAME);

        assertEquals(0, results(run(parse(json))).size(),
                "a killed mutant must produce no result");
    }

    @Test
    void killedAndSurvivingYieldOnlyTheSurvivorsResult() {
        // spec: P5.2#O2 — the trap "every mutant is emitted": one killed + one surviving mutant yields
        // exactly one result, and it is the survivor's.
        String json = SarifWriter.write(
                List.of(
                        finding("OP", "Foo.java", 7, MutantStatus.KILLED, "removed a call"),
                        finding("OP", "Foo.java", 42, MutantStatus.SURVIVED, "changed + to -")),
                TOOL_NAME);
        List<Object> results = results(run(parse(json)));

        assertEquals(1, results.size(), "exactly one result: the survivor's, not the killed mutant's");
        assertEquals(42, startLineOf(result(results, 0)),
                "the lone result is the survivor on line 42, not the killed mutant on line 7");
    }

    // ---------------------------------------------------------------- O3

    @Test
    void sameOperatorMutantsShareRuleAndRuleIndex() {
        // spec: P5.2#O3 — the trap "the operator is emitted once per mutant": two mutants sharing an
        // operator share one ruleId/ruleIndex and produce a single rules[] entry.
        String json = SarifWriter.write(
                List.of(
                        finding("OP", "Foo.java", 10, MutantStatus.SURVIVED, "a"),
                        finding("OP", "Foo.java", 20, MutantStatus.SURVIVED, "b")),
                TOOL_NAME);
        Map<String, Object> run = run(parse(json));

        List<Object> rules = rules(run);
        assertEquals(1, rules.size(), "the operator appears once in rules[]");
        assertEquals("OP", object(rules.get(0)).get("id"),
                "the single rule is the operator OP");

        List<Object> results = results(run);
        assertEquals("OP", result(results, 0).get("ruleId"));
        assertEquals("OP", result(results, 1).get("ruleId"));
        assertEquals(result(results, 0).get("ruleIndex"), result(results, 1).get("ruleIndex"),
                "both results point at the same ruleIndex");
    }

    // ---------------------------------------------------------------- O4

    @Test
    void nonKilledNonSurvivedStatusEmitsNote() {
        // spec: P5.2#O4 — a status that is neither killed nor survived (NO_COVERAGE) is still a
        // finding, at the default NORMAL significance ("note"), and its status is preserved as a property.
        String json = SarifWriter.write(
                List.of(finding("OP", "Foo.java", 42, MutantStatus.NO_COVERAGE, "never run")),
                TOOL_NAME);
        List<Object> results = results(run(parse(json)));

        assertEquals(1, results.size());
        assertEquals("note", result(results, 0).get("level"),
                "a NO_COVERAGE mutant is severity note (default NORMAL significance)");
        assertEquals("NO_COVERAGE", object(result(results, 0).get("properties")).get("bradley/status"),
                "the run's own status is preserved as a property");
    }

    @Test
    void levelFollowsSignificanceNotStatus() {
        // spec: P5.2#O4 (as amended by P7.1 Amendment 1) — significance owns level; two findings with
        // the same (NORMAL) stake but different statuses share level "note", while the status differs
        // in properties. Catches the trap "status still drives level".
        String json = SarifWriter.write(
                List.of(
                        finding("OP", "Foo.java", 10, MutantStatus.NO_COVERAGE, "never run"),
                        finding("OP", "Foo.java", 20, MutantStatus.SURVIVED, "changed")),
                TOOL_NAME);
        List<Object> results = results(run(parse(json)));

        assertEquals(2, results.size());
        assertEquals("note", result(results, 0).get("level"), "level follows significance, not status");
        assertEquals("note", result(results, 1).get("level"));
        assertEquals("NO_COVERAGE", object(result(results, 0).get("properties")).get("bradley/status"));
        assertEquals("SURVIVED", object(result(results, 1).get("properties")).get("bradley/status"));
    }

    @Test
    void significanceMapsOntoSarifLevels() {
        // spec: P7.1#O10 — significance maps onto SARIF's level: CRITICAL→error, IMPORTANT→warning,
        // NORMAL→note, IGNORABLE→none.
        List<MutationFinding> findings = List.of(
                MutationFinding.of(MutantKey.of("h1", "OP", "<none>"), "F.java", 1,
                        MutantStatus.SURVIVED, "d", Stake.of(StakeLevel.CRITICAL, Set.of(), "")),
                MutationFinding.of(MutantKey.of("h2", "OP", "<none>"), "F.java", 2,
                        MutantStatus.SURVIVED, "d", Stake.of(StakeLevel.IMPORTANT, Set.of(), "")),
                MutationFinding.of(MutantKey.of("h3", "OP", "<none>"), "F.java", 3,
                        MutantStatus.SURVIVED, "d", Stake.normal()),
                MutationFinding.of(MutantKey.of("h4", "OP", "<none>"), "F.java", 4,
                        MutantStatus.SURVIVED, "d", Stake.of(StakeLevel.IGNORABLE, Set.of(), "")));
        List<Object> results = results(run(parse(SarifWriter.write(findings, TOOL_NAME))));

        assertEquals("error", result(results, 0).get("level"));
        assertEquals("warning", result(results, 1).get("level"));
        assertEquals("note", result(results, 2).get("level"));
        assertEquals("none", result(results, 3).get("level"));
    }

    // --------------------------------------------------- Amendment 1 (O5)

    @Test
    void resultCarriesStableIdentityAsPartialFingerprints() {
        // spec: P5.2#O5 — each result carries the mutant's stable identity (h/op/d) as
        // partialFingerprints, so a scanner can correlate the same mutant across runs.
        MutantKey key = MutantKey.of("aa", "OP", "1,2");
        String json = SarifWriter.write(
                List.of(MutationFinding.of(key, "Foo.java", 42, MutantStatus.SURVIVED, "changed")),
                TOOL_NAME);
        Map<String, Object> result = result(results(run(parse(json))), 0);
        Map<String, Object> fingerprints = object(result.get("partialFingerprints"));

        assertEquals("aa", fingerprints.get("bradley/methodContentHash"));
        assertEquals("OP", fingerprints.get("bradley/operator"));
        assertEquals("1,2", fingerprints.get("bradley/deltaSignature"));
    }

    // ---------------------------------------------------------------- I1

    @Test
    void emittedDocumentHasSarifStructure() {
        // spec: P5.2#I1 — schema-valid shape: top-level version, one run whose tool.driver declares
        // a name and rules, and a results array. (Full SARIF-schema validation needs a JSON-schema
        // engine, which is not on the classpath; the structural skeleton is asserted here.)
        String json = SarifWriter.write(
                List.of(finding("OP", "Foo.java", 42, MutantStatus.SURVIVED, "changed")),
                TOOL_NAME);
        Map<String, Object> doc = parse(json);

        assertEquals("2.1.0", doc.get("version"));
        Map<String, Object> run = run(doc);
        assertNotNull(object(run.get("tool")).get("driver"), "tool.driver is present");
        assertNotNull(rules(run), "tool.driver.rules is present");
        assertNotNull(results(run), "results is present");
    }

    // ---------------------------------------------------------------- I2

    @Test
    void oneResultPerFindingNotPerMutant() {
        // spec: P5.2#I2 — two killed and two surviving mutants yield exactly two results, both the
        // survivors', with no double-count and no result for a killed mutant.
        String json = SarifWriter.write(
                List.of(
                        finding("OP", "Foo.java", 1, MutantStatus.KILLED, "k1"),
                        finding("OP", "Foo.java", 10, MutantStatus.SURVIVED, "s1"),
                        finding("OP", "Foo.java", 20, MutantStatus.SURVIVED, "s2"),
                        finding("OP", "Foo.java", 2, MutantStatus.KILLED, "k2")),
                TOOL_NAME);
        List<Object> results = results(run(parse(json)));

        assertEquals(2, results.size(), "two survivors -> two results, killed mutants contribute none");
        assertEquals(10, startLineOf(result(results, 0)));
        assertEquals(20, startLineOf(result(results, 1)));
    }

    // ---------------------------------------------------------------- I3

    @Test
    void everyStatusIsPreservedAndDistinguishable() {
        // spec: P5.2 Amendment 2 — every non-KILLED status is a result whose properties carry the
        // Bradley status verbatim, so a consumer can tell SURVIVED from EQUIVALENT from TIMED_OUT;
        // KILLED stays absent (O2). Looping over values() fails if a new status is not handled.
        List<MutationFinding> findings = new java.util.ArrayList<>();
        int line = 1;
        for (MutantStatus status : MutantStatus.values()) {
            findings.add(finding("OP", "Foo.java", line++, status, "d-" + status));
        }
        List<Object> results = results(run(parse(SarifWriter.write(findings, TOOL_NAME))));

        assertEquals(MutantStatus.values().length - 1, results.size(),
                "every non-KILLED status yields exactly one result");
        for (Object r : results) {
            Map<String, Object> result = object(r);
            String status = (String) object(result.get("properties")).get("bradley/status");
            assertEquals("d-" + status, object(result.get("message")).get("text"),
                    "each result's status property matches the finding it was emitted for");
            assertEquals("note", result.get("level"), "level is significance-driven (NORMAL -> note)");
        }
    }

    @Test
    void outputIsIndependentOfInputOrder() {
        // spec: P5.2#I3 (as amended by Amendment 2) — the document is a pure function of the finding
        // set: reversing the input list leaves the JSON byte-identical (same as ReportWriterTest).
        List<MutationFinding> findings = List.of(
                finding("OP_B", "B.java", 20, MutantStatus.SURVIVED, "b"),
                finding("OP_A", "A.java", 5, MutantStatus.TIMED_OUT, "a"),
                finding("OP_B", "B.java", 10, MutantStatus.NO_COVERAGE, "c"));
        List<MutationFinding> reversed = List.of(findings.get(2), findings.get(1), findings.get(0));

        assertEquals(SarifWriter.write(findings, TOOL_NAME),
                SarifWriter.write(reversed, TOOL_NAME),
                "input order must not change the emitted SARIF document");
    }

    @Test
    void outputIsDeterministic() {
        // spec: P5.2#I3 — the same findings and tool name yield byte-identical JSON on every call.
        List<MutationFinding> findings = List.of(
                finding("OP", "Foo.java", 10, MutantStatus.SURVIVED, "a"),
                finding("OP", "Foo.java", 20, MutantStatus.SURVIVED, "b"));

        assertEquals(SarifWriter.write(findings, TOOL_NAME),
                SarifWriter.write(findings, TOOL_NAME),
                "the same input must produce byte-identical output");
    }

    // ------------------------------------------------- failure behaviour

    @Test
    void noNonKilledMutantsYieldsEmptyResults() {
        // spec: P5.2 — failure behaviour: no non-killed mutants yields a valid document with an empty
        // results array, never null and never a truncated document.
        String json = SarifWriter.write(List.of(), TOOL_NAME);
        Map<String, Object> doc = parse(json);

        assertEquals("2.1.0", doc.get("version"));
        List<Object> results = results(run(doc));
        assertNotNull(results, "results is never null");
        assertEquals(0, results.size(), "an empty finding set yields an empty results array");
    }

    @Test
    void missingSourceFileFailsLoudlyNamingTheMutant() {
        // spec: P5.2 — failure behaviour: a finding whose source location is absent fails loudly at
        // write time, naming the mutant, never silently emitting a null location. (A null file is the
        // only representable "absent" location — line is a primitive int and cannot be absent.)
        List<MutationFinding> findings =
                List.of(MutationFinding.of(
                        MutantKey.of("h", "OP", "<none>"), null, 42, MutantStatus.SURVIVED, "changed"));

        RuntimeException e = assertThrows(RuntimeException.class,
                () -> SarifWriter.write(findings, TOOL_NAME),
                "an absent source file must fail at write time, not emit a null location");
        assertTrue(e.getMessage().contains("OP"),
                "the failure must name the mutant (its operator), got: " + e.getMessage());
    }

    private static String uriOf(Map<String, Object> result) {
        Map<String, Object> physicalLocation =
                object(object(list(result.get("locations")).get(0)).get("physicalLocation"));
        return (String) object(physicalLocation.get("artifactLocation")).get("uri");
    }

    private static int startLineOf(Map<String, Object> result) {
        Map<String, Object> physicalLocation =
                object(object(list(result.get("locations")).get(0)).get("physicalLocation"));
        return integer(object(physicalLocation.get("region")).get("startLine"));
    }
}
