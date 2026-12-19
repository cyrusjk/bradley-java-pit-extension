/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunDelta;
import bradley.pit.history.Transition;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import org.jspecify.annotations.Nullable;

/**
 * The Deltas tab (contract R5, D1's second ordered tab — "what changed since the last run"): the
 * windowed short-iteration check over the delta log. The window is the log's runs since the last
 * re-baseline plus the current run — the same window the P8.3 history bars use, so the two never
 * disagree. Per-run fixed/added/removed counts track the window; the current run's newly-failed
 * and newly-uncovered mutants are listed linked to their location, with the DESIGN §6.2 diagnosis
 * per transition; the coverage change compares the last recorded coverage run with the current
 * one.
 *
 * <p>Every input is best effort: no log, no comparable current delta or no coverage series each
 * renders that section's absent state, never a failure.
 */
final class DeltasTab {

    private static final String CELL_SEP = "</td><td>";

    private DeltasTab() {}

    static String render(
            @Nullable Path historyPath, @Nullable RunDelta currentDelta,
            List<MutationFinding> findings, List<ClassCoverage> coverage,
            @Nullable String coverageSeriesPath) {
        StringBuilder sb = new StringBuilder();
        LogScan scan = LogScan.load(historyPath);
        List<LogScan.Run> logRuns = null == scan ? List.of() : scan.getRuns();

        appendWindowNote(sb, scan, logRuns, currentDelta);
        appendPerRunTable(sb, logRuns, currentDelta);
        appendCurrentChanges(sb, currentDelta, findings);
        appendCoverageChange(sb, coverage, coverageSeriesPath);
        return sb.toString();
    }

    private static void appendWindowNote(
            StringBuilder sb, @Nullable LogScan scan, List<LogScan.Run> logRuns,
            @Nullable RunDelta currentDelta) {
        if (null == scan || logRuns.isEmpty()) {
            sb.append("<p class=\"muted\" data-window=\"none\">")
                    .append(null == currentDelta
                            ? "No delta log wired — the current run has nothing to compare against."
                            : "The delta log holds no recorded run yet — the current run is the "
                                    + "first recorded delta.")
                    .append("</p>\n");
            return;
        }
        List<String> configs = new ArrayList<>();
        for (LogScan.Run run : logRuns) {
            configs.add(run.getConfigHash());
        }
        int start = ReportWriter.windowStart(configs);
        sb.append("<p class=\"muted\" data-window-start=\"").append(start + 1)
                .append("\" data-window-runs=\"").append(logRuns.size() - start).append("\">")
                .append("Window: log runs ").append(start + 1).append('–').append(logRuns.size());
        if (start > 0) {
            sb.append(" (re-baselined at run ").append(start + 1).append(")");
        }
        sb.append(" + the current run.</p>\n");
        if (null != currentDelta && currentDelta.isRebaseline()) {
            sb.append("<p class=\"muted\" data-rebaseline=\"")
                    .append(escape(null == currentDelta.reason() ? "" : currentDelta.reason()))
                    .append("\">Re-baseline: ")
                    .append(escape(null == currentDelta.reason() ? "" : currentDelta.reason()))
                    .append(" — everything reads as new.</p>\n");
        }
    }

    private static void appendPerRunTable(
            StringBuilder sb, List<LogScan.Run> logRuns, @Nullable RunDelta currentDelta) {
        sb.append("<h3>Per run</h3>\n<table class=\"data\" data-chart=\"run-counts\">\n")
                .append("<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th>")
                .append("<th>Added</th><th>Removed</th></tr></thead>\n<tbody>\n");
        int runNumber = 1;
        for (LogScan.Run run : logRuns) {
            appendCountRow(sb, String.valueOf(runNumber), run.getVerdictChanges(),
                    run.getFixed(), run.getAdded(), run.getRemoved());
            runNumber++;
        }
        if (null != currentDelta) {
            int verdictChanges = 0;
            int fixed = 0;
            for (Transition transition : currentDelta.getTransitions()) {
                if (transition.from() != transition.to()) {
                    verdictChanges++;
                    if (MutantStatus.KILLED == transition.to()
                            && MutantStatus.KILLED != transition.from()) {
                        fixed++;
                    }
                }
            }
            appendCountRow(sb, "current", verdictChanges, fixed,
                    currentDelta.getNewMutants().size(), currentDelta.getRemoved().size());
        }
        sb.append("</tbody>\n</table>\n");
    }

    private static void appendCountRow(
            StringBuilder sb, String label,
            int verdictChanges, int fixed, int added, int removed) {
        sb.append("<tr data-run=\"").append(escape(label))
                .append("\" data-verdict-changes=\"").append(verdictChanges)
                .append("\" data-fixed=\"").append(fixed)
                .append("\" data-added=\"").append(added)
                .append("\" data-removed=\"").append(removed).append("\"><td>")
                .append(escape(label)).append(CELL_SEP).append(verdictChanges)
                .append(CELL_SEP).append(fixed).append(CELL_SEP).append(added)
                .append(CELL_SEP).append(removed).append("</td></tr>\n");
    }

