/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.DeltaLog;
import bradley.pit.history.HistoryStore;
import bradley.pit.history.IntroducedMutant;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RunHeader;
import bradley.pit.history.Transition;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Blind acceptance tests for contract P8.3 (the survivable history bars), derived from
 * {@code docs/history/contracts/P8.3.md} only. The bars are rendered by {@link ReportWriter}, which
 * currently exposes just {@code write(List)}; P8.3 adds history.
 *
 * <p><b>API shape pinned here (S5 must implement, or re-point these tests):</b>
 * {@code static String ReportWriter.write(List<MutationFinding> findings, @Nullable Path
 * historyPath)}. The writer loads the delta log via {@link HistoryStore#load} itself, so the
 * failure behaviour ("the log cannot be read → no cells, no failure") is testable against the
 * writer. Semantics pinned by these tests:
 *
 * <ul>
 *   <li>{@code historyPath} null or a file that does not exist → no bar cells at all; the report
 *       is otherwise byte-identical to {@code write(findings)} (P8.3#O3).
 *   <li>Otherwise, for every acknowledged line item whose {@link MutantKey} has recorded history:
 *       one {@code <span>} per cell inside the {@code <li>}, carrying {@code title="run N:
 *       STATUS"} (N = 1-based run index within the bar's window, STATUS = the recorded status
 *       name), in log order oldest first, plus one final cell for the current run derived from
 *       the finding itself (P8.3 log read-point ruling).
 *   <li>Cell colour comes from CSS keyed on the status: {@code status-KILLED} green,
 *       {@code status-SURVIVED} red, everything else gray (P8.3 mark-up ruling, I2).
 *   <li>The bar never crosses a rebaseline (configHash change) boundary and never aggregates
 *       over a coarse (class, method, operator) key (P8.3#I1 / O4).
 * </ul>
 */
class ReportHistoryBarTest {

    @TempDir Path tempDir;

    private static final String OP = "bradley.NEGATE_CONDITIONALS";

    /** One cell's title attribute content, in document order: e.g. {@code 1: KILLED}. */
    private static final Pattern CELL = Pattern.compile("title=\"run (\\d+): ([A-Z_]+|no-data)\"");

    private static MutantKey key(String deltaSignature) {
        return MutantKey.of("hash-" + deltaSignature, OP, deltaSignature);
    }

    private static MutantRef ref(String deltaSignature) {
        return MutantRef.of(
                key(deltaSignature),
                MutantAddress.of("com.example.Payments", "run", "()V", 42, OP, 0));
    }

    private static RunHeader header(String runId, String configHash) {
        return RunHeader.of(runId, "c-" + runId, null, configHash, 1, "pitest", 0, "2026-12-14T00:00:00Z");
    }

    private static IntroducedMutant introduced(String deltaSignature, MutantStatus status) {
        return IntroducedMutant.of(ref(deltaSignature), MutantResult.of(status, null));
    }

    private static Transition transition(MutantStatus from, MutantStatus to, String deltaSignature) {
        return Transition.of(from, to, ref(deltaSignature), null, StakeLevel.NORMAL, false);
    }

    private static MutationFinding finding(
            MutantStatus status, String description, int line, String deltaSignature) {
        return MutationFinding.of(
                key(deltaSignature),
                "src/main/java/Payments.java",
                line,
                status,
                description,
                Stake.normal(),
                Set.of(),
                new SurvivableAcknowledgement("PaymentsTest", "", Set.of()));
    }

    private Path writeLog(String name, String... lines) {
        Path log = tempDir.resolve(name);
        try {
            Files.write(log, List.of(lines));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return log;
    }

    /** The {@code <li>} block of the acknowledged section whose body contains {@code marker}. */
    private static String liContaining(String html, String marker) {
        Matcher li = Pattern.compile("<li class=\"ack\".*?</li>", Pattern.DOTALL).matcher(html);
        while (li.find()) {
            if (li.group().contains(marker)) {
                return li.group();
            }
        }
        throw new AssertionError("no acknowledged <li> contains: " + marker);
    }

    /** The status names of every bar cell inside {@code li}, in document order. */
    private static List<String> cellStatuses(String li) {
        List<String> statuses = new ArrayList<>();
        Matcher m = CELL.matcher(li);
        while (m.find()) {
            statuses.add(m.group(2));
        }
        return statuses;
    }

    /** The full {@code <span>} tag carrying the given cell title, for colour-class assertions. */
    private static String spanWithTag(String li, String title) {
        Matcher m = Pattern.compile("<span[^>]*title=\"" + Pattern.quote(title) + "\"[^>]*>").matcher(li);
        assertTrue(m.find(), "no cell span with title=\"" + title + "\" in:\n" + li);
        return m.group();
    }

    @Test
    void o1BarCellOrderFollowsLogOrderKilledThenSurvived() {
        // spec: P8.3#O1 — the bar's cell order follows the delta-log order, so the history reads
        // forwards: run 1 KILLED (green), then run 2 SURVIVED (red), then the current cell.
        Path log = tempDir.resolve("o1.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.KILLED)));
        DeltaLog.append(log, header("run-2", "cfg"),
                List.of(transition(MutantStatus.KILLED, MutantStatus.SURVIVED, "d1")), List.of());

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "order mutation", 42, "d1")), log);

        String barLi = liContaining(html, "order mutation");
        assertEquals(List.of("KILLED", "SURVIVED", "KILLED"), cellStatuses(barLi),
                "cells appear in log order, oldest first, current cell last");
        assertTrue(Pattern.compile(
                        "<span class=\"bar\">(?:<span[^>]*></span>)+</span>", Pattern.DOTALL)
                        .matcher(barLi).find(),
                "the bar cells sit inside an opening and closing bar span");
        assertTrue(spanWithTag(liContaining(html, "order mutation"), "run 1: KILLED").contains("status-KILLED"),
                "a KILLED cell is green-keyed");
        assertTrue(spanWithTag(liContaining(html, "order mutation"), "run 2: SURVIVED").contains("status-SURVIVED"),
                "a SURVIVED cell is red-keyed");
    }

    @Test
    void o1BarCellOrderFollowsLogOrderSurvivedThenKilled() {
        // spec: P8.3#O1 — the reverse pair: two runs with opposite verdicts, asserted in the
        // opposite direction, so an order-independent test cannot pass.
        Path log = tempDir.resolve("o1r.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.SURVIVED)));
        DeltaLog.append(log, header("run-2", "cfg"),
                List.of(transition(MutantStatus.SURVIVED, MutantStatus.KILLED, "d1")), List.of());

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.SURVIVED, "reverse order mutation", 42, "d1")), log);

        assertEquals(List.of("SURVIVED", "KILLED", "SURVIVED"),
                cellStatuses(liContaining(html, "reverse order mutation")),
                "the bar order matches the log order in both directions");
    }

    @Test
    void o2PriorRunTimedOutCellIsGrayWhileSurvivorCellIsRed() {
        // spec: P8.3#O2 — TIMED_OUT is ambiguous, not a verdict: its cell is gray, never
        // status-SURVIVED (red) or status-KILLED (green); an in-scope survivor next to it is red.
        Path log = tempDir.resolve("o2.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("timeout", MutantStatus.TIMED_OUT),
                        introduced("survivor", MutantStatus.SURVIVED)));

        String html = ReportWriter.write(
                List.of(
                        finding(MutantStatus.KILLED, "timed out before", 42, "timeout"),
                        finding(MutantStatus.KILLED, "survived before", 43, "survivor")),
                log);

        String timeoutLi = liContaining(html, "timed out before");
        String survivorLi = liContaining(html, "survived before");
        String timeoutSpan = spanWithTag(timeoutLi, "run 1: TIMED_OUT");
        assertFalse(timeoutSpan.contains("status-SURVIVED"), "TIMED_OUT is not a red survivor");
        assertFalse(timeoutSpan.contains("status-KILLED"), "TIMED_OUT is not a green kill");
        assertTrue(spanWithTag(survivorLi, "run 1: SURVIVED").contains("status-SURVIVED"),
                "the survivor's cell is red");
    }

    @Test
    void o2CurrentRunTimedOutCellIsGray() {
        // spec: P8.3#O2 — a TIMED_OUT in the current run: the final cell (derived from the
        // finding) is gray, not a verdict.
        Path log = tempDir.resolve("o2cur.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.KILLED)));

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.TIMED_OUT, "current timeout", 42, "d1")), log);

        String li = liContaining(html, "current timeout");
        String span = spanWithTag(li, "run 2: TIMED_OUT");
        assertFalse(span.contains("status-SURVIVED"), "the current TIMED_OUT cell is not red");
        assertFalse(span.contains("status-KILLED"), "the current TIMED_OUT cell is not green");
    }

    @Test
    void o3AbsentHistoryRendersNoBarsAndLeavesTheReportUnchanged() {
        // spec: P8.3#O3 — no delta log: no bar cells are invented; the section and totals are
        // exactly the P8.1 report.
        List<MutationFinding> findings = List.of(
                finding(MutantStatus.KILLED, "no history kill", 42, "d1"),
                finding(MutantStatus.SURVIVED, "no history survivor", 43, "d2"));

        String withoutHistory = ReportWriter.write(findings);
        assertEquals(withoutHistory, ReportWriter.write(findings, null),
                "a null history path is the no-bar report");
        String missingFile = ReportWriter.write(findings, tempDir.resolve("does-not-exist.jsonl"));
        assertEquals(withoutHistory, missingFile,
                "an absent delta log renders the same report, not an all-gray bar row");
        assertFalse(missingFile.contains("title=\"run "), "no bar cells at all");
    }

    @Test
    void o4BarWindowStartsAtTheRebaselineExcludingPreRebaselineCells() {
        // spec: P8.3#O4, P8.3#I1 — a configHash change between run 1 and run 2 resets the
        // window: run 1's KILLED is pre-rebaseline and must not appear. Only runs 2-3 cells
        // (SURVIVED, KILLED) plus the current cell (KILLED) render.
        Path log = tempDir.resolve("o4.jsonl");
        DeltaLog.append(log, header("run-1", "config-A"), List.of(),
                List.of(introduced("d1", MutantStatus.KILLED)));
        DeltaLog.append(log, header("run-2", "config-B"), List.of(),
                List.of(introduced("d1", MutantStatus.SURVIVED)));
        DeltaLog.append(log, header("run-3", "config-B"),
                List.of(transition(MutantStatus.SURVIVED, MutantStatus.KILLED, "d1")), List.of());

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "rebaseline mutation", 42, "d1")), log);

        assertEquals(List.of("SURVIVED", "KILLED", "KILLED"),
                cellStatuses(liContaining(html, "rebaseline mutation")),
                "the bar crosses no rebaseline boundary; pre-rebaseline history is not rendered");
    }

    @Test
    void i1BarsNeverAggregateOverACoarseKey() {
        // spec: P8.3#I1 — two mutants of the same class, method and operator, differing only in
        // delta signature, get independent bars: each shows only its own key's history.
        Path log = tempDir.resolve("i1.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.KILLED),
                        introduced("d2", MutantStatus.SURVIVED)));

        String html = ReportWriter.write(
                List.of(
                        finding(MutantStatus.KILLED, "alpha mutation", 42, "d1"),
                        finding(MutantStatus.SURVIVED, "beta mutation", 42, "d2")),
                log);

        assertEquals(List.of("KILLED", "KILLED"), cellStatuses(liContaining(html, "alpha mutation")),
                "the first bar shows only its own key's history");
        assertEquals(List.of("SURVIVED", "SURVIVED"), cellStatuses(liContaining(html, "beta mutation")),
                "the second bar shows only its own key's history — no coarse aggregation");
    }

    @Test
    void corruptLogRendersTheReportWithoutBarsAndWithoutFailure() {
        // spec: P8.3 failure behaviour — the bars are best effort: a log that cannot be read
        // must not fail an otherwise-good report; it renders without bars.
        Path corrupt = writeLog("corrupt.jsonl", "this is not json", "{{{broken");
        List<MutationFinding> findings = List.of(finding(MutantStatus.KILLED, "corrupt log kill", 42, "d1"));

        String html = assertDoesNotThrow(() -> ReportWriter.write(findings, corrupt));

        assertFalse(html.contains("title=\"run "), "a corrupt log invents no bar cells");
        assertTrue(html.contains("id=\"survivable\""), "the report still renders its section");
        assertTrue(html.contains("corrupt log kill"));
    }

    @Test
    void theCurrentRunsCellComesFromTheFindingNotTheLog() {
        // spec: P8.3 log read-point ruling — the log's last entry is a PRIOR run (SURVIVED);
        // the bar ends with the finding's own verdict (KILLED), one cell per recorded run plus
        // exactly one final cell.
        Path log = tempDir.resolve("current.jsonl");
        DeltaLog.append(log, header("run-1", "cfg"), List.of(),
                List.of(introduced("d1", MutantStatus.SURVIVED)));

        String html = ReportWriter.write(
                List.of(finding(MutantStatus.KILLED, "current verdict mutation", 42, "d1")), log);

        List<String> cells = cellStatuses(liContaining(html, "current verdict mutation"));
        assertEquals(List.of("SURVIVED", "KILLED"), cells,
                "prior-run cell from the log, then the current run's cell from the finding");
    }
}