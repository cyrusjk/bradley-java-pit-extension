/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.annotations.StakeLevel;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunDelta;
import bradley.pit.identity.MutantKey;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * The Trends tab (contract R5, D1's third ordered tab — "is it getting better or worse"): the
 * history against the configured thresholds. Score and coverage charted per run against their
 * configured targets ({@code trends.score_target}, {@code trends.coverage_target}), verdict
 * changes per run, per-domain survivor trends, and per-operator kill rate — all read from the
 * history store (P6.1) and the coverage series, with the current run appended as the last point.
 *
 * <p>Per D5, the aggregate event series (P6.6) is collection-only and is NOT read here: the
 * coverage points come from the coverage series (P3.3/P6.6 O8), the scores and matrices from the
 * delta log. If a future trend needs the aggregate event series, that dependency is added
 * explicitly, not assumed from this tab.
 *
 * <p>Deterministic: every axis, matrix and chart sorts by name or run order, so input order
 * cannot drift output. Charts are inline SVG — no script, no dependency.
 */
final class TrendsTab {

    private static final int WIDTH = 640;
    private static final int HEIGHT = 170;
    private static final int MARGIN_LEFT = 42;
    private static final int MARGIN_RIGHT = 14;
    private static final int MARGIN_TOP = 16;
    private static final int MARGIN_BOTTOM = 30;
    private static final String NO_DOMAIN = "(no domain)";

    private static final String CURRENT = "current";

    private static final String ONE_DECIMAL = "%.1f";

    private static final String Y_ATTR = " y=\"";

    private static final String TEXT_CLOSE = "</text>";

    private static final String ANCHOR_MIDDLE = "\" text-anchor=\"middle\">";

    private TrendsTab() {}

    static String render(
            @Nullable Path historyPath, @Nullable RunDelta currentDelta,
            List<MutationFinding> findings, List<ClassCoverage> coverage,
            @Nullable String coverageSeriesPath, ReportConfig config, double currentScore) {
        StringBuilder sb = new StringBuilder();
        @Nullable HistoryStore store = loadStore(historyPath);
        LogScan scan = LogScan.load(historyPath);
        int logRuns = null == store ? 0 : store.getRuns().size();
        List<String> runLabels = new ArrayList<>();
        for (int i = 1; i <= logRuns; i++) {
            runLabels.add(String.valueOf(i));
        }
        runLabels.add(CURRENT);

        appendScoreChart(sb, store, currentScore, runLabels, config.scoreTarget());
        appendCoverageChart(sb, coverage, coverageSeriesPath, config.coverageTarget());
        appendVerdictChanges(sb, scan, currentDelta);
        appendDomainSurvivors(sb, store, findings, logRuns);
        appendOperatorKillRate(sb, store, findings, logRuns);
        return sb.toString();
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the best-effort read is the contract
    private static @Nullable HistoryStore loadStore(@Nullable Path historyPath) {
        if (null == historyPath || !java.nio.file.Files.exists(historyPath)) {
            return null;
        }
        try {
            return HistoryStore.load(historyPath);
        } catch (RuntimeException e) {
            return null;
        }
    }

    // ---- Score and coverage against their targets ------------------------------------

    private static void appendScoreChart(
            StringBuilder sb, @Nullable HistoryStore store, double currentScore,
            List<String> runLabels, @Nullable String target) {
        List<Double> scores = new ArrayList<>();
        if (null != store) {
            for (int i = 0; i < store.getRuns().size(); i++) {
                scores.add(store.snapshot(i).getScore() * 100.0);
            }
        }
        scores.add(currentScore);
        sb.append("<h3>Bradley score</h3>\n");
        sb.append(lineChart("score", scores, runLabels, target, "trends.score_target", "#1a7f37"));
        if (null == store) {
            sb.append("<p class=\"muted\">No delta log wired — the current run only.</p>\n");
        }
    }

    private static void appendCoverageChart(
            StringBuilder sb, List<ClassCoverage> coverage, @Nullable String seriesPath,
            @Nullable String target) {
        List<Double> percents = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        Map<String, Map<String, int[]>> series = DeltasTab.readSeries(seriesPath);
        // The series is append-only per run; its timestamp order is the run order (the same
        // assumption the Deltas tab's last-recorded-run read makes).
        int index = 1;
        for (Map<String, int[]> run : series.values()) {
            int covered = 0;
            int total = 0;
            for (int[] counts : run.values()) {
                covered += counts[0];
                total += counts[1];
            }
            percents.add(total == 0 ? 0.0 : 100.0 * covered / total);
            labels.add(String.valueOf(index));
            index++;
        }
        int covered = 0;
        int total = 0;
        for (ClassCoverage classCoverage : coverage) {
            covered += classCoverage.getCoveredCount();
            total += classCoverage.getCodeCount();
        }
        percents.add(total == 0 ? 0.0 : 100.0 * covered / total);
        labels.add(CURRENT);
        sb.append("<h3>Line coverage</h3>\n");
        sb.append(lineChart("coverage", percents, labels, target, "trends.coverage_target",
                "#0969da"));
        if (series.isEmpty()) {
            sb.append("<p class=\"muted\">No coverage series wired — the current run only.</p>\n");
        }
    }

    // ---- Verdict changes per run -------------------------------------------------------

    private static void appendVerdictChanges(
            StringBuilder sb, @Nullable LogScan scan, @Nullable RunDelta currentDelta) {
        List<Integer> counts = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (null != scan) {
            for (LogScan.Run run : scan.getRuns()) {
                counts.add(run.getVerdictChanges());
                labels.add(String.valueOf(counts.size()));
            }
        }
        int current = 0;
        if (null != currentDelta) {
            for (bradley.pit.history.Transition transition : currentDelta.getTransitions()) {
                if (transition.from() != transition.to()) {
                    current++;
                }
            }
        }
        counts.add(current);
        labels.add(CURRENT);
        sb.append("<h3>Verdict changes per run</h3>\n");
        sb.append(barChart(counts, labels));
    }

    // ---- Per-domain survivor trends ---------------------------------------------------

    private static void appendDomainSurvivors(
            StringBuilder sb, @Nullable HistoryStore store, List<MutationFinding> findings,
            int logRuns) {
        Map<MutantKey, Set<String>> currentLabels = new HashMap<>();
        Map<String, int[]> currentByDomain = new TreeMap<>();
        for (MutationFinding finding : findings) {
            currentLabels.put(finding.getKey(), new LinkedHashSet<>(finding.getDomains()));
            if (counts(finding)) {
                for (String domain : finding.getDomains().isEmpty()
                        ? Set.of(NO_DOMAIN) : finding.getDomains()) {
                    currentByDomain.computeIfAbsent(domain, k -> new int[1])[0]++;
                }
            }
        }
        List<Map<String, Integer>> columns = new ArrayList<>();
        if (null != store) {
            for (int i = 0; i < logRuns; i++) {
                columns.add(domainCounts(store.snapshot(i).getResults(), currentLabels));
            }
        }
        columns.add(toCounts(currentByDomain));
        sb.append("<h3>Survivors by domain</h3>\n");
        appendMatrix(sb, "domain-survivors", "data-domain", "Domain", columns);
        sb.append("<p class=\"muted\">Domain labels are the current run's — the delta log carries "
                + "no per-run domain attribution.</p>\n");
    }

    private static Map<String, Integer> domainCounts(
            Map<MutantKey, MutantResult> results, Map<MutantKey, Set<String>> currentLabels) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Map.Entry<MutantKey, MutantResult> entry : results.entrySet()) {
            MutantResult result = entry.getValue();
            if (MutantStatus.SURVIVED != result.getStatus() || result.getAcknowledged()
                    || result.getLevel() == StakeLevel.IGNORABLE) {
                continue;
            }
            Set<String> domains = currentLabels.getOrDefault(entry.getKey(), Set.of());
            for (String domain : domains.isEmpty() ? Set.of(NO_DOMAIN) : domains) {
                counts.merge(domain, 1, Integer::sum);
            }
        }
        return counts;
    }

    /** A finding counts toward the survivor matrices exactly as the totals exclude (P7.1/P7.2). */
    private static boolean counts(MutationFinding finding) {
        return null == finding.getAcknowledgement()
                && finding.getStake().getLevel() != StakeLevel.IGNORABLE;
    }

    // ---- Operator kill rate ------------------------------------------------------------

    private static void appendOperatorKillRate(
            StringBuilder sb, @Nullable HistoryStore store, List<MutationFinding> findings,
            int logRuns) {
        Map<String, int[]> currentByOperator = new TreeMap<>();
        for (MutationFinding finding : findings) {
            if (!counts(finding)) {
                continue;
            }
            int[] killedSurvived = currentByOperator.computeIfAbsent(
                    finding.getOperatorId(), k -> new int[2]);
            if (MutantStatus.KILLED == finding.getStatus()) {
                killedSurvived[0]++;
            } else if (MutantStatus.SURVIVED == finding.getStatus()) {
                killedSurvived[1]++;
            }
        }
        List<Map<String, int[]>> columns = new ArrayList<>();
        if (null != store) {
            for (int i = 0; i < logRuns; i++) {
                columns.add(operatorCounts(store.snapshot(i).getResults()));
            }
        }
        columns.add(currentByOperator);
        sb.append("<h3>Operator kill rate</h3>\n");
        appendOperatorMatrix(sb, columns);
        sb.append("<p class=\"muted\">Kill rate excludes acknowledged and ignorable results, as "
                + "the totals do.</p>\n");
    }

    private static Map<String, int[]> operatorCounts(Map<MutantKey, MutantResult> results) {
        Map<String, int[]> counts = new TreeMap<>();
        for (Map.Entry<MutantKey, MutantResult> entry : results.entrySet()) {
            MutantResult result = entry.getValue();
            if (result.getAcknowledged() || result.getLevel() == StakeLevel.IGNORABLE) {
                continue;
            }
            int[] killedSurvived =
                    counts.computeIfAbsent(entry.getKey().getOperatorId(), k -> new int[2]);
            if (MutantStatus.KILLED == result.getStatus()) {
                killedSurvived[0]++;
            } else if (MutantStatus.SURVIVED == result.getStatus()) {
                killedSurvived[1]++;
            }
        }
        return counts;
    }

    private static void appendOperatorMatrix(
            StringBuilder sb, List<Map<String, int[]>> columns) {
        Set<String> operators = new TreeSet<>();
        for (Map<String, int[]> column : columns) {
            operators.addAll(column.keySet());
        }
        sb.append("<table class=\"data\" data-chart=\"operator-kill-rate\">\n<thead><tr><th>")
                .append("Operator</th>");
        for (int run = 0; run < columns.size(); run++) {
            sb.append("<th>").append(runLabel(run, columns.size())).append("</th>");
        }
        sb.append("</tr></thead>\n<tbody>\n");
        for (String operator : operators) {
            sb.append("<tr data-operator=\"").append(escape(operator)).append("\"><td>")
                    .append(escape(operator)).append("</td>");
            for (Map<String, int[]> column : columns) {
                int[] killedSurvived = column.get(operator);
                if (null == killedSurvived) {
                    sb.append("<td>–</td>");
                    continue;
                }
                int denominator = killedSurvived[0] + killedSurvived[1];
                if (0 == denominator) {
                    sb.append("<td>–</td>");
                    continue;
                }
                double rate = 100.0 * killedSurvived[0] / denominator;
                sb.append("<td data-killed=\"").append(killedSurvived[0])
                        .append("\" data-survived=\"").append(killedSurvived[1])
                        .append("\" data-rate=\"")
                        .append(String.format(Locale.ROOT, ONE_DECIMAL, rate)).append("\">")
                        .append(String.format(Locale.ROOT, ONE_DECIMAL, rate)).append("%</td>");
            }
            sb.append("</tr>\n");
        }
        sb.append("</tbody>\n</table>\n");
    }

    // ---- Shared matrix / chart rendering ------------------------------------------------

    private static void appendMatrix(
            StringBuilder sb, String chart, String rowAttribute, String rowLabel,
            List<Map<String, Integer>> columns) {
        Set<String> rows = new TreeSet<>();
        for (Map<String, Integer> column : columns) {
            rows.addAll(column.keySet());
        }
        sb.append("<table class=\"data\" data-chart=\"").append(chart).append("\">\n<thead><tr><th>")
                .append(rowLabel).append("</th>");
        for (int run = 0; run < columns.size(); run++) {
            sb.append("<th>").append(runLabel(run, columns.size())).append("</th>");
        }
        sb.append("</tr></thead>\n<tbody>\n");
        for (String row : rows) {
            sb.append("<tr ").append(rowAttribute).append("=\"").append(escape(row))
                    .append("\"><td>").append(escape(row)).append("</td>");
            for (Map<String, Integer> column : columns) {
                Integer count = column.get(row);
                sb.append("<td data-count=\"").append(null == count ? 0 : count).append("\">")
                        .append(null == count ? 0 : count).append("</td>");
            }
            sb.append("</tr>\n");
        }
        sb.append("</tbody>\n</table>\n");
    }

    private static Map<String, Integer> toCounts(Map<String, int[]> source) {
        Map<String, Integer> counts = new TreeMap<>();
        for (Map.Entry<String, int[]> entry : source.entrySet()) {
            counts.put(entry.getKey(), entry.getValue()[0]);
        }
        return counts;
    }

    private static String runLabel(int index, int columns) {
        return index == columns - 1 ? CURRENT : String.valueOf(index + 1);
    }

    /**
     * The inline SVG line chart: one polyline over the run axis (0–100%), a point per run with
     * its value, and the configured threshold as a dashed line when one is set. Coordinates are
     * rounded to one decimal, so the document stays byte-deterministic.
     */
    private static String lineChart(
            String series, List<Double> values, List<String> labels,
            @Nullable String target, String targetKey, String color) {
        int plotWidth = WIDTH - MARGIN_LEFT - MARGIN_RIGHT;
        int plotHeight = HEIGHT - MARGIN_TOP - MARGIN_BOTTOM;
        int count = values.size();
        StringBuilder sb = new StringBuilder();
        sb.append("<svg class=\"chart\" data-chart=\"").append(series)
                .append("\" viewBox=\"0 0 ").append(WIDTH).append(' ').append(HEIGHT)
                .append("\" role=\"img\" aria-label=\"").append(series).append(" per run\">\n");
        sb.append("<text x=\"4\" y=\"").append(MARGIN_TOP + 4)
                .append("\">100</text><text x=\"4\" y=\"").append(HEIGHT - MARGIN_BOTTOM)
                .append("\">0</text>\n");
        @Nullable Double threshold = parseTarget(target, targetKey);
        if (null != threshold) {
            int y = yFor(threshold, plotHeight);
            sb.append("<line data-threshold=\"").append(targetKey)
                    .append("\" data-value=\"")
                    .append(String.format(Locale.ROOT, ONE_DECIMAL, threshold))
                    .append("\" x1=\"").append(MARGIN_LEFT).append("\" y1=\"").append(y)
                    .append("\" x2=\"").append(WIDTH - MARGIN_RIGHT).append("\" y2=\"")
                    .append(y).append("\" stroke=\"#b35900\" stroke-width=\"1.5\"")
                    .append(" stroke-dasharray=\"5,4\"/>");
            sb.append("<text x=\"").append(WIDTH - MARGIN_RIGHT).append(Y_ATTR).append(y - 4)
                    .append("\" text-anchor=\"end\">target ")
                    .append(String.format(Locale.ROOT, ONE_DECIMAL, threshold)).append(TEXT_CLOSE);
        }
        StringBuilder points = new StringBuilder();
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                points.append(' ');
            }
            points.append(fmt(xFor(i, count, plotWidth))).append(',')
                    .append(yFor(values.get(i), plotHeight));
        }
        sb.append("<polyline data-series=\"").append(series)
                .append("\" fill=\"none\" stroke=\"").append(color)
                .append("\" stroke-width=\"2\" points=\"").append(points).append("\"/>\n");
        for (int i = 0; i < count; i++) {
            int x = (int) Math.round(xFor(i, count, plotWidth));
            int y = yFor(values.get(i), plotHeight);
            sb.append("<circle data-run=\"").append(escape(labels.get(i)))
                    .append("\" data-value=\"")
                    .append(String.format(Locale.ROOT, ONE_DECIMAL, values.get(i)))
                    .append("\" cx=\"").append(x).append("\" cy=\"").append(y)
                    .append("\" r=\"3\" fill=\"").append(color).append("\"/>");
            sb.append("<text class=\"value\" x=\"").append(x).append(Y_ATTR).append(y - 7)
                    .append(ANCHOR_MIDDLE)
                    .append(String.format(Locale.ROOT, ONE_DECIMAL, values.get(i))).append(TEXT_CLOSE);
            sb.append("<text x=\"").append(x).append(Y_ATTR).append(HEIGHT - 10)
                    .append(ANCHOR_MIDDLE).append(escape(labels.get(i)))
                    .append(TEXT_CLOSE);
        }
        sb.append("</svg>\n");
        return sb.toString();
    }

    /** The inline SVG bar chart: one bar per run, height proportional to the count. */
    private static String barChart(List<Integer> counts, List<String> labels) {
        int plotHeight = HEIGHT - MARGIN_TOP - MARGIN_BOTTOM;
        int plotWidth = WIDTH - MARGIN_LEFT - MARGIN_RIGHT;
        int barWidth = 36;
        int gap = 16;
        int count = counts.size();
        int max = 1;
        for (Integer value : counts) {
            max = Math.max(max, value);
        }
        int totalWidth = count * barWidth + Math.max(0, count - 1) * gap;
        int startX = MARGIN_LEFT + Math.max(0, (plotWidth - totalWidth) / 2);
        StringBuilder sb = new StringBuilder();
        sb.append("<svg class=\"chart\" data-chart=\"verdict-changes\" viewBox=\"0 0 ")
                .append(WIDTH).append(' ').append(HEIGHT)
                .append("\" role=\"img\" aria-label=\"verdict changes per run\">\n");
        for (int i = 0; i < count; i++) {
            int x = startX + i * (barWidth + gap);
            int height = (int) Math.round(
                    (double) counts.get(i) / max * plotHeight);
            int y = HEIGHT - MARGIN_BOTTOM - height;
            sb.append("<rect data-run=\"").append(escape(labels.get(i)))
                    .append("\" data-count=\"").append(counts.get(i))
                    .append("\" x=\"").append(x).append(Y_ATTR).append(y)
                    .append("\" width=\"").append(barWidth).append("\" height=\"")
                    .append(height).append("\" fill=\"#b35900\"/>");
            sb.append("<text class=\"value\" x=\"").append(x + barWidth / 2)
                    .append(Y_ATTR).append(y - 5)
                    .append(ANCHOR_MIDDLE).append(counts.get(i)).append(TEXT_CLOSE);
            sb.append("<text x=\"").append(x + barWidth / 2)
                    .append(Y_ATTR).append(HEIGHT - 10)
                    .append(ANCHOR_MIDDLE).append(escape(labels.get(i)))
                    .append(TEXT_CLOSE);
        }
        sb.append("</svg>\n");
        return sb.toString();
    }

    private static double xFor(int index, int count, int plotWidth) {
        if (1 == count) {
            return MARGIN_LEFT + plotWidth / 2.0;
        }
        return MARGIN_LEFT + (double) index * plotWidth / (count - 1);
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, ONE_DECIMAL, value);
    }

    private static int yFor(double percent, int plotHeight) {
        int y = (int) Math.round(MARGIN_TOP + (100.0 - percent) / 100.0 * plotHeight);
        return Math.max(MARGIN_TOP, Math.min(HEIGHT - MARGIN_BOTTOM, y));
    }

    /**
     * The configured target, parsed where it is consumed (the P3.3 spec-carrying-key precedent):
     * absent = no threshold line, a non-numeric value fails loudly naming the key.
     */
    private static @Nullable Double parseTarget(@Nullable String raw, String key) {
        if (null == raw || raw.isBlank()) {
            return null;
        }
        try {
            return Double.parseDouble(raw);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(key + " is not a number: " + raw, e);
        }
    }

    private static String escape(String raw) {
        return ReportWriter.escape(raw);
    }
}