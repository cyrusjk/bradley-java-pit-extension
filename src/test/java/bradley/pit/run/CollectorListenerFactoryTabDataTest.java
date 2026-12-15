/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.pit.collect.ResultCollector;
import bradley.pit.identity.MutantKey;
import bradley.pit.report.ClassCoverage;
import bradley.pit.report.ReportConfig;
import bradley.pit.report.TabData;
import java.io.Reader;
import java.io.StringReader;
import java.net.URL;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.classinfo.ClassName;
import org.pitest.coverage.ClassLine;
import org.pitest.coverage.ClassLines;
import org.pitest.coverage.ReportCoverage;
import org.pitest.mutationtest.ListenerArguments;
import org.pitest.mutationtest.SourceLocator;
import org.pitest.mutationtest.config.ReportOptions;

/**
 * The R5 tab-input wiring and P3.5 glob flattening: the coverage tree takes its class lines from
 * the run's coverage, its source lines from the run's locator under the outermost-class file name,
 * and keeps the series path in the series slot; comma-separated exclusion patterns arrive trimmed.
 */
class CollectorListenerFactoryTabDataTest {

    /** The source locator stub: records the file name it was asked for and yields two lines. */
    private static final class RecordingLocator implements SourceLocator {
        private String fileName;

        @Override
        public Optional<Reader> locate(Collection<String> sourceDirs, String name) {
            this.fileName = name;
            return Optional.of(new StringReader("first line\nsecond line\n"));
        }
    }

    private static ListenerArguments args(Path dir, SourceLocator locator) throws Exception {
        URL testClassesUrl = CollectorListenerFactoryTabDataTest.class
                .getProtectionDomain().getCodeSource().getLocation();
        Path testClassesDir = Path.of(testClassesUrl.toURI());
        Path mainClassesDir = testClassesDir.getParent().resolve("main");
        ReportOptions options = new ReportOptions();
        options.setClassPathElements(List.of(mainClassesDir.toString(), testClassesDir.toString()));
        options.setReportDir(dir.resolve("report").toString());
        options.setSourceDirs(List.of(Path.of("src/main/java")));
        options.setMutators(List.of("bradley.SCREENING_ZERO"));
        options.setFeatures(List.of("+bradley"));
        options.setTargetClasses(List.of("bradley.pit.report.LogScan$Run"));
        ReportCoverage coverage = new ReportCoverage() {
            @Override
            public ClassLines getCodeLinesForClass(ClassName name) {
                return new ClassLines(name, Set.of(1, 2, 3));
            }

            @Override
            public Set<ClassLine> getCoveredLines(ClassName name) {
                return Set.of(new ClassLine(name, 1));
            }

            @Override
            public Collection<ClassLines> getClassesForFile(String file, String pkg) {
                return List.of();
            }
        };
        return new ListenerArguments(null, coverage, locator, null, 0L, false, options,
                List.of());
    }

    @Test
    void buildTabDataPinsCoverageSourceLinesAndSeriesPath(@TempDir Path dir) throws Exception {
        // spec: R5 — buildTabData keeps coverage, source lines and the series path in their own slots
        RecordingLocator locator = new RecordingLocator();
        ResultCollector collector = new ResultCollector(
                details -> MutantKey.of("h", "OP", "d"));
        TabData tabs = CollectorListenerFactory.buildTabData(
                args(dir, locator), collector, "coverage-series.jsonl", null, "cfg-hash");

        ClassCoverage run = tabs.getCoverage().stream()
                .filter(c -> c.getClassName().equals("bradley.pit.report.LogScan$Run"))
                .findFirst().orElseThrow();
        assertEquals(List.of("first line", "second line"), run.getSourceLines());
        assertEquals(3, run.getCodeCount());
        assertEquals(1, run.getCoveredCount());
        assertEquals("LogScan.java", locator.fileName,
                "a nested class is located by its outermost class's file name");
        assertEquals("coverage-series.jsonl", tabs.getCoverageSeriesPath());
        assertNull(tabs.getCurrentDelta());
    }

    @Test
    void buildTabDataWithoutALocatorLeavesSourceLinesAbsent(@TempDir Path dir) throws Exception {
        // spec: R5 — no locator leaves source lines absent (null), never empty
        ResultCollector collector = new ResultCollector(
                details -> MutantKey.of("h", "OP", "d"));
        TabData tabs = CollectorListenerFactory.buildTabData(
                args(dir, null), collector, null, null, "cfg-hash");

        ClassCoverage run = tabs.getCoverage().stream()
                .filter(c -> c.getClassName().equals("bradley.pit.report.LogScan$Run"))
                .findFirst().orElseThrow();
        assertNull(run.getSourceLines(), "no locator means the source is not located, not empty");
        assertNull(tabs.getCoverageSeriesPath());
    }

    @Test
    void resolveExclusionsTrimsEachCommaSeparatedPattern() {
        // spec: P3.5 — comma-separated exclusion globs flatten with each entry trimmed
        var resolved = CollectorListenerFactory.resolveExclusions(
                List.of(" com.a.* , com.b.* "), ReportConfig.defaults());
        assertEquals(List.of("com.a.*", "com.b.*"), resolved.exclusions().patterns());
        assertTrue(resolved.exclusions().match("com.a.Foo", "m").startsWith("com.a.*"));
        assertNotNull(resolved.exclusions().match("com.b.Bar", "m"));
        assertNull(resolved.exclusions().match("com.c.Baz", "m"));
    }
}
