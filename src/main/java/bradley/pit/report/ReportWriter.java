/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.annotations.StakeLevel;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * Renders the run's human-facing HTML report (contract P8.1): Bradley's exclusion-aware totals and
 * the survivable section, grouped per declaring test element and per {@code @Domain} label. The
 * document is a pure function of the findings — deterministic, no discovery-order drift — and
 * never touches PIT's own statistics. Only acknowledged results reach the section; every other
 * result contributes to the totals alone.
 *
 * <p>Contract P8.3 adds the survivable history bars: when a delta log is readable, every
 * acknowledged line item carries one cell per recorded run of its own {@link MutantKey}'s window
 * (the log's runs since the last re-baseline, in log order), plus one final cell for the current
 * run derived from the finding itself. The log is best effort — unreadable or absent, the report
 * renders without bars (P8.3#O3 and the failure behaviour).
 */
public final class ReportWriter {

    private static final String NO_ELEMENT = "(no element)";

    private static final String CSS = ""
            + "body { font-family: -apple-system, 'Segoe UI', Roboto, sans-serif;"
            + " color: #1f2328; margin: 24px 32px; line-height: 1.45; }\n"
            + "h1 { font-size: 22px; margin: 0 0 16px; }\n"
            + "h2 { font-size: 17px; margin: 0 0 8px; }\n"
            + "h3 { font-size: 12px; margin: 20px 0 6px; color: #57606a; text-transform: uppercase;"
            + " letter-spacing: .05em; }\n"
            + "h4 { font-family: ui-monospace, SFMono-Regular, monospace; font-size: 13px;"
            + " margin: 14px 0 4px; }\n"
            + "#totals { border: 1px solid #d0d7de; border-radius: 8px; padding: 12px 16px; }\n"
            + "ul { margin: 0 0 8px; padding-left: 20px; }\n"
            + "li.ack { margin: 4px 0; font-size: 13px; }\n"
            + ".status { display: inline-block; min-width: 72px; padding: 1px 6px;"
            + " border-radius: 4px; font-size: 11px; font-weight: 600; color: #fff; }\n"
            + ".status-KILLED { background: #1a7f37; }\n"
            + ".status-SURVIVED { background: #cf222e; }\n"
            + ".status-TIMED_OUT, .status-EQUIVALENT, .status-NO_COVERAGE, .status-NON_VIABLE,"
            + " .status-MEMORY_ERROR, .status-RUN_ERROR { background: #8b949e; }\n"
            + ".loc { color: #57606a; font-family: ui-monospace, monospace; font-size: 12px; }\n"
            + ".desc { font-weight: 600; }\n"
            + ".text { color: #57606a; font-style: italic; }\n"
            + ".muted { color: #57606a; }\n"
            + ".bar { display: inline-flex; gap: 2px; margin-left: 6px; vertical-align: middle; }\n"
            + ".bar > span { display: inline-block; width: 10px; height: 10px; border-radius: 2px;"
            + " background: #8b949e; }\n"
            + ".bar > .status-KILLED { background: #1a7f37; }\n"
            + ".bar > .status-SURVIVED { background: #cf222e; }\n";

    private ReportWriter() {}

    /** Renders the report document for the run's findings, without history bars (P8.1). */
    public static String write(List<MutationFinding> findings) {
        return write(findings, null);
    }

    /**
     * Renders the report document with the P8.3 survivable history bars: {@code historyPath} is the
     * delta log to read, or {@code null} when the run sets none — no bars either way.
     */
    public static String write(List<MutationFinding> findings, @Nullable Path historyPath) {
        int killed = 0;
        int survived = 0;
        List<MutationFinding> acknowledged = new ArrayList<>();
        for (MutationFinding finding : findings) {
            if (null != finding.getAcknowledgement()) {
                acknowledged.add(finding);
                continue;
            }
            if (finding.getStake().getLevel() == StakeLevel.IGNORABLE) {
                continue;
            }
            if (finding.getStatus() == MutantStatus.KILLED) {
                killed++;
            } else if (finding.getStatus() == MutantStatus.SURVIVED) {
                survived++;
            }
        }
        int denominator = killed + survived;
        String score = String.format(Locale.ROOT, "%.1f",
                denominator == 0 ? 0.0 : 100.0 * killed / denominator);

        acknowledged.sort((a, b) -> sortKey(a).compareTo(sortKey(b)));
        Map<String, List<MutationFinding>> byElement = new TreeMap<>();
        Map<String, List<MutationFinding>> byDomain = new TreeMap<>();
        for (MutationFinding finding : acknowledged) {
            SurvivableAcknowledgement ack = finding.getAcknowledgement();
            if (null == ack) {
                continue;
            }
            String element = ack.getElement().isEmpty() ? NO_ELEMENT : ack.getElement();
            byElement.computeIfAbsent(element, k -> new ArrayList<>()).add(finding);
            for (String domain : new TreeSet<>(ack.getDomains())) {
                byDomain.computeIfAbsent(domain, k -> new ArrayList<>()).add(finding);
            }
        }

        StringBuilder sb = new StringBuilder();
        sb.append("<!doctype html>\n<html lang=\"en\">\n<head>\n<meta charset=\"utf-8\">\n")
                .append("<title>Bradley report</title>\n<style>\n").append(CSS)
                .append("</style>\n</head>\n<body>\n<h1>Bradley report</h1>\n")
                .append("<section id=\"totals\" data-killed=\"").append(killed)
                .append("\" data-survived=\"").append(survived)
                .append("\" data-acknowledged=\"").append(acknowledged.size())
                .append("\" data-score=\"").append(score).append("\">\n")
                .append("<h2>Totals</h2>\n")
                .append("<p><b>Bradley score: ").append(score).append("%</b> — ")
                .append(killed).append(" killed · ").append(survived).append(" survived · ")
                .append(acknowledged.size())
                .append(" acknowledged (excluded from both counts)</p>\n")
                .append("</section>\n<section id=\"survivable\">\n<h2>Survivable</h2>\n");
        Map<MutantKey, List<String>> windows = historyWindows(historyPath);
        if (acknowledged.isEmpty()) {
            sb.append("<p class=\"muted\">No acknowledged results in this run.</p>\n");
        } else {
            sb.append("<h3>By test element</h3>\n");
            for (Map.Entry<String, List<MutationFinding>> group : byElement.entrySet()) {
                appendGroup(sb, "element", "data-element", group.getKey(), group.getValue(), windows);
            }
            if (!byDomain.isEmpty()) {
                sb.append("<h3>By domain</h3>\n");
                for (Map.Entry<String, List<MutationFinding>> group : byDomain.entrySet()) {
                    appendGroup(sb, "domain", "data-domain", group.getKey(), group.getValue(), windows);
                }
            }
        }
        sb.append("</section>\n</body>\n</html>\n");
        return sb.toString();
    }

    /**
     * The P8.3 bar window: each mutant key's recorded statuses, oldest first, over the log's runs
     * since the last re-baseline boundary. Best effort — an absent or unreadable log yields an
     * empty map, and the report renders without bars.
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the contract's failure behaviour is the catch
    private static Map<MutantKey, List<String>> historyWindows(@Nullable Path historyPath) {
        if (null == historyPath || !Files.exists(historyPath)) {
            return Map.of();
        }
        try {
            HistoryStore store = HistoryStore.load(historyPath);
            List<String> configs = new ArrayList<>();
            store.getRuns().forEach(run -> configs.add(run.getConfigHash()));
            // The window starts at the last re-baseline: a config change resets the state, so the
            // bar never crosses one (P8.3#I1/O4). The boundary is the run AFTER the last config
            // change — scanning forward, the first index whose config differs from its predecessor.
            int start = 0;
            for (int i = 1; i < configs.size(); i++) {
                if (!configs.get(i - 1).equals(configs.get(i))) {
                    start = i;
                }
            }
            Map<MutantKey, List<String>> windows = new LinkedHashMap<>();
            for (int runIndex = start; runIndex < configs.size(); runIndex++) {
                Map<MutantKey, MutantResult> snapshot = store.snapshot(runIndex).getResults();
                for (Map.Entry<MutantKey, MutantResult> entry : snapshot.entrySet()) {
                    windows.computeIfAbsent(entry.getKey(), k -> new ArrayList<>())
                            .add(entry.getValue().getStatus().name());
                }
            }
            return windows;
        } catch (RuntimeException e) {
            // The bars are best effort: a log that cannot be read renders no bars, no failure.
            return Map.of();
        }
    }

    private static void appendGroup(
            StringBuilder sb, String cssClass, String attribute, String label,
            List<MutationFinding> items, Map<MutantKey, List<String>> windows) {
        sb.append("<section class=\"").append(cssClass).append("\" ")
                .append(attribute).append("=\"").append(escape(label)).append("\">\n")
                .append("<h4>").append(escape(label)).append("</h4>\n<ul>\n");
        for (MutationFinding finding : items) {
            appendItem(sb, finding, windows);
        }
        sb.append("</ul>\n</section>\n");
    }

    private static void appendItem(
            StringBuilder sb, MutationFinding finding, Map<MutantKey, List<String>> windows) {
        SurvivableAcknowledgement ack = finding.getAcknowledgement();
        String status = finding.getStatus().name();
        sb.append("<li class=\"ack\" data-status=\"").append(status).append("\">")
                .append("<span class=\"status status-").append(status).append("\">")
                .append(status).append("</span> ")
                .append("<span class=\"desc\">").append(escape(finding.getDescription()))
                .append("</span> ")
                .append("<span class=\"loc\">").append(escape(finding.getFile()))
                .append(':').append(finding.getLine()).append(' ')
                .append(escape(finding.getOperatorId())).append("</span>");
        appendBar(sb, finding, windows);
        if (null != ack && !ack.getText().isEmpty()) {
            sb.append(" <span class=\"text\">").append(escape(ack.getText())).append("</span>");
        }
        sb.append("</li>\n");
    }

    /**
     * The P8.3 bar: one cell per recorded run of the key's own window (log order), then one final
     * cell for the current run derived from the finding (P8.3 log read-point ruling). N is the
     * 1-based run index within the window, so the current cell is the next number after the log's
     * runs. A key with no recorded history gets no bar — absence is not a gray row (P8.3#O3).
     */
    private static void appendBar(
            StringBuilder sb, MutationFinding finding, Map<MutantKey, List<String>> windows) {
        List<String> history = windows.get(finding.getKey());
        if (null == history || history.isEmpty()) {
            return;
        }
        sb.append(" <span class=\"bar\">");
        for (int i = 0; i < history.size(); i++) {
            appendCell(sb, i + 1, history.get(i));
        }
        appendCell(sb, history.size() + 1, finding.getStatus().name());
        sb.append("</span>");
    }

    private static void appendCell(StringBuilder sb, int runNumber, String status) {
        sb.append("<span class=\"status-").append(status).append("\" title=\"run ")
                .append(runNumber).append(": ").append(status).append("\"></span>");
    }

    /** A total sort key over every field a line item renders, so input order cannot drift output. */
    private static String sortKey(MutationFinding finding) {
        SurvivableAcknowledgement ack = finding.getAcknowledgement();
        return String.join("\u0000",
                null == finding.getFile() ? "" : finding.getFile(),
                String.format(Locale.ROOT, "%010d", finding.getLine()),
                finding.getOperatorId(),
                finding.getStatus().name(),
                null == finding.getDescription() ? "" : finding.getDescription(),
                null == ack ? "" : ack.getElement(),
                null == ack ? "" : ack.getText(),
                null == ack ? "" : String.join("\u0001", new TreeSet<>(ack.getDomains())));
    }

    private static String escape(String raw) {
        if (null == raw) {
            return "";
        }
        StringBuilder out = new StringBuilder(raw.length() + 16);
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            switch (c) {
                case '&':
                    out.append("&amp;");
                    break;
                case '<':
                    out.append("&lt;");
                    break;
                case '>':
                    out.append("&gt;");
                    break;
                case '"':
                    out.append("&quot;");
                    break;
                case '\'':
                    out.append("&#39;");
                    break;
                default:
                    out.append(c);
            }
        }
        return out.toString();
    }
}