    private static void appendCurrentChanges(
            StringBuilder sb, @Nullable RunDelta currentDelta, List<MutationFinding> findings) {
        Map<MutantKey, MutationFinding> byKey = new HashMap<>();
        for (MutationFinding finding : findings) {
            byKey.put(finding.getKey(), finding);
        }
        List<Transition> newlyFailed = new ArrayList<>();
        List<Transition> newlyUncovered = new ArrayList<>();
        if (null != currentDelta) {
            for (Transition transition : currentDelta.getTransitions()) {
                if (MutantStatus.KILLED == transition.from()
                        && MutantStatus.KILLED != transition.to()) {
                    newlyFailed.add(transition);
                }
                if (MutantStatus.NO_COVERAGE == transition.to()
                        && MutantStatus.NO_COVERAGE != transition.from()) {
                    newlyUncovered.add(transition);
                }
            }
        }
        appendTransitionList(sb, "Newly failed", newlyFailed, byKey);
        appendTransitionList(sb, "Newly uncovered", newlyUncovered, byKey);
    }

    private static void appendTransitionList(
            StringBuilder sb, String heading, List<Transition> transitions,
            Map<MutantKey, MutationFinding> byKey) {
        sb.append("<h3>").append(heading).append("</h3>\n");
        if (transitions.isEmpty()) {
            sb.append("<p class=\"muted\" data-count=\"0\">None.</p>\n");
            return;
        }
        sb.append("<ul class=\"delta-list\" data-count=\"").append(transitions.size()).append("\">\n");
        for (Transition transition : transitions) {
            String from = transition.from().name();
            String to = transition.to().name();
            sb.append("<li class=\"delta-item\" data-transition=\"").append(from)
                    .append('&').append("gt;").append(to)
                    .append("\" data-diagnosis=\"").append(escape(diagnosis(transition)))
                    .append("\"><span class=\"status status-").append(to).append("\">")
                    .append(to).append("</span> ")
                    .append("<span class=\"desc\">").append(escape(diagnosis(transition)))
                    .append("</span> ");
            appendLocation(sb, transition, byKey);
            sb.append("</li>\n");
        }
        sb.append("</ul>\n");
    }

    /** The DESIGN §6.2 diagnosis for a transition; the generic verdict change when unmapped. */
    private static String diagnosis(Transition transition) {
        MutantStatus from = transition.from();
        MutantStatus to = transition.to();
        if (MutantStatus.KILLED == from && MutantStatus.SURVIVED == to) {
            return "test erosion";
        }
        if (MutantStatus.NO_COVERAGE == from && MutantStatus.SURVIVED == to) {
            return "line reached, still not killed";
        }
        if (MutantStatus.KILLED == from && MutantStatus.NO_COVERAGE == to) {
            return "test or path removed";
        }
        if (MutantStatus.KILLED == from && MutantStatus.TIMED_OUT == to) {
            return "performance regression";
        }
        if (MutantStatus.KILLED == from && MutantStatus.UNSTABLE_KILL == to) {
            return "flaky test";
        }
        return "verdict change";
    }

    /** The linked location: the current finding's file:line when the key is still present. */
    private static void appendLocation(
            StringBuilder sb, Transition transition, Map<MutantKey, MutationFinding> byKey) {
        MutationFinding finding = byKey.get(transition.getMutant().getKey());
        if (null != finding) {
            sb.append("<span class=\"loc\">").append(escape(finding.getFile()))
                    .append(':').append(finding.getLine()).append(' ')
                    .append(escape(finding.getOperatorId())).append("</span> ");
            sb.append("<span class=\"desc\">").append(escape(finding.getDescription()))
                    .append("</span>");
            return;
        }
        MutantAddress address = transition.getMutant().getAddress();
        sb.append("<span class=\"loc\">").append(escape(address.getClassName()))
                .append(':').append(address.getSourceLine()).append(' ')
                .append(escape(transition.getMutant().getKey().getOperatorId())).append("</span>");
    }

