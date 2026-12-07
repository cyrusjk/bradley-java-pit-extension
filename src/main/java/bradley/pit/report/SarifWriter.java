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
            rules.add("{\"id\":" + quote(operator)
                    + ",\"shortDescription\":{\"text\":" + quote(operator) + "}}");
        }

        List<String> results = new ArrayList<>();
        for (MutationFinding finding : nonKilled) {
            results.add(result(finding, ruleIndex.get(finding.operatorId())));
        }

        return "{\"version\":\"2.1.0\",\"runs\":[{\"tool\":{\"driver\":{\"name\":"
                + quote(toolName)
                + ",\"rules\":[" + String.join(",", rules) + "]}},\"results\":["
                + String.join(",", results)
                + "]}]}";
    }

    private static String result(MutationFinding finding, int ruleIndex) {
        String level = finding.status() == MutantStatus.SURVIVED ? "error" : "warning";
        return "{\"ruleId\":" + quote(finding.operatorId())
                + ",\"ruleIndex\":" + ruleIndex
                + ",\"level\":" + quote(level)
                + ",\"message\":{\"text\":" + quote(finding.description()) + "}"
                + ",\"locations\":[{\"physicalLocation\":{\"artifactLocation\":{\"uri\":"
                + quote(finding.file())
                + "},\"region\":{\"startLine\":" + finding.line() + "}}}]}";
    }

    private static String quote(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append("\\u");
                        String hex = Integer.toHexString(c);
                        for (int p = hex.length(); p < 4; p++) {
                            sb.append('0');
                        }
                        sb.append(hex);
                    } else {
                        sb.append(c);
                    }
            }
        }
        sb.append('"');
        return sb.toString();
    }
}
