/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The Coverage tab (contract R5, D1's first ordered tab — "where is the suite"): a collapsible
 * package→class tree over the run's per-class coverage, every source line marked covered,
 * uncovered or non-code, and every line that carries a mutant annotated with the mutation and its
 * verdict. The tree is collapsed at every level — the whole coverage on one page is the failure
 * mode the tab exists to avoid — and navigable like the source tree it covers.
 *
 * <p>Deterministic: packages and classes sort by name, mutant annotations by the report's total
 * sort key, so input order cannot drift output.
 */
final class CoverageTab {

    private static final String SPAN_CLOSE = "</span> ";

    private CoverageTab() {}

    static String render(
            List<ClassCoverage> coverage, Map<String, List<MutationFinding>> findingsByClass,
            List<MutationFinding> allFindings) {
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(allFindings);
        StringBuilder sb = new StringBuilder();
        if (coverage.isEmpty()) {
            sb.append("<p class=\"muted\" data-classes=\"0\">No coverage data for this run.</p>\n");
            return sb.toString();
        }
        int coveredTotal = 0;
        int codeTotal = 0;
        for (ClassCoverage classCoverage : coverage) {
            coveredTotal += classCoverage.getCoveredCount();
            codeTotal += classCoverage.getCodeCount();
        }
        sb.append("<p class=\"muted\" data-classes=\"").append(coverage.size())
                .append("\" data-covered=\"").append(coveredTotal)
                .append("\" data-total=\"").append(codeTotal)
                .append("\" data-percent=\"").append(percent(coveredTotal, codeTotal))
                .append("\">").append(coverage.size()).append(" classes · ")
                .append(coveredTotal).append('/').append(codeTotal)
                .append(" lines covered (").append(percent(coveredTotal, codeTotal))
                .append("%)</p>\n");

        Map<String, List<ClassCoverage>> byPackage = new TreeMap<>();
        for (ClassCoverage classCoverage : coverage) {
            byPackage.computeIfAbsent(classCoverage.getPackageName(), k -> new ArrayList<>())
                    .add(classCoverage);
        }
        for (Map.Entry<String, List<ClassCoverage>> pkg : byPackage.entrySet()) {
            int pkgCovered = 0;
            int pkgCode = 0;
            for (ClassCoverage classCoverage : pkg.getValue()) {
                pkgCovered += classCoverage.getCoveredCount();
                pkgCode += classCoverage.getCodeCount();
            }
            String label = pkg.getKey().isEmpty() ? "(default package)" : pkg.getKey();
            sb.append("<details class=\"pkg\" data-package=\"").append(escape(label))
                    .append("\" data-covered=\"").append(pkgCovered)
                    .append("\" data-total=\"").append(pkgCode).append("\">\n")
                    .append("<summary>").append(escape(label)).append(" — ").append(pkgCovered)
                    .append('/').append(pkgCode).append(" (")
                    .append(percent(pkgCovered, pkgCode)).append("%)</summary>\n");
            for (ClassCoverage classCoverage : pkg.getValue()) {
                appendClass(sb, classCoverage, findingsByClass, duplicates);
            }
            sb.append("</details>\n");
        }
        return sb.toString();
    }

    private static void appendClass(
            StringBuilder sb, ClassCoverage classCoverage,
            Map<String, List<MutationFinding>> findingsByClass, Set<String> duplicates) {
        int covered = classCoverage.getCoveredCount();
        int code = classCoverage.getCodeCount();
        sb.append("<details class=\"cls\" data-class=\"").append(escape(classCoverage.getClassName()))
                .append("\" data-covered=\"").append(covered)
                .append("\" data-total=\"").append(code).append("\">\n")
                .append("<summary>").append(escape(classCoverage.getSimpleName()))
                .append(" — ").append(covered).append('/').append(code).append(" (")
                .append(percent(covered, code)).append("%)</summary>\n");
        appendLines(sb, classCoverage, findingsByClass, duplicates);
        sb.append("</details>\n");
    }

    private static void appendLines(
            StringBuilder sb, ClassCoverage classCoverage,
            Map<String, List<MutationFinding>> findingsByClass, Set<String> duplicates) {
        List<MutationFinding> classFindings = new ArrayList<>(
                findingsByClass.getOrDefault(classCoverage.getClassName(), List.of()));
        classFindings.sort(Comparator.comparing(ReportWriter::sortKey));
        Map<Integer, List<MutationFinding>> byLine = new TreeMap<>();
        for (MutationFinding finding : classFindings) {
            byLine.computeIfAbsent(finding.getLine(), k -> new ArrayList<>()).add(finding);
        }
        List<String> source = classCoverage.getSourceLines();
        if (null == source) {
            sb.append("<p class=\"muted\">Source not located — line numbers only.</p>\n");
        }
        sb.append("<table class=\"cov\">\n");
        int lineCount = null == source ? 0 : source.size();
        Set<Integer> codeLines = Set.copyOf(classCoverage.getCodeLines());
        for (Integer codeLine : codeLines) {
            lineCount = Math.max(lineCount, codeLine);
        }
        for (int line = 1; line <= lineCount; line++) {
            boolean isCode = codeLines.contains(line);
            boolean isCovered = isCode && classCoverage.getCoveredLines().contains(line);
            String rowClass = !isCode ? "cov-none" : (isCovered ? "cov-yes" : "cov-no");
            sb.append("<tr class=\"").append(rowClass).append("\" data-line=\"").append(line)
                    .append("\"><td class=\"ln\">").append(line).append("</td>");
            if (null != source && line <= source.size()) {
                sb.append("<td class=\"txt\">").append(escape(source.get(line - 1))).append("</td>");
            }
            sb.append("<td class=\"mut\">");
            for (MutationFinding finding : byLine.getOrDefault(line, List.of())) {
                String status = finding.getStatus().name();
                Remediation remediation = Taxonomy.remediation(finding, duplicates);
                sb.append("<span class=\"status status-").append(status).append("\">")
                        .append(status).append("</span> ")
                        .append("<span class=\"desc\">")
                        .append(escape(finding.getDescription())).append(SPAN_CLOSE)
                        .append("<span class=\"loc\">")
                        .append(escape(finding.getOperatorId())).append(SPAN_CLOSE)
                        .append("<span class=\"action\" data-reviewer-action=\"")
                        .append(escape(remediation.getAction())).append("\" data-reason=\"")
                        .append(escape(remediation.getReason())).append("\">")
                        .append(escape(remediation.getAction())).append(SPAN_CLOSE);
            }
            sb.append("</td></tr>\n");
        }
        sb.append("</table>\n");
    }

    private static String percent(int part, int total) {
        return String.format(Locale.ROOT, "%.1f", total == 0 ? 0.0 : 100.0 * part / total);
    }

    private static String escape(String raw) {
        return ReportWriter.escape(raw);
    }
}