    private static void appendCoverageChange(
            StringBuilder sb, List<ClassCoverage> coverage, @Nullable String seriesPath) {
        sb.append("<h3>Coverage change</h3>\n");
        Map<String, int[]> current = new TreeMap<>();
        for (ClassCoverage classCoverage : coverage) {
            current.put(classCoverage.getClassName(),
                    new int[] {classCoverage.getCoveredCount(), classCoverage.getCodeCount()});
        }
        Map<String, Map<String, int[]>> series = readSeries(seriesPath);
        if (series.isEmpty()) {
            sb.append("<p class=\"muted\" data-count=\"0\">")
                    .append(null == seriesPath
                            ? "No coverage series wired — no coverage change to report."
                            : "The coverage series is unreadable — no coverage change to report.")
                    .append("</p>\n");
            return;
        }
        // The last recorded run is the most recent timestamp in the series; the current run's
        // coverage is the live one the factory resolved (its events append after the report).
        String lastTimestamp = null;
        for (String timestamp : series.keySet()) {
            if (null == lastTimestamp || timestamp.compareTo(lastTimestamp) > 0) {
                lastTimestamp = timestamp;
            }
        }
        Map<String, int[]> before = series.get(lastTimestamp);
        int coveredBefore = 0;
        int totalBefore = 0;
        for (int[] counts : before.values()) {
            coveredBefore += counts[0];
            totalBefore += counts[1];
        }
        int coveredAfter = 0;
        int totalAfter = 0;
        for (int[] counts : current.values()) {
            coveredAfter += counts[0];
            totalAfter += counts[1];
        }
        sb.append("<p class=\"muted\" data-covered-before=\"").append(coveredBefore)
                .append("\" data-covered-after=\"").append(coveredAfter)
                .append("\" data-total-before=\"").append(totalBefore)
                .append("\" data-total-after=\"").append(totalAfter)
                .append("\" data-delta=\"").append(coveredAfter - coveredBefore)
                .append("\">Last recorded run → current: ").append(coveredBefore).append('/')
                .append(totalBefore).append(" → ").append(coveredAfter).append('/')
                .append(totalAfter).append(" (")
                .append(coveredAfter - coveredBefore >= 0 ? "+" : "")
                .append(coveredAfter - coveredBefore).append(" covered lines)</p>\n");
        Map<String, int[]> changed = new TreeMap<>();
        for (String className : union(before.keySet(), current.keySet())) {
            int[] b = before.getOrDefault(className, new int[] {0, 0});
            int[] a = current.getOrDefault(className, new int[] {0, 0});
            if (b[0] != a[0] || b[1] != a[1]) {
                changed.put(className, a);
            }
        }
        if (changed.isEmpty()) {
            sb.append("<p class=\"muted\" data-count=\"0\">No class changed coverage.</p>\n");
            return;
        }
        sb.append("<table class=\"data\" data-chart=\"coverage-change\">\n<thead><tr><th>Class")
                .append("</th><th>Covered before</th><th>Covered after</th><th>Total lines")
                .append("</th></tr></thead>\n<tbody>\n");
        for (Map.Entry<String, int[]> entry : changed.entrySet()) {
            int[] b = before.getOrDefault(entry.getKey(), new int[] {0, 0});
            int[] a = entry.getValue();
            sb.append("<tr data-class=\"").append(escape(entry.getKey()))
                    .append("\" data-covered-before=\"").append(b[0])
                    .append("\" data-covered-after=\"").append(a[0])
                    .append("\" data-total=\"").append(a[1]).append("\"><td>")
                    .append(escape(entry.getKey())).append(CELL_SEP).append(b[0])
                    .append(CELL_SEP).append(a[0]).append(CELL_SEP).append(a[1])
                    .append("</td></tr>\n");
        }
        sb.append("</tbody>\n</table>\n");
    }

    /** The series grouped by timestamp: one entry per recorded run, per-class covered/total. */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the best-effort read is the contract
    static Map<String, Map<String, int[]>> readSeries(@Nullable String seriesPath) {
        Map<String, Map<String, int[]>> series = new TreeMap<>();
        if (null == seriesPath || !Files.exists(Path.of(seriesPath))) {
            return series;
        }
        try {
            for (String line : Files.readAllLines(Path.of(seriesPath))) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                Map<String, Object> record = asMap(bradley.pit.history.Json.parse(trimmed));
                String timestamp = String.valueOf(record.get("timestamp"));
                String className = String.valueOf(record.get("className"));
                int covered = ((Number) record.get("coveredLines")).intValue();
                int total = ((Number) record.get("totalLines")).intValue();
                series.computeIfAbsent(timestamp, k -> new TreeMap<>())
                        .put(className, new int[] {covered, total});
            }
        } catch (IOException | RuntimeException e) {
            return new TreeMap<>();
        }
        return series;
    }

    private static List<String> union(java.util.Set<String> a, java.util.Set<String> b) {
        List<String> all = new ArrayList<>(a);
        for (String value : b) {
            if (!a.contains(value)) {
                all.add(value);
            }
        }
        all.sort(String::compareTo);
        return all;
    }

    private static Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) {
            throw new IllegalArgumentException("expected a JSON object");
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> map = (Map<String, Object>) value;
        return map;
    }

    private static String escape(String raw) {
        return ReportWriter.escape(raw);
    }
}