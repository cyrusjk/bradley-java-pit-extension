/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * The TOML configuration surface (contract P8.2): the report's section switches and output
 * selection, the explain switches of contract P3.2, the state and gating settings of contract
 * P3.3 (the {@code history}, {@code metrics}, {@code coverage} and {@code domain} tables), the glob exclusions
 * of contract P3.5 (the {@code exclusions} table), the artifact filenames and overlay of
 * contract P8.5, and the Trends thresholds of contract R5 (the {@code trends} table). Absent keys
 * take the shipped defaults (a key-with-defaults model). A malformed file, unknown key or table,
 * duplicate key, wrong value type, negative integer or unusable path fails loudly with an
 * {@link IllegalArgumentException} naming the offending key or line. {@link #explicitKeys()} names
 * the keys a parsed file set, so an origin can tell a config key from a shipped default.
 */
@Slf4j
public final class ReportConfig {

    private static final Set<String> TABLES =
            Set.of("report", "report.sections", "report.output", "report.explain",
                    "history", "metrics", "coverage", "domain", "exclusions", "trends");
    private static final String SECTIONS = "report.sections.";
    private static final String OUTPUT = "report.output.";
    private static final String EXPLAIN = "report.explain.";
    private static final String TOTALS = SECTIONS + "totals";
    private static final String SURVIVABLE = SECTIONS + "survivable";
    private static final String HISTORY_BARS = SECTIONS + "history_bars";
    private static final String OUTPUT_PATH = OUTPUT + "path";
    private static final String OUTPUT_SARIF = OUTPUT + "sarif";
    private static final String OUTPUT_REPORT_FILE = OUTPUT + "report_file";
    private static final String OUTPUT_BASELINE_FILE = OUTPUT + "baseline_file";
    private static final String OUTPUT_FINDINGS_FILE = OUTPUT + "findings_file";
    private static final String OUTPUT_SARIF_FILE = OUTPUT + "sarif_file";
    private static final String EXPLAIN_CONSOLE = EXPLAIN + "console";
    private static final String EXPLAIN_PATH = EXPLAIN + "path";
    private static final String EXPLAIN_DISABLED = EXPLAIN + "disabled";
    private static final String CONFIG_LINE = "config line ";
    private static final String HISTORY_PATH = "history.path";
    private static final String METRICS_PATH = "metrics.path";
    private static final String METRICS_RETENTION = "metrics.retention";
    private static final String COVERAGE_PATH = "coverage.path";
    private static final String COVERAGE_RETENTION = "coverage.retention";
    private static final String DOMAIN_FAIL_THRESHOLD = "domain.fail_threshold";
    private static final String EXCLUSIONS_GLOBS = "exclusions.globs";
    private static final String TRENDS_SCORE_TARGET = "trends.score_target";
    private static final String TRENDS_COVERAGE_TARGET = "trends.coverage_target";
    private static final Set<String> KEYS =
            Set.of(TOTALS, SURVIVABLE, HISTORY_BARS, OUTPUT_PATH, OUTPUT_SARIF,
                    OUTPUT_REPORT_FILE, OUTPUT_BASELINE_FILE, OUTPUT_FINDINGS_FILE,
                    OUTPUT_SARIF_FILE,
                    EXPLAIN_CONSOLE, EXPLAIN_PATH, EXPLAIN_DISABLED,
                    HISTORY_PATH, METRICS_PATH, METRICS_RETENTION, COVERAGE_PATH,
                    COVERAGE_RETENTION, DOMAIN_FAIL_THRESHOLD,
                    EXCLUSIONS_GLOBS, TRENDS_SCORE_TARGET, TRENDS_COVERAGE_TARGET);

    private final boolean totals;
    private final boolean survivable;
    private final boolean historyBars;
    private final boolean sarif;
    private final @Nullable Path outputPath;
    private final boolean explainConsole;
    private final @Nullable Path explainPath;
    private final boolean explainDisabled;
    private final @Nullable String historyPath;
    private final @Nullable String metricsPath;
    private final @Nullable String metricsRetention;
    private final @Nullable String coveragePath;
    private final @Nullable String coverageRetention;
    private final @Nullable String domainFailThreshold;
    private final @Nullable String exclusionGlobs;
    private final @Nullable String scoreTarget;
    private final @Nullable String coverageTarget;
    private final String reportFile;
    private final String baselineFile;
    private final String findingsFile;
    private final String sarifFile;
    private final Set<String> explicit;

    private ReportConfig(
            boolean totals, boolean survivable, boolean historyBars, boolean sarif,
            @Nullable Path outputPath, boolean explainConsole, @Nullable Path explainPath,
            boolean explainDisabled, @Nullable String historyPath, @Nullable String metricsPath,
            @Nullable String metricsRetention, @Nullable String coveragePath,
            @Nullable String coverageRetention, @Nullable String domainFailThreshold,
            @Nullable String exclusionGlobs, @Nullable String scoreTarget,
            @Nullable String coverageTarget,
            String reportFile, String baselineFile, String findingsFile, String sarifFile,
            Set<String> explicit) {
        this.totals = totals;
        this.survivable = survivable;
        this.historyBars = historyBars;
        this.sarif = sarif;
        this.outputPath = outputPath;
        this.explainConsole = explainConsole;
        this.explainPath = explainPath;
        this.explainDisabled = explainDisabled;
        this.historyPath = historyPath;
        this.metricsPath = metricsPath;
        this.metricsRetention = metricsRetention;
        this.coveragePath = coveragePath;
        this.coverageRetention = coverageRetention;
        this.domainFailThreshold = domainFailThreshold;
        this.exclusionGlobs = exclusionGlobs;
        this.scoreTarget = scoreTarget;
        this.coverageTarget = coverageTarget;
        this.reportFile = reportFile;
        this.baselineFile = baselineFile;
        this.findingsFile = findingsFile;
        this.sarifFile = sarifFile;
        this.explicit = Set.copyOf(explicit);
    }

    /**
     * The shipped defaults: every switch on, output under the run's reportDir, trace off.
     *
     * @return the default configuration
     */
    public static ReportConfig defaults() {
        return new ReportConfig(
                true, true, true, true, null, true, null, false,
                null, null, null, null, null, null, null, null, null,
                "bradley-report.html", "baseline.jsonl", "findings.jsonl", "bradley.sarif",
                Set.of());
    }

    /**
     * Parses and validates a TOML config file (contract P8.2).
     *
     * @param file the TOML file to read
     * @return the parsed configuration
     * @throws IllegalArgumentException when the file cannot be read or is malformed
     */
    public static ReportConfig load(Path file) {
        try {
            ReportConfig config = parse(Files.readString(file, StandardCharsets.UTF_8));
            log.debug("Loaded report config: {}", file);
            log.debug("Config validation: passed, explicit keys {}", config.explicitKeys());
            return config;
        } catch (IOException e) {
            throw new IllegalArgumentException("cannot read Bradley config " + file, e);
        }
    }

    /**
     * Parses and validates TOML config text; the file-loading entry point is {@link #load}.
     *
     * @param text the TOML document
     * @return the parsed configuration
     * @throws IllegalArgumentException when the document is malformed or names an unknown key
     */
    public static ReportConfig parse(String text) {
        boolean totals = true;
        boolean survivable = true;
        boolean historyBars = true;
        boolean sarif = true;
        Path outputPath = null;
        boolean explainConsole = true;
        Path explainPath = null;
        boolean explainDisabled = false;
        String historyPath = null;
        String metricsPath = null;
        String metricsRetention = null;
        String coveragePath = null;
        String coverageRetention = null;
        String domainFailThreshold = null;
        String exclusionGlobs = null;
        String scoreTarget = null;
        String coverageTarget = null;
        String reportFile = "bradley-report.html";
        String baselineFile = "baseline.jsonl";
        String findingsFile = "findings.jsonl";
        String sarifFile = "bradley.sarif";
        Set<String> seen = new HashSet<>();
        String table = "";
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            int lineNo = i + 1;
            String line = stripComment(lines[i]).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[")) {
                table = parseTable(line, lineNo);
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                throw invalid(lineNo, "expected 'key = value'");
            }
            String key = line.substring(0, eq).trim();
            String fullKey = table.isEmpty() ? key : table + "." + key;
            if (!KEYS.contains(fullKey)) {
                throw invalid(lineNo, "unknown config key '" + fullKey + "'");
            }
            if (!seen.add(fullKey)) {
                throw invalid(lineNo, "duplicate config key '" + fullKey + "'");
            }
            String rawValue = line.substring(eq + 1).trim();
            if (rawValue.isEmpty()) {
                throw invalid(lineNo, "missing value for '" + fullKey + "'");
            }
            if (TOTALS.equals(fullKey)) {
                totals = boolValue(rawValue, fullKey, lineNo);
            } else if (SURVIVABLE.equals(fullKey)) {
                survivable = boolValue(rawValue, fullKey, lineNo);
            } else if (HISTORY_BARS.equals(fullKey)) {
                historyBars = boolValue(rawValue, fullKey, lineNo);
            } else if (OUTPUT_SARIF.equals(fullKey)) {
                sarif = boolValue(rawValue, fullKey, lineNo);
            } else if (OUTPUT_REPORT_FILE.equals(fullKey)) {
                reportFile = fileNameValue(rawValue, fullKey, lineNo);
            } else if (OUTPUT_BASELINE_FILE.equals(fullKey)) {
                baselineFile = fileNameValue(rawValue, fullKey, lineNo);
            } else if (OUTPUT_FINDINGS_FILE.equals(fullKey)) {
                findingsFile = fileNameValue(rawValue, fullKey, lineNo);
            } else if (OUTPUT_SARIF_FILE.equals(fullKey)) {
                sarifFile = fileNameValue(rawValue, fullKey, lineNo);
            } else if (EXPLAIN_CONSOLE.equals(fullKey)) {
                explainConsole = boolValue(rawValue, fullKey, lineNo);
            } else if (EXPLAIN_DISABLED.equals(fullKey)) {
                explainDisabled = boolValue(rawValue, fullKey, lineNo);
            } else if (EXPLAIN_PATH.equals(fullKey)) {
                explainPath = pathValue(rawValue, fullKey, lineNo);
            } else if (HISTORY_PATH.equals(fullKey)) {
                historyPath = pathStringValue(rawValue, fullKey, lineNo);
            } else if (METRICS_PATH.equals(fullKey)) {
                metricsPath = pathStringValue(rawValue, fullKey, lineNo);
            } else if (METRICS_RETENTION.equals(fullKey)) {
                metricsRetention = textValue(rawValue, fullKey, lineNo);
            } else if (COVERAGE_PATH.equals(fullKey)) {
                coveragePath = pathStringValue(rawValue, fullKey, lineNo);
            } else if (COVERAGE_RETENTION.equals(fullKey)) {
                coverageRetention = textValue(rawValue, fullKey, lineNo);
            } else if (DOMAIN_FAIL_THRESHOLD.equals(fullKey)) {
                domainFailThreshold = textValue(rawValue, fullKey, lineNo);
            } else if (EXCLUSIONS_GLOBS.equals(fullKey)) {
                exclusionGlobs = textValue(rawValue, fullKey, lineNo);
            } else if (TRENDS_SCORE_TARGET.equals(fullKey)) {
                scoreTarget = textValue(rawValue, fullKey, lineNo);
            } else if (TRENDS_COVERAGE_TARGET.equals(fullKey)) {
                coverageTarget = textValue(rawValue, fullKey, lineNo);
            } else {
                outputPath = pathValue(rawValue, fullKey, lineNo);
            }
        }
        return new ReportConfig(totals, survivable, historyBars, sarif, outputPath,
                explainConsole, explainPath, explainDisabled, historyPath, metricsPath,
                metricsRetention, coveragePath,
                coverageRetention, domainFailThreshold, exclusionGlobs, scoreTarget,
                coverageTarget,
                reportFile, baselineFile, findingsFile, sarifFile, seen);
    }

    private static String parseTable(String line, int lineNo) {
        if (!line.endsWith("]")) {
            throw invalid(lineNo, "malformed table header");
        }
        String table = line.substring(1, line.length() - 1).trim();
        if (!TABLES.contains(table)) {
            throw invalid(lineNo, "unknown config table '" + table + "'");
        }
        return table;
    }

    private static boolean boolValue(String raw, String key, int lineNo) {
        if ("true".equals(raw)) {
            return true;
        }
        if ("false".equals(raw)) {
            return false;
        }
        if (raw.matches("-\\d+")) {
            throw invalid(lineNo, "negative integer is not valid grammar for '" + key + "'");
        }
        throw invalid(lineNo, "expected boolean for '" + key + "', got: " + raw);
    }

    private static Path pathValue(String raw, String key, int lineNo) {
        String value = stringValue(raw, key, lineNo);
        if (value.trim().isEmpty()) {
            throw invalid(lineNo, "'" + key + "' must not be blank");
        }
        try {
            return Path.of(value);
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(
                    CONFIG_LINE + lineNo + ": unusable path for '" + key + "': " + value, e);
        }
    }

    /** A non-blank usable file name with no directory component (contract P8.5). */
    private static String fileNameValue(String raw, String key, int lineNo) {
        String value = stringValue(raw, key, lineNo);
        if (value.isBlank()) {
            throw invalid(lineNo, "'" + key + "' must not be blank");
        }
        if (".".equals(value) || "..".equals(value)) {
            throw invalid(lineNo, "'" + key + "' must be a file name, got: " + value);
        }
        try {
            Path path = Path.of(value);
            if (path.getNameCount() != 1 || !path.toString().equals(value)) {
                throw invalid(lineNo,
                        "'" + key + "' must be a file name with no directory, got: " + value);
            }
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(
                    CONFIG_LINE + lineNo + ": unusable file name for '" + key + "': " + value, e);
        }
        return value;
    }

    /** A non-blank quoted string value (contract P3.3): the spec-carrying settings. */
    private static String textValue(String raw, String key, int lineNo) {
        String value = stringValue(raw, key, lineNo);
        if (value.trim().isEmpty()) {
            throw invalid(lineNo, "'" + key + "' must not be blank");
        }
        return value;
    }

    /** A non-blank value that must also be a usable path (contract P3.3), kept as the string. */
    private static String pathStringValue(String raw, String key, int lineNo) {
        String value = textValue(raw, key, lineNo);
        try {
            return Path.of(value).toString();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(
                    CONFIG_LINE + lineNo + ": unusable path for '" + key + "': " + value, e);
        }
    }

    private static String stringValue(String raw, String key, int lineNo) {
        if (raw.matches("-\\d+")) {
            throw invalid(lineNo, "negative integer is not valid grammar for '" + key + "'");
        }
        if (raw.length() < 2) {
            throw invalid(lineNo, "expected quoted string for '" + key + "'");
        }
        char quote = raw.charAt(0);
        if ('"' != quote && '\'' != quote) {
            throw invalid(lineNo, "expected quoted string for '" + key + "', got: " + raw);
        }
        if (raw.charAt(raw.length() - 1) != quote) {
            throw invalid(lineNo, "unterminated string for '" + key + "'");
        }
        String body = raw.substring(1, raw.length() - 1);
        return '"' == quote ? unescape(body, key, lineNo) : body;
    }

    private static String unescape(String body, String key, int lineNo) {
        StringBuilder out = new StringBuilder(body.length());
        int i = 0;
        while (i < body.length()) {
            char c = body.charAt(i);
            i++;
            if ('"' == c) {
                throw invalid(lineNo, "unescaped quote in string for '" + key + "'");
            }
            if ('\\' != c) {
                out.append(c);
                continue;
            }
            if (i >= body.length()) {
                throw invalid(lineNo, "trailing escape in string for '" + key + "'");
            }
            char escaped = body.charAt(i);
            i++;
            switch (escaped) {
                case '\\': out.append('\\'); break;
                case '"': out.append('"'); break;
                case 'n': out.append('\n'); break;
                case 't': out.append('\t'); break;
                default:
                    throw invalid(lineNo, "unsupported escape in string for '" + key + "'");
            }
        }
        return out.toString();
    }

    private static String stripComment(String line) {
        char quote = 0;
        int i = 0;
        while (i < line.length()) {
            char c = line.charAt(i);
            i++;
            if (0 != quote) {
                if ('"' == quote && '\\' == c) {
                    i++;
                } else if (c == quote) {
                    quote = 0;
                }
            } else if ('"' == c || '\'' == c) {
                quote = c;
            } else if ('#' == c) {
                return line.substring(0, i - 1);
            }
        }
        return line;
    }

    private static IllegalArgumentException invalid(int lineNo, String message) {
        return new IllegalArgumentException(CONFIG_LINE + lineNo + ": " + message);
    }

    /**
     * The report totals section switch; default true.
     *
     * @return whether the totals section is rendered
     */
    public boolean totals() {
        return totals;
    }

    /**
     * The survivable section switch; default true.
     *
     * @return whether the survivable section is rendered
     */
    public boolean survivable() {
        return survivable;
    }

    /**
     * The P8.3 history-bars switch; default true.
     *
     * @return whether history bars are rendered
     */
    public boolean historyBars() {
        return historyBars;
    }

    /**
     * The SARIF output switch; default true.
     *
     * @return whether SARIF is written
     */
    public boolean sarif() {
        return sarif;
    }

    /**
     * The explain console-logging switch (contract P3.2); default true.
     *
     * @return whether the console policy block is enabled
     */
    public boolean explainConsole() {
        return explainConsole;
    }

    /**
     * The configured trace file path (contract P3.2), or {@code null} when the key is absent.
     *
     * @return the trace path, or {@code null}
     */
    public @Nullable Path explainPath() {
        return explainPath;
    }

    /**
     * The explain trace disable key (contract P3.2); default false.
     *
     * @return whether trace writing is disabled
     */
    public boolean explainDisabled() {
        return explainDisabled;
    }

    /**
     * The configured delta-log path (contract P3.3), or {@code null} when the key is absent.
     *
     * @return the delta-log path, or {@code null}
     */
    public @Nullable String historyPath() {
        return historyPath;
    }

    /**
     * The configured mutation-series path (contract P6.6), or {@code null} when absent.
     *
     * @return the mutation-series path, or {@code null}
     */
    public @Nullable String metricsPath() {
        return metricsPath;
    }

    /**
     * The configured mutation-series retention (contract P6.6), or {@code null} when absent.
     *
     * @return the retention policy, or {@code null}
     */
    public @Nullable String metricsRetention() {
        return metricsRetention;
    }

    /**
     * The configured coverage-series path (contract P3.3), or {@code null} when absent.
     *
     * @return the coverage-series path, or {@code null}
     */
    public @Nullable String coveragePath() {
        return coveragePath;
    }

    /**
     * The configured coverage retention (contract P3.3), or {@code null} when absent.
     *
     * @return the retention policy, or {@code null}
     */
    public @Nullable String coverageRetention() {
        return coverageRetention;
    }

    /**
     * The configured domain fail threshold (contract P3.3), or {@code null} when absent.
     *
     * @return the domain fail threshold, or {@code null}
     */
    public @Nullable String domainFailThreshold() {
        return domainFailThreshold;
    }

    /**
     * The configured exclusion globs (contract P3.5) — the raw comma-separated spec — or
     * {@code null} when the key is absent. The pattern grammar is enforced where the patterns are
     * consumed, as with the other spec-carrying keys.
     *
     * @return the raw exclusion glob spec, or {@code null}
     */
    public @Nullable String exclusionGlobs() {
        return exclusionGlobs;
    }

    /**
     * The configured Trends score target (contract R5) — the raw spec string — or {@code null}
     * when the key is absent. The number grammar is enforced where the target is consumed, as
     * with the other spec-carrying keys.
     *
     * @return the raw score target, or {@code null}
     */
    public @Nullable String scoreTarget() {
        return scoreTarget;
    }

    /**
     * The configured Trends coverage target (contract R5), or {@code null} when absent.
     *
     * @return the raw coverage target, or {@code null}
     */
    public @Nullable String coverageTarget() {
        return coverageTarget;
    }

    /**
     * The configured HTML report file name (contract P8.5); default {@code bradley-report.html}.
     *
     * @return the report file name
     */
    public String reportFile() {
        return reportFile;
    }

    /**
     * The configured baseline file name (contract P8.5); default {@code baseline.jsonl}.
     *
     * @return the baseline file name
     */
    public String baselineFile() {
        return baselineFile;
    }

    /**
     * The configured findings file name (contract P8.5); default {@code findings.jsonl}.
     *
     * @return the findings file name
     */
    public String findingsFile() {
        return findingsFile;
    }

    /**
     * The configured SARIF file name (contract P8.5); default {@code bradley.sarif}.
     *
     * @return the SARIF file name
     */
    public String sarifFile() {
        return sarifFile;
    }

    /**
     * Overlays {@code overrides} on this config (contract P8.5): every key the override names
     * explicitly wins, every other value stays this config's, and the explicit-key set is the
     * union of both files' keys.
     *
     * @param overrides the overlay config
     * @return the merged config
     */
    public ReportConfig overlay(ReportConfig overrides) {
        Set<String> merged = new HashSet<>(explicit);
        merged.addAll(overrides.explicit);
        return new ReportConfig(
                overrides.explicit.contains(TOTALS) ? overrides.totals : totals,
                overrides.explicit.contains(SURVIVABLE) ? overrides.survivable : survivable,
                overrides.explicit.contains(HISTORY_BARS) ? overrides.historyBars : historyBars,
                overrides.explicit.contains(OUTPUT_SARIF) ? overrides.sarif : sarif,
                overrides.explicit.contains(OUTPUT_PATH) ? overrides.outputPath : outputPath,
                overrides.explicit.contains(EXPLAIN_CONSOLE)
                        ? overrides.explainConsole : explainConsole,
                overrides.explicit.contains(EXPLAIN_PATH) ? overrides.explainPath : explainPath,
                overrides.explicit.contains(EXPLAIN_DISABLED)
                        ? overrides.explainDisabled : explainDisabled,
                overrides.explicit.contains(HISTORY_PATH) ? overrides.historyPath : historyPath,
                overrides.explicit.contains(METRICS_PATH) ? overrides.metricsPath : metricsPath,
                overrides.explicit.contains(METRICS_RETENTION)
                        ? overrides.metricsRetention : metricsRetention,
                overrides.explicit.contains(COVERAGE_PATH)
                        ? overrides.coveragePath : coveragePath,
                overrides.explicit.contains(COVERAGE_RETENTION)
                        ? overrides.coverageRetention : coverageRetention,
                overrides.explicit.contains(DOMAIN_FAIL_THRESHOLD)
                        ? overrides.domainFailThreshold : domainFailThreshold,
                overrides.explicit.contains(EXCLUSIONS_GLOBS)
                        ? overrides.exclusionGlobs : exclusionGlobs,
                overrides.explicit.contains(TRENDS_SCORE_TARGET)
                        ? overrides.scoreTarget : scoreTarget,
                overrides.explicit.contains(TRENDS_COVERAGE_TARGET)
                        ? overrides.coverageTarget : coverageTarget,
                overrides.explicit.contains(OUTPUT_REPORT_FILE)
                        ? overrides.reportFile : reportFile,
                overrides.explicit.contains(OUTPUT_BASELINE_FILE)
                        ? overrides.baselineFile : baselineFile,
                overrides.explicit.contains(OUTPUT_FINDINGS_FILE)
                        ? overrides.findingsFile : findingsFile,
                overrides.explicit.contains(OUTPUT_SARIF_FILE)
                        ? overrides.sarifFile : sarifFile,
                merged);
    }

    /**
     * The keys a parsed file named explicitly; empty for the shipped defaults.
     *
     * @return the explicitly named config keys
     */
    public Set<String> explicitKeys() {
        return explicit;
    }

    /**
     * The configured output directory when {@code report.output.path} is set, otherwise the run's
     * {@code reportDir} ({@code null} when neither is available).
     *
     * @param reportDir the run's report directory, or {@code null}
     * @return the output directory, or {@code null}
     */
    public @Nullable Path outputDir(@Nullable String reportDir) {
        if (null != outputPath) {
            return outputPath;
        }
        return null == reportDir ? null : Path.of(reportDir);
    }
}
