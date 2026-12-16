/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.annotations.StakeLevel;
import bradley.pit.history.MutantStatus;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import bradley.pit.history.Json;

/**
 * Serializes the run's findings to a SARIF 2.1.0 document. One result per non-killed mutant; a
 * killed mutant contributes no result.
 */
public final class SarifWriter {

    private SarifWriter() {}

    /**
     * Serializes the run's findings to a SARIF 2.1.0 document: one result per non-killed mutant
     * carrying its stable partial fingerprints, status, remediation and access-path properties.
     *
     * @param findings the run's findings
     * @param toolName the SARIF tool name to report
     * @return the SARIF JSON document
     */
    public static String write(List<MutationFinding> findings, String toolName) {
        Map<String, Integer> ruleIndex = new LinkedHashMap<>();
        List<MutationFinding> nonKilled = new ArrayList<>();
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(findings);

        for (MutationFinding finding : findings) {
            if (finding.getStatus() == MutantStatus.KILLED) {
                continue;
            }
            if (finding.getFile() == null) {
                throw new IllegalArgumentException(
                        "finding has no source file (operator " + finding.getOperatorId() + ")");
            }
            nonKilled.add(finding);
        }
        // Total order over every emitted field, so input order cannot drift the document (P5.2#I3).
        nonKilled.sort(Comparator.comparing(SarifWriter::sortKey));
        for (MutationFinding finding : nonKilled) {
            ruleIndex.putIfAbsent(finding.getOperatorId(), ruleIndex.size());
        }

        List<String> rules = new ArrayList<>();
        for (String operator : ruleIndex.keySet()) {
            rules.add("{\"id\":" + Json.quote(operator)
                    + ",\"shortDescription\":{\"text\":" + Json.quote(operator) + "}}");
        }

        List<String> results = new ArrayList<>();
        for (MutationFinding finding : nonKilled) {
            results.add(result(finding, ruleIndex.get(finding.getOperatorId()), duplicates));
        }

        return "{\"version\":\"2.1.0\",\"runs\":[{\"tool\":{\"driver\":{\"name\":"
                + Json.quote(toolName)
                + ",\"rules\":[" + String.join(",", rules) + "]}},\"results\":["
                + String.join(",", results)
                + "]}]}";
    }

    private static String result(
            MutationFinding finding, int ruleIndex, Set<String> duplicateDeltaSignatures) {
        // Significance owns SARIF's severity (Amendment 1); status moves to a property so a scanner
        // still renders CRITICAL as an error while the run's own status is preserved out of band.
        String level = sarifLevel(finding.getStake().getLevel());
        Remediation remediation = Taxonomy.remediation(finding, duplicateDeltaSignatures);
        String properties = "{\"bradley/status\":" + Json.quote(finding.getStatus().name())
                + ",\"bradley/reviewerAction\":" + Json.quote(remediation.getAction())
                + ",\"bradley/remediationReason\":" + Json.quote(remediation.getReason()) + "}";
        // The mutant's stable identity (h/op/d) as partialFingerprints: a scanner correlates the
        // same mutant across runs (regression vs new, previously reviewed) instead of fresh each run.
        String fingerprints = "{\"bradley/methodContentHash\":"
                + Json.quote(finding.getKey().getMethodContentHash())
                + ",\"bradley/operator\":" + Json.quote(finding.getKey().getOperatorId())
                + ",\"bradley/deltaSignature\":" + Json.quote(finding.getKey().getDeltaSignature())
                + "}";
        return "{\"ruleId\":" + Json.quote(finding.getOperatorId())
                + ",\"ruleIndex\":" + ruleIndex
                + ",\"level\":" + Json.quote(level)
                + ",\"message\":{\"text\":" + Json.quote(finding.getDescription()) + "}"
                + ",\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":"
                + Json.quote(encodeUri(finding.getFile()))
                + "},\"region\":{\"startLine\":" + finding.getLine() + "}}}]"
                + ",\"properties\":" + properties
                + ",\"partialFingerprints\":" + fingerprints + "}";
    }

    /** A total sort key over every field a result renders, so input order cannot drift output. */
    private static String sortKey(MutationFinding finding) {
        return String.join("\u0000",
                finding.getFile(),
                String.format(Locale.ROOT, "%010d", finding.getLine()),
                finding.getOperatorId(),
                finding.getKey().getMethodContentHash(),
                finding.getKey().getDeltaSignature(),
                finding.getStatus().name(),
                null == finding.getDescription() ? "" : finding.getDescription(),
                finding.getStake().getLevel().name());
    }

    /** Maps a significance level onto SARIF's four-valued {@code level} field (Amendment 1). */
    private static String sarifLevel(StakeLevel level) {
        switch (level) {
            case CRITICAL:
                return "error";
            case IMPORTANT:
                return "warning";
            case NORMAL:
                return "note";
            case IGNORABLE:
                return "none";
        }
        throw new AssertionError("unreachable: " + level);
    }

    /** Percent-encodes a relative path into a SARIF URI-reference (RFC 3986 unreserved kept). */
    private static String encodeUri(String path) {
        StringBuilder sb = new StringBuilder(path.length());
        for (byte b : path.getBytes(StandardCharsets.UTF_8)) {
            int c = b & 0xFF;
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '.' || c == '_' || c == '~' || c == '/') {
                sb.append((char) c);
            } else {
                sb.append('%').append(HEX[(c >> 4) & 0xF]).append(HEX[c & 0xF]);
            }
        }
        return sb.toString();
    }

    private static final char[] HEX = "0123456789ABCDEF".toCharArray();
}