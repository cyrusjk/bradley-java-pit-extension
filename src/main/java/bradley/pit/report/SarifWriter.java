/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import bradley.pit.history.Json;

/**
 * Serializes the run's findings to a SARIF 2.1.0 document. One result per non-killed mutant; a
 * killed mutant contributes no result.
 */
public final class SarifWriter {

    private SarifWriter() {}

    public static String write(List<MutationFinding> findings, String toolName) {
        Map<String, Integer> ruleIndex = new LinkedHashMap<>();
        List<MutationFinding> nonKilled = new ArrayList<>();

        for (MutationFinding finding : findings) {
            if (finding.status() == MutantStatus.KILLED) {
                continue;
            }
            if (finding.file() == null) {
                throw new IllegalArgumentException(
                        "finding has no source file (operator " + finding.operatorId() + ")");
            }
            ruleIndex.putIfAbsent(finding.operatorId(), ruleIndex.size());
            nonKilled.add(finding);
        }

        List<String> rules = new ArrayList<>();
        for (String operator : ruleIndex.keySet()) {
            rules.add("{\"id\":" + Json.quote(operator)
                    + ",\"shortDescription\":{\"text\":" + Json.quote(operator) + "}}");
        }

        List<String> results = new ArrayList<>();
        for (MutationFinding finding : nonKilled) {
            results.add(result(finding, ruleIndex.get(finding.operatorId())));
        }

        return "{\"version\":\"2.1.0\",\"runs\":[{\"tool\":{\"driver\":{\"name\":"
                + Json.quote(toolName)
                + ",\"rules\":[" + String.join(",", rules) + "]}},\"results\":["
                + String.join(",", results)
                + "]}]}";
    }

    private static String result(MutationFinding finding, int ruleIndex) {
        String level = finding.status() == MutantStatus.SURVIVED ? "error" : "warning";
        return "{\"ruleId\":" + Json.quote(finding.operatorId())
                + ",\"ruleIndex\":" + ruleIndex
                + ",\"level\":" + Json.quote(level)
                + ",\"message\":{\"text\":" + Json.quote(finding.description()) + "}"
                + ",\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":"
                + Json.quote(finding.file())
                + "},\"region\":{\"startLine\":" + finding.line() + "}}}]}";
    }
}