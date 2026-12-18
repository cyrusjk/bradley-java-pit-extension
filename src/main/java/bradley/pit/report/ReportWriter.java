/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import bradley.annotations.StakeLevel;
import bradley.pit.accesspath.AccessPathDecision;
import bradley.pit.accesspath.ApplicabilityPolicy;
import bradley.pit.accesspath.TypeRole;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.identity.MutantKey;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * Renders the run's human-facing HTML report (contract P8.1): Bradley's exclusion-aware totals and
 * the survivable section, grouped per declaring test element and per {@code @Domain} label. The
 * document is a pure function of the findings — deterministic, no discovery-order drift — and
 * never touches PIT's own statistics. Only acknowledged results reach the section; every other
 * result contributes to the totals alone.
 *
 * <p>Contract P3.5 adds the exclusions section: when glob patterns are configured, every pattern's
 * match count is listed in configured order — a zero-match pattern marked {@code matched nothing} —
 * followed by the excluded mutants per pattern. With no patterns configured the section is absent
 * and the document is byte-identical to the pre-P3.5 report.
 *
 * <p>Contract P8.3 adds the survivable history bars: when a delta log is readable, every
 * acknowledged line item carries one cell per recorded run of its own {@link MutantKey}'s window
 * (the log's runs since the last re-baseline, in log order), plus one final cell for the current
 * run derived from the finding itself. The log is best effort — unreadable or absent, the report
 * renders without bars (P8.3#O3 and the failure behaviour).
 * <p>Contract R5 grows the three-tab structure (D1): the Coverage, Deltas and Trends tabs —
 * ordered, no single primary lens — render between the totals and the detail sections when the
 * caller supplies {@link TabData}. Without tab data the document is the pre-R5 report, byte for
 * byte.
 */
@Slf4j
public final class ReportWriter {

    private static final String NO_ELEMENT = "(no element)";

    private static final String SECTION_CLOSE = "</section>\n";

    private static final String QUOTED_GT = "\">";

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
            + ".bar > .status-SURVIVED { background: #cf222e; }\n"
            // The R5 tab structure: radio-input tabs (no script) + the coverage tree + data tables.
            + ".tabs { margin: 16px 0; }\n"
            + ".tabs > input { position: absolute; opacity: 0; }\n"
            + ".tabs > label { display: inline-block; padding: 6px 16px; cursor: pointer;"
            + " font-size: 13px; font-weight: 600; color: #57606a; border: 1px solid #d0d7de;"
            + " border-bottom: none; border-radius: 6px 6px 0 0; background: #f6f8fa; }\n"
            + ".tabs > input:checked + label { color: #1f2328; background: #fff; }\n"
            + ".tab-panel { display: none; border: 1px solid #d0d7de;"
            + " border-radius: 0 6px 6px 6px; padding: 12px 16px; }\n"
            + "#tab-coverage:checked ~ #panel-coverage,"
            + " #tab-deltas:checked ~ #panel-deltas,"
            + " #tab-trends:checked ~ #panel-trends { display: block; }\n"
            + "details.pkg { margin: 2px 0; }\n"
            + "details.pkg > summary { font-family: ui-monospace, monospace; font-size: 13px;"
            + " font-weight: 600; cursor: pointer; padding: 2px 0; }\n"
            + "details.cls { margin: 2px 0 2px 18px; }\n"
            + "details.cls > summary { font-family: ui-monospace, monospace; font-size: 12px;"
            + " cursor: pointer; padding: 1px 0; }\n"
            + "table.cov { border-collapse: collapse; font-family: ui-monospace, monospace;"
            + " font-size: 12px; margin: 4px 0 8px 18px; }\n"
            + "table.cov td { padding: 0 10px 0 0; vertical-align: top; white-space: pre; }\n"
            + "table.cov td.ln { color: #57606a; text-align: right; user-select: none; }\n"
            + "table.cov td.mut { white-space: normal; }\n"
            + "tr.cov-no td.txt { background: #ffebe9; }\n"
            + "tr.cov-none td.txt { color: #8b949e; }\n"
            + "table.data { border-collapse: collapse; font-size: 12px; margin: 4px 0 10px; }\n"
            + "table.data th, table.data td { border: 1px solid #d0d7de; padding: 3px 8px;"
            + " text-align: right; }\n"
            + "table.data th { background: #f6f8fa; }\n"
            + "table.data td:first-child, table.data th:first-child { text-align: left;"
            + " font-family: ui-monospace, monospace; }\n"
            + "ul.delta-list { margin: 0 0 8px; padding-left: 4px; list-style: none; }\n"
            + "li.delta-item { margin: 4px 0; font-size: 13px; }\n"
            + "svg.chart { display: block; margin: 4px 0 12px; max-width: 100%; }\n"
            + "svg.chart text { font-size: 10px; fill: #57606a; }\n"
            + "svg.chart text.value { fill: #1f2328; font-weight: 600; }";

    private ReportWriter() {}

    /**
     * Renders the report document for the run's findings, without history bars (P8.1).
     *
     * @param findings the run's findings
     * @return the HTML report document
     */
    public static String write(List<MutationFinding> findings) {
        return write(findings, null);
    }

    /**
     * Renders the report document with the P8.3 survivable history bars: {@code historyPath} is the
     * delta log to read, or {@code null} when the run sets none — no bars either way.
     *
     * @param findings the run's findings
     * @param historyPath the delta log path, or {@code null}
     * @return the HTML report document
     */
    public static String write(List<MutationFinding> findings, @Nullable Path historyPath) {
        return write(findings, historyPath, ReportConfig.defaults());
    }

    /**
     * Renders the report document with the P8.2 config gates: a disabled section is absent from
     * the document, and {@code history_bars = false} suppresses the P8.3 bar cells.
     *
     * @param findings the run's findings
     * @param historyPath the delta log path, or {@code null}
     * @param config the parsed TOML configuration
     * @return the HTML report document
     */
    public static String write(
            List<MutationFinding> findings, @Nullable Path historyPath, ReportConfig config) {
        return write(findings, historyPath, config, List.of(), List.of());
    }

    /**
     * Renders the report document with the P3.5 exclusions section: {@code exclusionPatterns} is
     * the configured glob list (every pattern's match count is listed, zero included) and
     * {@code exclusions} the run's exclusion records. An empty pattern list renders no section —
     * absence is today's behaviour.
     *
     * @param findings the run's findings
     * @param historyPath the delta log path, or {@code null}
     * @param config the parsed TOML configuration
     * @param exclusionPatterns the configured exclusion globs, in configured order
     * @param exclusions the run's exclusion records
     * @return the HTML report document
     */
    public static String write(
            List<MutationFinding> findings, @Nullable Path historyPath, ReportConfig config,
            List<String> exclusionPatterns, List<ExclusionRecord> exclusions) {
        return write(findings, historyPath, config, exclusionPatterns, exclusions, null);
    }

    /**
     * Renders the report document with the R5 three-tab structure: {@code tabs} carries the
     * per-class coverage, the per-class findings, the coverage series path and the current run's
     * delta. A null {@code tabs} renders the pre-R5 document — the tabs are the grown structure,
     * not a replacement for the sections around them.
     *
     * @param findings the run's findings
     * @param historyPath the delta log path, or {@code null}
     * @param config the parsed TOML configuration
     * @param exclusionPatterns the configured exclusion globs, in configured order
     * @param exclusions the run's exclusion records
     * @param tabs the three-tab inputs, or {@code null}
     * @return the HTML report document
     */
    public static String write(
            List<MutationFinding> findings, @Nullable Path historyPath, ReportConfig config,
            List<String> exclusionPatterns, List<ExclusionRecord> exclusions,
            @Nullable TabData tabs) {
        log.debug("Report sections: totals={}, survivable={}, historyBars={}",
                config.totals(), config.survivable(), config.historyBars());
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
        double scoreValue = denominator == 0 ? 0.0 : 100.0 * killed / denominator;
        String score = String.format(Locale.ROOT, "%.1f", scoreValue);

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
                .append("</style>\n</head>\n<body>\n<h1>Bradley report</h1>\n");
        if (config.totals()) {
            sb.append("<section id=\"totals\" data-killed=\"").append(killed)
                    .append("\" data-survived=\"").append(survived)
                    .append("\" data-acknowledged=\"").append(acknowledged.size())
                    .append("\" data-score=\"").append(score).append("\">\n")
                    .append("<h2>Totals</h2>\n")
                    .append("<p><b>Bradley score: ").append(score).append("%</b> — ")
                    .append(killed).append(" killed · ").append(survived).append(" survived · ")
                    .append(acknowledged.size())
                    .append(" acknowledged (excluded from both counts)</p>\n")
                    .append(SECTION_CLOSE);
        }
        if (null != tabs) {
            appendTabs(sb, findings, historyPath, config, tabs, scoreValue);
        }
        if (hasAccessPath(findings)) {
            appendTaxonomy(sb, findings);
        }
        if (!exclusionPatterns.isEmpty()) {
            appendExclusions(sb, exclusionPatterns, exclusions);
        }
        if (config.survivable()) {
            sb.append("<section id=\"survivable\">\n<h2>Survivable</h2>\n");
            Map<MutantKey, List<String>> windows =
                    config.historyBars() ? historyWindows(historyPath) : Map.of();
            if (acknowledged.isEmpty()) {
                sb.append("<p class=\"muted\">No acknowledged results in this run.</p>\n");
            } else {
                sb.append("<h3>By test element</h3>\n");
                for (Map.Entry<String, List<MutationFinding>> group : byElement.entrySet()) {
                    appendGroup(sb, "element", "data-element", group.getKey(), group.getValue(),
                            windows);
                }
                if (!byDomain.isEmpty()) {
                    sb.append("<h3>By domain</h3>\n");
                    for (Map.Entry<String, List<MutationFinding>> group : byDomain.entrySet()) {
                        appendGroup(sb, "domain", "data-domain", group.getKey(), group.getValue(),
                                windows);
                    }
                }
            }
            sb.append(SECTION_CLOSE);
        }
        sb.append("</body>\n</html>\n");
        return sb.toString();
    }

    /**
     * The R5 tab block (D1's ruling — all three, ordered): radio-input tabs, no script, Coverage
     * first. Each panel is a pure rendering of its tab's data; the panels stay in the document
     * whether displayed or not, so a consumer can read every tab from the file alone.
     */
    private static void appendTabs(
            StringBuilder sb, List<MutationFinding> findings, @Nullable Path historyPath,
            ReportConfig config, TabData tabs, double scoreValue) {
        sb.append("<div class=\"tabs\" id=\"tabs\">\n")
                .append("<input type=\"radio\" name=\"bradley-tab\" id=\"tab-coverage\"")
                .append(" checked=\"checked\">\n")
                .append("<label for=\"tab-coverage\">Coverage</label>\n")
                .append("<input type=\"radio\" name=\"bradley-tab\" id=\"tab-deltas\">\n")
                .append("<label for=\"tab-deltas\">Deltas</label>\n")
                .append("<input type=\"radio\" name=\"bradley-tab\" id=\"tab-trends\">\n")
                .append("<label for=\"tab-trends\">Trends</label>\n")
                .append("<section class=\"tab-panel\" id=\"panel-coverage\">\n<h2>Coverage</h2>\n")
                .append(CoverageTab.render(tabs.getCoverage(), tabs.getFindingsByClass(),
                        findings))
                .append(SECTION_CLOSE)
                .append("<section class=\"tab-panel\" id=\"panel-deltas\">\n<h2>Deltas</h2>\n")
                .append(DeltasTab.render(historyPath, tabs.getCurrentDelta(), findings,
                        tabs.getCoverage(), tabs.getCoverageSeriesPath()))
                .append(SECTION_CLOSE)
                .append("<section class=\"tab-panel\" id=\"panel-trends\">\n<h2>Trends</h2>\n")
                .append(TrendsTab.render(historyPath, tabs.getCurrentDelta(), findings,
                        tabs.getCoverage(), tabs.getCoverageSeriesPath(), config, scoreValue))
                .append(SECTION_CLOSE)
                .append("</div>\n");
    }

    /**
     * The P8.6 survivor taxonomy and suppression counts: each survivor classified from its
     * access-path facts (DESIGN.md §5), each type role's mutant, suppression and relocation
     * counts. The section is rendered only when the run attached access-path facts to its
     * findings — without the model the report is the pre-P8.6 document.
     */
    private static void appendTaxonomy(StringBuilder sb, List<MutationFinding> findings) {
        Set<String> duplicates = Taxonomy.duplicateDeltaSignatures(findings);
        Map<Taxonomy, Integer> classifications = new EnumMap<>(Taxonomy.class);
        for (Taxonomy taxonomy : Taxonomy.values()) {
            classifications.put(taxonomy, 0);
        }
        int suppressed = 0;
        int relocated = 0;
        Map<TypeRole, int[]> byRole = new EnumMap<>(TypeRole.class);
        for (MutationFinding finding : findings) {
            AccessPathDecision decision = finding.getAccessPath();
            if (null == decision) {
                continue;
            }
            if (decision.getPolicy() == ApplicabilityPolicy.SUPPRESS) {
                suppressed++;
            }
            if (decision.getPolicy() == ApplicabilityPolicy.RELOCATE) {
                relocated++;
            }
            int[] counts = byRole.computeIfAbsent(decision.getTypeRole(), key -> new int[3]);
            counts[0]++;
            if (decision.getPolicy() == ApplicabilityPolicy.SUPPRESS) {
                counts[1]++;
            }
            if (decision.getPolicy() == ApplicabilityPolicy.RELOCATE) {
                counts[2]++;
            }
            Taxonomy taxonomy = Taxonomy.classify(finding, duplicates);
            if (null != taxonomy) {
                classifications.merge(taxonomy, 1, Integer::sum);
            }
        }
        sb.append("<section id=\"taxonomy\" data-survived=\"")
                .append(classifications.get(Taxonomy.SURVIVED))
                .append("\" data-unfalsifiable=\"")
                .append(classifications.get(Taxonomy.UNFALSIFIABLE))
                .append("\" data-ineffective=\"")
                .append(classifications.get(Taxonomy.INEFFECTIVE))
                .append("\" data-dead=\"").append(classifications.get(Taxonomy.DEAD))
                .append("\" data-suppressed=\"").append(suppressed)
                .append("\" data-relocated=\"").append(relocated).append("\">\n")
                .append("<h2>Survivor taxonomy</h2>\n")
                .append("<p class=\"muted\">")
                .append(classifications.get(Taxonomy.SURVIVED)).append(" survived · ")
                .append(classifications.get(Taxonomy.UNFALSIFIABLE)).append(" unfalsifiable · ")
                .append(classifications.get(Taxonomy.INEFFECTIVE)).append(" ineffective · ")
                .append(classifications.get(Taxonomy.DEAD)).append(" dead · ")
                .append(suppressed).append(" suppressed · ")
                .append(relocated).append(" relocated</p>\n")
                .append("<h3>By classification</h3>\n<ul>\n");
        for (Taxonomy taxonomy : Taxonomy.values()) {
            sb.append("<li data-classification=\"").append(taxonomy.name())
                    .append("\" data-count=\"").append(classifications.get(taxonomy)).append(QUOTED_GT)
                    .append(taxonomy.name()).append(" — ")
                    .append(escape(taxonomy.reviewerAction())).append("</li>\n");
        }
        sb.append("</ul>\n<h3>By type role</h3>\n<ul>\n");
        for (Map.Entry<TypeRole, int[]> entry : byRole.entrySet()) {
            int[] counts = entry.getValue();
            sb.append("<li data-type-role=\"").append(escape(entry.getKey().label()))
                    .append("\" data-count=\"").append(counts[0])
                    .append("\" data-suppressed=\"").append(counts[1])
                    .append("\" data-relocated=\"").append(counts[2]).append(QUOTED_GT)
                    .append(escape(entry.getKey().label())).append(" — ")
                    .append(counts[0]).append(countNoun(counts[0], "mutant", "mutants"))
                    .append(", ").append(counts[1]).append(" suppressed</li>\n");
        }
        sb.append("</ul>\n</section>\n");
    }

    private static boolean hasAccessPath(List<MutationFinding> findings) {
        for (MutationFinding finding : findings) {
            if (null != finding.getAccessPath()) {
                return true;
            }
        }
        return false;
    }

    /**
     * The P3.5 exclusions section: one row per configured pattern in configured order — a
     * zero-match pattern marked {@code matched nothing}, the stale-glob signal — then one group
     * per matching pattern with a row per excluded mutant, sorted so input order cannot drift
     * output.
     */
    private static void appendExclusions(
            StringBuilder sb, List<String> patterns, List<ExclusionRecord> exclusions) {
        Map<String, List<ExclusionRecord>> byPattern = new LinkedHashMap<>();
        for (ExclusionRecord exclusion : exclusions) {
            byPattern.computeIfAbsent(exclusion.getPattern(), k -> new ArrayList<>())
                    .add(exclusion);
        }
        sb.append("<section id=\"exclusions\" data-excluded=\"").append(exclusions.size())
                .append("\">\n<h2>Exclusions</h2>\n")
                .append("<p class=\"muted\">").append(exclusions.size())
                .append(countNoun(exclusions.size(), "mutant", "mutants"))
                .append(" excluded by glob pattern — out of Bradley's derived totals.</p>\n")
                .append("<h3>By pattern</h3>\n<ul>\n");
        for (String pattern : patterns) {
            List<ExclusionRecord> matched = byPattern.getOrDefault(pattern, List.of());
            sb.append("<li data-pattern=\"").append(escape(pattern))
                    .append("\" data-count=\"").append(matched.size()).append(QUOTED_GT)
                    .append(escape(pattern)).append(" — ");
            if (matched.isEmpty()) {
                sb.append("matched nothing");
            } else {
                sb.append(matched.size())
                        .append(countNoun(matched.size(), "mutant", "mutants"))
                        .append(" excluded");
            }
            sb.append("</li>\n");
        }
        sb.append("</ul>\n");
        if (!exclusions.isEmpty()) {
            sb.append("<h3>Excluded mutants</h3>\n");
            for (String pattern : patterns) {
                List<ExclusionRecord> matched = byPattern.get(pattern);
                if (null == matched || matched.isEmpty()) {
                    continue;
                }
                matched.sort(Comparator.comparing(ReportWriter::exclusionSortKey));
                sb.append("<section class=\"pattern\" data-pattern=\"").append(escape(pattern))
                        .append("\">\n<h4>").append(escape(pattern)).append("</h4>\n<ul>\n");
                for (ExclusionRecord exclusion : matched) {
                    String statusName = exclusion.getStatus().name();
                    sb.append("<li data-status=\"").append(statusName)
                            .append("\"><span class=\"status status-").append(statusName)
                            .append("\"").append('>').append(statusName).append("</span> ")
                            .append("<span class=\"desc\">")
                            .append(escape(exclusion.getAddress()))
                            .append("</span> <span class=\"loc\">")
                            .append(escape(exclusion.getOperatorId()))
                            .append("</span></li>\n");
                }
                sb.append("</ul>\n</section>\n");
            }
        }
        sb.append(SECTION_CLOSE);
    }

    /** A deterministic sort key over an exclusion record's rendered fields. */
    private static String exclusionSortKey(ExclusionRecord exclusion) {
        return String.join("\u0000",
                exclusion.getClassName(), exclusion.getMethodName(),
                exclusion.getOperatorId(), exclusion.getStatus().name(),
                exclusion.getPattern());
    }

    static String countNoun(int count, String singular, String plural) {
        return (1 == count ? " " + singular : " " + plural);
    }

    /**
     * The P8.3 bar window: each mutant key's recorded statuses, oldest first, over the log's runs
     * since the last re-baseline boundary. Best effort — an absent or unreadable log yields an
     * empty map, and the report renders without bars.
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException") // the contract's failure behaviour is the catch
    private static Map<MutantKey, List<String>> historyWindows(@Nullable Path historyPath) {
        if (null == historyPath || !Files.exists(historyPath)) {
            return new LinkedHashMap<>();
        }
        try {
            HistoryStore store = HistoryStore.load(historyPath);
            List<String> configs = new ArrayList<>();
            store.getRuns().forEach(run -> configs.add(run.getConfigHash()));
            int start = windowStart(configs);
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
            return new LinkedHashMap<>();
        }
    }

    /**
     * The window's first run index: the run AFTER the last re-baseline. A config change resets
     * the state, so neither the P8.3 bar nor the R5 Deltas window ever crosses one (P8.3#I1/O4).
     */
    static int windowStart(List<String> configHashes) {
        int start = 0;
        for (int i = 1; i < configHashes.size(); i++) {
            if (!configHashes.get(i - 1).equals(configHashes.get(i))) {
                start = i;
            }
        }
        return start;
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
        sb.append("<li class=\"ack\" data-status=\"").append(status).append(QUOTED_GT)
                .append("<span class=\"status status-").append(status).append(QUOTED_GT)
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
    static String sortKey(MutationFinding finding) {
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

    static String escape(String raw) {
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
