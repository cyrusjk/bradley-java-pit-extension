/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.annotations.StakeLevel;
import bradley.pit.history.DeltaLog;
import bradley.pit.history.IntroducedMutant;
import bradley.pit.history.MutantRef;
import bradley.pit.history.MutantResult;
import bradley.pit.history.MutantStatus;
import bradley.pit.history.RemovedMutant;
import bradley.pit.history.RunDelta;
import bradley.pit.history.RunHeader;
import bradley.pit.history.Transition;
import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import bradley.pit.stake.Stake;
import bradley.pit.survivable.SurvivableAcknowledgement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Byte-pinned rendering contract for the R5 three tabs (Coverage, Deltas, Trends): every tab's
 * full HTML for a rich fixture covering each branch — present and absent inputs, every diagnosis,
 * both chart shapes, threshold lines, every matrix column and the coverage-change table — plus the
 * tab block ReportWriter emits around them. Pinning the whole document is the contract style the
 * 300+ chained-append HTML sites need: dropping any rendered fragment changes a byte and fails.
 */
class TabsRenderContractTest {

    private static final String OP_A = "bradley.NEGATE_CONDITIONALS";
    private static final String OP_B = "bradley.REPLACE_RETURNS";
    private static final String OP_C = "bradley.SCREENING_EMPTY";
    private static final String OP_D = "bradley.SWAP_PARAMS";
    private static final String OP_OLD = "bradley.OLD_OP";

    private static final String COV_EMPTY =
            "<p class=\"muted\" data-classes=\"0\">No coverage data for this run.</p>\n";

    private static final String COV_RICH =
            "<p class=\"muted\" data-classes=\"4\" data-covered=\"6\" data-total=\"10\" data-percent=\"60.0\">4 classes · 6/10 lines covered (60.0%)</p>\n"
            + "<details class=\"pkg\" data-package=\"(default package)\" data-covered=\"1\" data-total=\"1\">\n"
            + "<summary>(default package) — 1/1 (100.0%)</summary>\n"
            + "<details class=\"cls\" data-class=\"Root\" data-covered=\"1\" data-total=\"1\">\n"
            + "<summary>Root — 1/1 (100.0%)</summary>\n"
            + "<table class=\"cov\">\n"
            + "<tr class=\"cov-yes\" data-line=\"1\"><td class=\"ln\">1</td><td class=\"txt\">class Root {</td><td class=\"mut\"></td></tr>\n"
            + "</table>\n"
            + "</details>\n"
            + "</details>\n"
            + "<details class=\"pkg\" data-package=\"com.example.pay\" data-covered=\"2\" data-total=\"4\">\n"
            + "<summary>com.example.pay — 2/4 (50.0%)</summary>\n"
            + "<details class=\"cls\" data-class=\"com.example.pay.Cart\" data-covered=\"2\" data-total=\"4\">\n"
            + "<summary>Cart — 2/4 (50.0%)</summary>\n"
            + "<table class=\"cov\">\n"
            + "<tr class=\"cov-yes\" data-line=\"1\"><td class=\"ln\">1</td><td class=\"txt\">package com.example.pay;</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-no\" data-line=\"2\"><td class=\"ln\">2</td><td class=\"txt\">class Cart {</td><td class=\"mut\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">negated &lt;cond&gt; &amp; co</span> <span class=\"loc\">bradley.NEGATE_CONDITIONALS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"taxonomy SURVIVED\">write a test</span> </td></tr>\n"
            + "<tr class=\"cov-yes\" data-line=\"3\"><td class=\"ln\">3</td><td class=\"txt\">  String s = &quot;a &lt; b &amp; c&quot;;</td><td class=\"mut\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">acknowledged survivor</span> <span class=\"loc\">bradley.NEGATE_CONDITIONALS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"taxonomy SURVIVED\">write a test</span> <span class=\"status status-KILLED\">KILLED</span> <span class=\"desc\">replaced return</span> <span class=\"loc\">bradley.REPLACE_RETURNS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"no taxonomy classification for status KILLED: default to the safe action\">write a test</span> <span class=\"status status-TIMED_OUT\">TIMED_OUT</span> <span class=\"desc\">timed out</span> <span class=\"loc\">bradley.REPLACE_RETURNS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"no taxonomy classification for status TIMED_OUT: default to the safe action\">write a test</span> </td></tr>\n"
            + "<tr class=\"cov-no\" data-line=\"4\"><td class=\"ln\">4</td><td class=\"txt\">}</td><td class=\"mut\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">ignorable survivor</span> <span class=\"loc\">bradley.NEGATE_CONDITIONALS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"taxonomy SURVIVED\">write a test</span> <span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">swapped args</span> <span class=\"loc\">bradley.NEGATE_CONDITIONALS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"taxonomy SURVIVED\">write a test</span> </td></tr>\n"
            + "</table>\n"
            + "</details>\n"
            + "</details>\n"
            + "<details class=\"pkg\" data-package=\"com.example.pricing\" data-covered=\"2\" data-total=\"3\">\n"
            + "<summary>com.example.pricing — 2/3 (66.7%)</summary>\n"
            + "<details class=\"cls\" data-class=\"com.example.pricing.Tax\" data-covered=\"2\" data-total=\"3\">\n"
            + "<summary>Tax — 2/3 (66.7%)</summary>\n"
            + "<p class=\"muted\">Source not located — line numbers only.</p>\n"
            + "<table class=\"cov\">\n"
            + "<tr class=\"cov-none\" data-line=\"1\"><td class=\"ln\">1</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"2\"><td class=\"ln\">2</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"3\"><td class=\"ln\">3</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"4\"><td class=\"ln\">4</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"5\"><td class=\"ln\">5</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"6\"><td class=\"ln\">6</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"7\"><td class=\"ln\">7</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"8\"><td class=\"ln\">8</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-none\" data-line=\"9\"><td class=\"ln\">9</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-yes\" data-line=\"10\"><td class=\"ln\">10</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-yes\" data-line=\"11\"><td class=\"ln\">11</td><td class=\"mut\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">returned empty</span> <span class=\"loc\">bradley.SCREENING_EMPTY</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"no taxonomy classification for status NO_COVERAGE: default to the safe action\">write a test</span> </td></tr>\n"
            + "<tr class=\"cov-no\" data-line=\"12\"><td class=\"ln\">12</td><td class=\"mut\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">swapped call args</span> <span class=\"loc\">bradley.SWAP_PARAMS</span> <span class=\"action\" data-reviewer-action=\"write a test\" data-reason=\"taxonomy SURVIVED\">write a test</span> </td></tr>\n"
            + "</table>\n"
            + "</details>\n"
            + "</details>\n"
            + "<details class=\"pkg\" data-package=\"com.example.trim\" data-covered=\"1\" data-total=\"2\">\n"
            + "<summary>com.example.trim — 1/2 (50.0%)</summary>\n"
            + "<details class=\"cls\" data-class=\"com.example.trim.Short\" data-covered=\"1\" data-total=\"2\">\n"
            + "<summary>Short — 1/2 (50.0%)</summary>\n"
            + "<table class=\"cov\">\n"
            + "<tr class=\"cov-yes\" data-line=\"1\"><td class=\"ln\">1</td><td class=\"txt\">only line</td><td class=\"mut\"></td></tr>\n"
            + "<tr class=\"cov-no\" data-line=\"2\"><td class=\"ln\">2</td><td class=\"mut\"></td></tr>\n"
            + "</table>\n"
            + "</details>\n"
            + "</details>\n";

    private static final String DELTAS_FULL =
            "<p class=\"muted\" data-window-start=\"2\" data-window-runs=\"1\">Window: log runs 2–2 (re-baselined at run 2) + the current run.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"2\" data-fixed=\"1\" data-added=\"6\" data-removed=\"1\"><td>1</td><td>2</td><td>1</td><td>6</td><td>1</td></tr>\n"
            + "<tr data-run=\"2\" data-verdict-changes=\"1\" data-fixed=\"1\" data-added=\"5\" data-removed=\"1\"><td>2</td><td>1</td><td>1</td><td>5</td><td>1</td></tr>\n"
            + "<tr data-run=\"current\" data-verdict-changes=\"7\" data-fixed=\"1\" data-added=\"1\" data-removed=\"1\"><td>current</td><td>7</td><td>1</td><td>1</td><td>1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<ul class=\"delta-list\" data-count=\"4\">\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;SURVIVED\" data-diagnosis=\"test erosion\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">test erosion</span> <span class=\"loc\">src/main/java/com/example/pay/Cart.java:2 bradley.NEGATE_CONDITIONALS</span> <span class=\"desc\">negated &lt;cond&gt; &amp; co</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;NO_COVERAGE\" data-diagnosis=\"test or path removed\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">test or path removed</span> <span class=\"loc\">src/main/java/com/example/pricing/Tax.java:11 bradley.SCREENING_EMPTY</span> <span class=\"desc\">returned empty</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;TIMED_OUT\" data-diagnosis=\"performance regression\"><span class=\"status status-TIMED_OUT\">TIMED_OUT</span> <span class=\"desc\">performance regression</span> <span class=\"loc\">com.example.gone.Gone:9 bradley.REPLACE_RETURNS</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;UNSTABLE_KILL\" data-diagnosis=\"flaky test\"><span class=\"status status-UNSTABLE_KILL\">UNSTABLE_KILL</span> <span class=\"desc\">flaky test</span> <span class=\"loc\">com.example.gone.Gone:10 bradley.REPLACE_RETURNS</span></li>\n"
            + "</ul>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<ul class=\"delta-list\" data-count=\"2\">\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;NO_COVERAGE\" data-diagnosis=\"test or path removed\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">test or path removed</span> <span class=\"loc\">src/main/java/com/example/pricing/Tax.java:11 bradley.SCREENING_EMPTY</span> <span class=\"desc\">returned empty</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"SURVIVED&gt;NO_COVERAGE\" data-diagnosis=\"verdict change\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">verdict change</span> <span class=\"loc\">com.example.gone.Gone:13 bradley.REPLACE_RETURNS</span></li>\n"
            + "</ul>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-covered-before=\"8\" data-covered-after=\"6\" data-total-before=\"16\" data-total-after=\"10\" data-delta=\"-2\">Last recorded run → current: 8/16 → 6/10 (-2 covered lines)</p>\n"
            + "<table class=\"data\" data-chart=\"coverage-change\">\n"
            + "<thead><tr><th>Class</th><th>Covered before</th><th>Covered after</th><th>Total lines</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-class=\"Root\" data-covered-before=\"0\" data-covered-after=\"1\" data-total=\"1\"><td>Root</td><td>0</td><td>1</td><td>1</td></tr>\n"
            + "<tr data-class=\"com.example.old.Gone\" data-covered-before=\"5\" data-covered-after=\"0\" data-total=\"0\"><td>com.example.old.Gone</td><td>5</td><td>0</td><td>0</td></tr>\n"
            + "<tr data-class=\"com.example.pricing.Tax\" data-covered-before=\"0\" data-covered-after=\"2\" data-total=\"3\"><td>com.example.pricing.Tax</td><td>0</td><td>2</td><td>3</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n";

    private static final String DELTAS_ABSENT_NULL_DELTA =
            "<p class=\"muted\" data-window=\"none\">No delta log wired — the current run has nothing to compare against.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">No coverage series wired — no coverage change to report.</p>\n";

    private static final String DELTAS_ABSENT_WITH_DELTA =
            "<p class=\"muted\" data-window=\"none\">The delta log holds no recorded run yet — the current run is the first recorded delta.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"current\" data-verdict-changes=\"7\" data-fixed=\"1\" data-added=\"1\" data-removed=\"1\"><td>current</td><td>7</td><td>1</td><td>1</td><td>1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<ul class=\"delta-list\" data-count=\"4\">\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;SURVIVED\" data-diagnosis=\"test erosion\"><span class=\"status status-SURVIVED\">SURVIVED</span> <span class=\"desc\">test erosion</span> <span class=\"loc\">src/main/java/com/example/pay/Cart.java:2 bradley.NEGATE_CONDITIONALS</span> <span class=\"desc\">negated &lt;cond&gt; &amp; co</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;NO_COVERAGE\" data-diagnosis=\"test or path removed\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">test or path removed</span> <span class=\"loc\">src/main/java/com/example/pricing/Tax.java:11 bradley.SCREENING_EMPTY</span> <span class=\"desc\">returned empty</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;TIMED_OUT\" data-diagnosis=\"performance regression\"><span class=\"status status-TIMED_OUT\">TIMED_OUT</span> <span class=\"desc\">performance regression</span> <span class=\"loc\">com.example.gone.Gone:9 bradley.REPLACE_RETURNS</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;UNSTABLE_KILL\" data-diagnosis=\"flaky test\"><span class=\"status status-UNSTABLE_KILL\">UNSTABLE_KILL</span> <span class=\"desc\">flaky test</span> <span class=\"loc\">com.example.gone.Gone:10 bradley.REPLACE_RETURNS</span></li>\n"
            + "</ul>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<ul class=\"delta-list\" data-count=\"2\">\n"
            + "<li class=\"delta-item\" data-transition=\"KILLED&gt;NO_COVERAGE\" data-diagnosis=\"test or path removed\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">test or path removed</span> <span class=\"loc\">src/main/java/com/example/pricing/Tax.java:11 bradley.SCREENING_EMPTY</span> <span class=\"desc\">returned empty</span></li>\n"
            + "<li class=\"delta-item\" data-transition=\"SURVIVED&gt;NO_COVERAGE\" data-diagnosis=\"verdict change\"><span class=\"status status-NO_COVERAGE\">NO_COVERAGE</span> <span class=\"desc\">verdict change</span> <span class=\"loc\">com.example.gone.Gone:13 bradley.REPLACE_RETURNS</span></li>\n"
            + "</ul>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">No coverage series wired — no coverage change to report.</p>\n";

    private static final String DELTAS_SINGLE_RUN =
            "<p class=\"muted\" data-window-start=\"1\" data-window-runs=\"1\">Window: log runs 1–1 + the current run.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"1\" data-fixed=\"0\" data-added=\"1\" data-removed=\"0\"><td>1</td><td>1</td><td>0</td><td>1</td><td>0</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">No coverage series wired — no coverage change to report.</p>\n";

    private static final String DELTAS_REBASELINE =
            "<p class=\"muted\" data-window-start=\"2\" data-window-runs=\"1\">Window: log runs 2–2 (re-baselined at run 2) + the current run.</p>\n"
            + "<p class=\"muted\" data-rebaseline=\"config hash changed\">Re-baseline: config hash changed — everything reads as new.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"2\" data-fixed=\"1\" data-added=\"6\" data-removed=\"1\"><td>1</td><td>2</td><td>1</td><td>6</td><td>1</td></tr>\n"
            + "<tr data-run=\"2\" data-verdict-changes=\"1\" data-fixed=\"1\" data-added=\"5\" data-removed=\"1\"><td>2</td><td>1</td><td>1</td><td>5</td><td>1</td></tr>\n"
            + "<tr data-run=\"current\" data-verdict-changes=\"0\" data-fixed=\"0\" data-added=\"0\" data-removed=\"0\"><td>current</td><td>0</td><td>0</td><td>0</td><td>0</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-covered-before=\"8\" data-covered-after=\"6\" data-total-before=\"16\" data-total-after=\"10\" data-delta=\"-2\">Last recorded run → current: 8/16 → 6/10 (-2 covered lines)</p>\n"
            + "<table class=\"data\" data-chart=\"coverage-change\">\n"
            + "<thead><tr><th>Class</th><th>Covered before</th><th>Covered after</th><th>Total lines</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-class=\"Root\" data-covered-before=\"0\" data-covered-after=\"1\" data-total=\"1\"><td>Root</td><td>0</td><td>1</td><td>1</td></tr>\n"
            + "<tr data-class=\"com.example.old.Gone\" data-covered-before=\"5\" data-covered-after=\"0\" data-total=\"0\"><td>com.example.old.Gone</td><td>5</td><td>0</td><td>0</td></tr>\n"
            + "<tr data-class=\"com.example.pricing.Tax\" data-covered-before=\"0\" data-covered-after=\"2\" data-total=\"3\"><td>com.example.pricing.Tax</td><td>0</td><td>2</td><td>3</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n";

    private static final String DELTAS_REBASELINE_NULL_REASON =
            "<p class=\"muted\" data-window-start=\"2\" data-window-runs=\"1\">Window: log runs 2–2 (re-baselined at run 2) + the current run.</p>\n"
            + "<p class=\"muted\" data-rebaseline=\"\">Re-baseline:  — everything reads as new.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"2\" data-fixed=\"1\" data-added=\"6\" data-removed=\"1\"><td>1</td><td>2</td><td>1</td><td>6</td><td>1</td></tr>\n"
            + "<tr data-run=\"2\" data-verdict-changes=\"1\" data-fixed=\"1\" data-added=\"5\" data-removed=\"1\"><td>2</td><td>1</td><td>1</td><td>5</td><td>1</td></tr>\n"
            + "<tr data-run=\"current\" data-verdict-changes=\"0\" data-fixed=\"0\" data-added=\"0\" data-removed=\"0\"><td>current</td><td>0</td><td>0</td><td>0</td><td>0</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">No coverage series wired — no coverage change to report.</p>\n";

    private static final String DELTAS_UNCHANGED_COVERAGE =
            "<p class=\"muted\" data-window-start=\"2\" data-window-runs=\"1\">Window: log runs 2–2 (re-baselined at run 2) + the current run.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"2\" data-fixed=\"1\" data-added=\"6\" data-removed=\"1\"><td>1</td><td>2</td><td>1</td><td>6</td><td>1</td></tr>\n"
            + "<tr data-run=\"2\" data-verdict-changes=\"1\" data-fixed=\"1\" data-added=\"5\" data-removed=\"1\"><td>2</td><td>1</td><td>1</td><td>5</td><td>1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-covered-before=\"6\" data-covered-after=\"6\" data-total-before=\"10\" data-total-after=\"10\" data-delta=\"0\">Last recorded run → current: 6/10 → 6/10 (+0 covered lines)</p>\n"
            + "<p class=\"muted\" data-count=\"0\">No class changed coverage.</p>\n";

    private static final String DELTAS_UNREADABLE_SERIES =
            "<p class=\"muted\" data-window-start=\"2\" data-window-runs=\"1\">Window: log runs 2–2 (re-baselined at run 2) + the current run.</p>\n"
            + "<h3>Per run</h3>\n"
            + "<table class=\"data\" data-chart=\"run-counts\">\n"
            + "<thead><tr><th>Run</th><th>Verdict changes</th><th>Fixed</th><th>Added</th><th>Removed</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-run=\"1\" data-verdict-changes=\"2\" data-fixed=\"1\" data-added=\"6\" data-removed=\"1\"><td>1</td><td>2</td><td>1</td><td>6</td><td>1</td></tr>\n"
            + "<tr data-run=\"2\" data-verdict-changes=\"1\" data-fixed=\"1\" data-added=\"5\" data-removed=\"1\"><td>2</td><td>1</td><td>1</td><td>5</td><td>1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<h3>Newly failed</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Newly uncovered</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">None.</p>\n"
            + "<h3>Coverage change</h3>\n"
            + "<p class=\"muted\" data-count=\"0\">The coverage series is unreadable — no coverage change to report.</p>\n";

    private static final String TRENDS_FULL =
            "<h3>Bradley score</h3>\n"
            + "<svg class=\"chart\" data-chart=\"score\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"score per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<line data-threshold=\"trends.score_target\" data-value=\"90.0\" x1=\"42\" y1=\"28\" x2=\"626\" y2=\"28\" stroke=\"#b35900\" stroke-width=\"1.5\" stroke-dasharray=\"5,4\"/><text x=\"626 y=\"24\" text-anchor=\"end\">target 90.0</text><polyline data-series=\"score\" fill=\"none\" stroke=\"#1a7f37\" stroke-width=\"2\" points=\"42.0,115 334.0,57 626.0,46\"/>\n"
            + "<circle data-run=\"1\" data-value=\"20.0\" cx=\"42\" cy=\"115\" r=\"3\" fill=\"#1a7f37\"/><text class=\"value\" x=\"42 y=\"108\" text-anchor=\"middle\">20.0</text><text x=\"42 y=\"160\" text-anchor=\"middle\">1</text><circle data-run=\"2\" data-value=\"66.7\" cx=\"334\" cy=\"57\" r=\"3\" fill=\"#1a7f37\"/><text class=\"value\" x=\"334 y=\"50\" text-anchor=\"middle\">66.7</text><text x=\"334 y=\"160\" text-anchor=\"middle\">2</text><circle data-run=\"current\" data-value=\"75.5\" cx=\"626\" cy=\"46\" r=\"3\" fill=\"#1a7f37\"/><text class=\"value\" x=\"626 y=\"39\" text-anchor=\"middle\">75.5</text><text x=\"626 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<h3>Line coverage</h3>\n"
            + "<svg class=\"chart\" data-chart=\"coverage\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"coverage per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<line data-threshold=\"trends.coverage_target\" data-value=\"80.0\" x1=\"42\" y1=\"41\" x2=\"626\" y2=\"41\" stroke=\"#b35900\" stroke-width=\"1.5\" stroke-dasharray=\"5,4\"/><text x=\"626 y=\"37\" text-anchor=\"end\">target 80.0</text><polyline data-series=\"coverage\" fill=\"none\" stroke=\"#0969da\" stroke-width=\"2\" points=\"42.0,87 334.0,78 626.0,66\"/>\n"
            + "<circle data-run=\"1\" data-value=\"42.9\" cx=\"42\" cy=\"87\" r=\"3\" fill=\"#0969da\"/><text class=\"value\" x=\"42 y=\"80\" text-anchor=\"middle\">42.9</text><text x=\"42 y=\"160\" text-anchor=\"middle\">1</text><circle data-run=\"2\" data-value=\"50.0\" cx=\"334\" cy=\"78\" r=\"3\" fill=\"#0969da\"/><text class=\"value\" x=\"334 y=\"71\" text-anchor=\"middle\">50.0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">2</text><circle data-run=\"current\" data-value=\"60.0\" cx=\"626\" cy=\"66\" r=\"3\" fill=\"#0969da\"/><text class=\"value\" x=\"626 y=\"59\" text-anchor=\"middle\">60.0</text><text x=\"626 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<h3>Verdict changes per run</h3>\n"
            + "<svg class=\"chart\" data-chart=\"verdict-changes\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"verdict changes per run\">\n"
            + "<rect data-run=\"1\" data-count=\"2\" x=\"264 y=\"105\" width=\"36\" height=\"35\" fill=\"#b35900\"/><text class=\"value\" x=\"282 y=\"100\" text-anchor=\"middle\">2</text><text x=\"282 y=\"160\" text-anchor=\"middle\">1</text><rect data-run=\"2\" data-count=\"1\" x=\"316 y=\"122\" width=\"36\" height=\"18\" fill=\"#b35900\"/><text class=\"value\" x=\"334 y=\"117\" text-anchor=\"middle\">1</text><text x=\"334 y=\"160\" text-anchor=\"middle\">2</text><rect data-run=\"current\" data-count=\"7\" x=\"368 y=\"16\" width=\"36\" height=\"124\" fill=\"#b35900\"/><text class=\"value\" x=\"386 y=\"11\" text-anchor=\"middle\">7</text><text x=\"386 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<h3>Survivors by domain</h3>\n"
            + "<table class=\"data\" data-chart=\"domain-survivors\">\n"
            + "<thead><tr><th>Domain</th><th>1</th><th>2</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-domain=\"(no domain)\"><td>(no domain)</td><td data-count=\"2\">2</td><td data-count=\"0\">0</td><td data-count=\"1\">1</td></tr>\n"
            + "<tr data-domain=\"legacy\"><td>legacy</td><td data-count=\"1\">1</td><td data-count=\"0\">0</td><td data-count=\"0\">0</td></tr>\n"
            + "<tr data-domain=\"payments\"><td>payments</td><td data-count=\"1\">1</td><td data-count=\"1\">1</td><td data-count=\"3\">3</td></tr>\n"
            + "<tr data-domain=\"pricing\"><td>pricing</td><td data-count=\"0\">0</td><td data-count=\"0\">0</td><td data-count=\"2\">2</td></tr>\n"
            + "<tr data-domain=\"tax\"><td>tax</td><td data-count=\"0\">0</td><td data-count=\"0\">0</td><td data-count=\"1\">1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Domain labels are the current run's — the delta log carries no per-run domain attribution.</p>\n"
            + "<h3>Operator kill rate</h3>\n"
            + "<table class=\"data\" data-chart=\"operator-kill-rate\">\n"
            + "<thead><tr><th>Operator</th><th>1</th><th>2</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-operator=\"bradley.NEGATE_CONDITIONALS\"><td>bradley.NEGATE_CONDITIONALS</td><td data-killed=\"0\" data-survived=\"3\" data-rate=\"0.0\">0.0%</td><td data-killed=\"1\" data-survived=\"1\" data-rate=\"50.0\">50.0%</td><td data-killed=\"0\" data-survived=\"2\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.OLD_OP\"><td>bradley.OLD_OP</td><td data-killed=\"0\" data-survived=\"1\" data-rate=\"0.0\">0.0%</td><td>–</td><td>–</td></tr>\n"
            + "<tr data-operator=\"bradley.REPLACE_RETURNS\"><td>bradley.REPLACE_RETURNS</td><td data-killed=\"1\" data-survived=\"0\" data-rate=\"100.0\">100.0%</td><td data-killed=\"1\" data-survived=\"0\" data-rate=\"100.0\">100.0%</td><td data-killed=\"1\" data-survived=\"0\" data-rate=\"100.0\">100.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.SCREENING_EMPTY\"><td>bradley.SCREENING_EMPTY</td><td>–</td><td>–</td><td>–</td></tr>\n"
            + "<tr data-operator=\"bradley.SWAP_PARAMS\"><td>bradley.SWAP_PARAMS</td><td>–</td><td>–</td><td data-killed=\"0\" data-survived=\"1\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Kill rate excludes acknowledged and ignorable results, as the totals do.</p>\n";

    private static final String TRENDS_ABSENT =
            "<h3>Bradley score</h3>\n"
            + "<svg class=\"chart\" data-chart=\"score\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"score per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<polyline data-series=\"score\" fill=\"none\" stroke=\"#1a7f37\" stroke-width=\"2\" points=\"334.0,16\"/>\n"
            + "<circle data-run=\"current\" data-value=\"100.0\" cx=\"334\" cy=\"16\" r=\"3\" fill=\"#1a7f37\"/><text class=\"value\" x=\"334 y=\"9\" text-anchor=\"middle\">100.0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<p class=\"muted\">No delta log wired — the current run only.</p>\n"
            + "<h3>Line coverage</h3>\n"
            + "<svg class=\"chart\" data-chart=\"coverage\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"coverage per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<polyline data-series=\"coverage\" fill=\"none\" stroke=\"#0969da\" stroke-width=\"2\" points=\"334.0,66\"/>\n"
            + "<circle data-run=\"current\" data-value=\"60.0\" cx=\"334\" cy=\"66\" r=\"3\" fill=\"#0969da\"/><text class=\"value\" x=\"334 y=\"59\" text-anchor=\"middle\">60.0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<p class=\"muted\">No coverage series wired — the current run only.</p>\n"
            + "<h3>Verdict changes per run</h3>\n"
            + "<svg class=\"chart\" data-chart=\"verdict-changes\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"verdict changes per run\">\n"
            + "<rect data-run=\"current\" data-count=\"0\" x=\"316 y=\"140\" width=\"36\" height=\"0\" fill=\"#b35900\"/><text class=\"value\" x=\"334 y=\"135\" text-anchor=\"middle\">0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<h3>Survivors by domain</h3>\n"
            + "<table class=\"data\" data-chart=\"domain-survivors\">\n"
            + "<thead><tr><th>Domain</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-domain=\"(no domain)\"><td>(no domain)</td><td data-count=\"1\">1</td></tr>\n"
            + "<tr data-domain=\"payments\"><td>payments</td><td data-count=\"3\">3</td></tr>\n"
            + "<tr data-domain=\"pricing\"><td>pricing</td><td data-count=\"2\">2</td></tr>\n"
            + "<tr data-domain=\"tax\"><td>tax</td><td data-count=\"1\">1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Domain labels are the current run's — the delta log carries no per-run domain attribution.</p>\n"
            + "<h3>Operator kill rate</h3>\n"
            + "<table class=\"data\" data-chart=\"operator-kill-rate\">\n"
            + "<thead><tr><th>Operator</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-operator=\"bradley.NEGATE_CONDITIONALS\"><td>bradley.NEGATE_CONDITIONALS</td><td data-killed=\"0\" data-survived=\"2\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.REPLACE_RETURNS\"><td>bradley.REPLACE_RETURNS</td><td data-killed=\"1\" data-survived=\"0\" data-rate=\"100.0\">100.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.SCREENING_EMPTY\"><td>bradley.SCREENING_EMPTY</td><td>–</td></tr>\n"
            + "<tr data-operator=\"bradley.SWAP_PARAMS\"><td>bradley.SWAP_PARAMS</td><td data-killed=\"0\" data-survived=\"1\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Kill rate excludes acknowledged and ignorable results, as the totals do.</p>\n";

    private static final String TRENDS_INVALID_LOG =
            "<h3>Bradley score</h3>\n"
            + "<svg class=\"chart\" data-chart=\"score\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"score per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<polyline data-series=\"score\" fill=\"none\" stroke=\"#1a7f37\" stroke-width=\"2\" points=\"334.0,125\"/>\n"
            + "<circle data-run=\"current\" data-value=\"12.5\" cx=\"334\" cy=\"125\" r=\"3\" fill=\"#1a7f37\"/><text class=\"value\" x=\"334 y=\"118\" text-anchor=\"middle\">12.5</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<p class=\"muted\">No delta log wired — the current run only.</p>\n"
            + "<h3>Line coverage</h3>\n"
            + "<svg class=\"chart\" data-chart=\"coverage\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"coverage per run\">\n"
            + "<text x=\"4\" y=\"20\">100</text><text x=\"4\" y=\"140\">0</text>\n"
            + "<polyline data-series=\"coverage\" fill=\"none\" stroke=\"#0969da\" stroke-width=\"2\" points=\"334.0,66\"/>\n"
            + "<circle data-run=\"current\" data-value=\"60.0\" cx=\"334\" cy=\"66\" r=\"3\" fill=\"#0969da\"/><text class=\"value\" x=\"334 y=\"59\" text-anchor=\"middle\">60.0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<p class=\"muted\">No coverage series wired — the current run only.</p>\n"
            + "<h3>Verdict changes per run</h3>\n"
            + "<svg class=\"chart\" data-chart=\"verdict-changes\" viewBox=\"0 0 640 170\" role=\"img\" aria-label=\"verdict changes per run\">\n"
            + "<rect data-run=\"current\" data-count=\"0\" x=\"316 y=\"140\" width=\"36\" height=\"0\" fill=\"#b35900\"/><text class=\"value\" x=\"334 y=\"135\" text-anchor=\"middle\">0</text><text x=\"334 y=\"160\" text-anchor=\"middle\">current</text></svg>\n"
            + "<h3>Survivors by domain</h3>\n"
            + "<table class=\"data\" data-chart=\"domain-survivors\">\n"
            + "<thead><tr><th>Domain</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-domain=\"(no domain)\"><td>(no domain)</td><td data-count=\"1\">1</td></tr>\n"
            + "<tr data-domain=\"payments\"><td>payments</td><td data-count=\"3\">3</td></tr>\n"
            + "<tr data-domain=\"pricing\"><td>pricing</td><td data-count=\"2\">2</td></tr>\n"
            + "<tr data-domain=\"tax\"><td>tax</td><td data-count=\"1\">1</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Domain labels are the current run's — the delta log carries no per-run domain attribution.</p>\n"
            + "<h3>Operator kill rate</h3>\n"
            + "<table class=\"data\" data-chart=\"operator-kill-rate\">\n"
            + "<thead><tr><th>Operator</th><th>current</th></tr></thead>\n"
            + "<tbody>\n"
            + "<tr data-operator=\"bradley.NEGATE_CONDITIONALS\"><td>bradley.NEGATE_CONDITIONALS</td><td data-killed=\"0\" data-survived=\"2\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.REPLACE_RETURNS\"><td>bradley.REPLACE_RETURNS</td><td data-killed=\"1\" data-survived=\"0\" data-rate=\"100.0\">100.0%</td></tr>\n"
            + "<tr data-operator=\"bradley.SCREENING_EMPTY\"><td>bradley.SCREENING_EMPTY</td><td>–</td></tr>\n"
            + "<tr data-operator=\"bradley.SWAP_PARAMS\"><td>bradley.SWAP_PARAMS</td><td data-killed=\"0\" data-survived=\"1\" data-rate=\"0.0\">0.0%</td></tr>\n"
            + "</tbody>\n"
            + "</table>\n"
            + "<p class=\"muted\">Kill rate excludes acknowledged and ignorable results, as the totals do.</p>\n";

    private static MutantKey key(String h, String op) {
        return MutantKey.of("hash-" + h, op, h);
    }

    private static MutantRef ref(String h, String op, String cls, int line) {
        return MutantRef.of(key(h, op),
                MutantAddress.of(cls, "m" + h, "()V", line, op, 0));
    }

    private static List<MutationFinding> findings() {
        List<MutationFinding> f = new ArrayList<>();
        f.add(MutationFinding.of(key("S1", OP_A), "src/main/java/com/example/pay/Cart.java", 2,
                MutantStatus.SURVIVED, "negated <cond> & co", Stake.normal(),
                Set.of("payments"), null));
        f.add(MutationFinding.of(key("K1", OP_B), "src/main/java/com/example/pay/Cart.java", 3,
                MutantStatus.KILLED, "replaced return", Stake.normal(),
                Set.of("payments"), null));
        f.add(MutationFinding.of(key("S2", OP_A), "src/main/java/com/example/pay/Cart.java", 4,
                MutantStatus.SURVIVED, "swapped args", Stake.normal(), Set.of(), null));
        f.add(MutationFinding.of(key("NC1", OP_C), "src/main/java/com/example/pricing/Tax.java", 11,
                MutantStatus.NO_COVERAGE, "returned empty", Stake.normal(),
                Set.of("pricing"), null));
        f.add(MutationFinding.of(key("S3", OP_D), "src/main/java/com/example/pricing/Tax.java", 12,
                MutantStatus.SURVIVED, "swapped call args", Stake.normal(),
                Set.of("pricing", "tax"), null));
        f.add(MutationFinding.of(key("A1", OP_A), "src/main/java/com/example/pay/Cart.java", 3,
                MutantStatus.SURVIVED, "acknowledged survivor", Stake.normal(),
                Set.of("payments"),
                new SurvivableAcknowledgement("CartTest#t", "ok", Set.of("payments"))));
        f.add(MutationFinding.of(key("I1", OP_A), "src/main/java/com/example/pay/Cart.java", 4,
                MutantStatus.SURVIVED, "ignorable survivor",
                Stake.of(StakeLevel.IGNORABLE, Set.of(), ""), Set.of("payments"), null));
        f.add(MutationFinding.of(key("Gone", OP_A), "src/main/java/com/example/legacy/Gone.java", 1,
                MutantStatus.SURVIVED, "legacy survivor", Stake.normal(),
                Set.of("legacy"),
                new SurvivableAcknowledgement("GoneTest#t", "old", Set.of("legacy"))));
        f.add(MutationFinding.of(key("TO", OP_B), "src/main/java/com/example/pay/Cart.java", 3,
                MutantStatus.TIMED_OUT, "timed out", Stake.normal(), Set.of("payments"), null));
        return f;
    }

    private static Map<String, List<MutationFinding>> byClass(List<MutationFinding> findings) {
        Map<String, List<MutationFinding>> map = new TreeMap<>();
        List<MutationFinding> cart = new ArrayList<>();
        List<MutationFinding> tax = new ArrayList<>();
        for (MutationFinding f : findings) {
            if (f.getFile().contains("Cart.java")) {
                cart.add(f);
            } else if (f.getFile().contains("Tax.java")) {
                tax.add(f);
            }
        }
        map.put("com.example.pay.Cart", cart);
        map.put("com.example.pricing.Tax", tax);
        return map;
    }

    private static List<ClassCoverage> coverage() {
        return List.of(
                ClassCoverage.of("com.example.pay.Cart",
                        List.of("package com.example.pay;", "class Cart {",
                                "  String s = \"a < b & c\";", "}"),
                        List.of(1, 2, 3, 4), Set.of(1, 3)),
                ClassCoverage.of("com.example.pricing.Tax", null,
                        List.of(10, 11, 12), Set.of(10, 11)),
                ClassCoverage.of("Root", List.of("class Root {"), List.of(1), Set.of(1)),
                ClassCoverage.of("com.example.trim.Short", List.of("only line"),
                        List.of(1, 2), Set.of(1)));
    }

    private static RunHeader header(String runId, String configHash, String ts) {
        return RunHeader.of(runId, "commit-" + runId, null, configHash, 1, "pitest", 120, ts);
    }

    private static Path writeLog(Path dir) {
        Path log = dir.resolve("history.jsonl");
        DeltaLog.append(log, header("run-1", "cfg-a", "2026-12-14T00:00:00Z"),
                List.of(
                        Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED,
                                ref("S1", OP_A, "com.example.pay.Cart", 2), "testS1"),
                        Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED,
                                ref("K1", OP_B, "com.example.pay.Cart", 3), "testK1")),
                List.of(
                        IntroducedMutant.of(ref("S2", OP_A, "com.example.pay.Cart", 4),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("NC1", OP_C, "com.example.pricing.Tax", 11),
                                MutantResult.of(MutantStatus.NO_COVERAGE, null)),
                        IntroducedMutant.of(ref("A1", OP_A, "com.example.pay.Cart", 3),
                                MutantResult.of(MutantStatus.SURVIVED, null,
                                        StakeLevel.NORMAL, true)),
                        IntroducedMutant.of(ref("I1", OP_A, "com.example.pay.Cart", 4),
                                MutantResult.of(MutantStatus.SURVIVED, null,
                                        StakeLevel.IGNORABLE, false)),
                        IntroducedMutant.of(ref("Old", OP_OLD, "com.example.pay.Cart", 5),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("Gone", OP_A, "com.example.legacy.Gone", 1),
                                MutantResult.of(MutantStatus.SURVIVED, null))),
                List.of(RemovedMutant.of(ref("R1", OP_A, "com.example.pay.Cart", 6),
                        MutantResult.of(MutantStatus.SURVIVED, null))));
        DeltaLog.append(log, header("run-2", "cfg-b", "2026-12-15T00:00:00Z"),
                List.of(Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED,
                        ref("S2", OP_A, "com.example.pay.Cart", 4), "testS2")),
                List.of(
                        IntroducedMutant.of(ref("S1", OP_A, "com.example.pay.Cart", 2),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("K1", OP_B, "com.example.pay.Cart", 3),
                                MutantResult.of(MutantStatus.KILLED, "testK1")),
                        IntroducedMutant.of(ref("NC1", OP_C, "com.example.pricing.Tax", 11),
                                MutantResult.of(MutantStatus.NO_COVERAGE, null)),
                        IntroducedMutant.of(ref("A1", OP_A, "com.example.pay.Cart", 3),
                                MutantResult.of(MutantStatus.SURVIVED, null,
                                        StakeLevel.NORMAL, true)),
                        IntroducedMutant.of(ref("I1", OP_A, "com.example.pay.Cart", 4),
                                MutantResult.of(MutantStatus.SURVIVED, null,
                                        StakeLevel.IGNORABLE, false))),
                List.of(RemovedMutant.of(ref("R2", OP_B, "com.example.pay.Cart", 7),
                        MutantResult.of(MutantStatus.KILLED, "testR2"))));
        return log;
    }

    private static Path writeOneRunLog(Path dir) {
        Path log = dir.resolve("one-run.jsonl");
        DeltaLog.append(log, header("run-1", "cfg-a", "2026-12-14T00:00:00Z"),
                List.of(Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED,
                        ref("S1", OP_A, "com.example.pay.Cart", 2), "testS1")),
                List.of(IntroducedMutant.of(ref("K1", OP_B, "com.example.pay.Cart", 3),
                        MutantResult.of(MutantStatus.KILLED, "testK1"))));
        return log;
    }

    private static Path writeSeries(Path dir) throws IOException {
        Path series = dir.resolve("coverage.jsonl");
        Files.writeString(series, String.join("\n",
                "{\"timestamp\":\"2026-12-14T00:00:00Z\",\"className\":\"com.example.pay.Cart\",\"coveredLines\":1,\"totalLines\":4}",
                "{\"timestamp\":\"2026-12-14T00:00:00Z\",\"className\":\"com.example.old.Gone\",\"coveredLines\":5,\"totalLines\":10}",
                "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.pay.Cart\",\"coveredLines\":2,\"totalLines\":4}",
                "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.trim.Short\",\"coveredLines\":1,\"totalLines\":2}",
                "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.old.Gone\",\"coveredLines\":5,\"totalLines\":10}")
                + "\n");
        return series;
    }

    private static Path writeUnchangedSeries(Path dir) throws IOException {
        Path series = dir.resolve("unchanged.jsonl");
        Files.writeString(series,
                "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.pay.Cart\",\"coveredLines\":2,\"totalLines\":4}\n"
                + "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.pricing.Tax\",\"coveredLines\":2,\"totalLines\":3}\n"
                + "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"Root\",\"coveredLines\":1,\"totalLines\":1}\n"
                + "{\"timestamp\":\"2026-12-15T00:00:00Z\",\"className\":\"com.example.trim.Short\",\"coveredLines\":1,\"totalLines\":2}\n");
        return series;
    }

    private static Path writeBadFile(Path dir, String name) throws IOException {
        Path path = dir.resolve(name);
        Files.writeString(path, "not json\n");
        return path;
    }

    private static ReportConfig thresholdsConfig() {
        return ReportConfig.parse(
                "[trends]\nscore_target = \"90\"\ncoverage_target = \"80\"");
    }

    private static RunDelta currentDelta() {
        return RunDelta.delta(
                List.of(
                        Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED,
                                ref("S1", OP_A, "com.example.pay.Cart", 2), "t"),
                        Transition.of(MutantStatus.KILLED, MutantStatus.NO_COVERAGE,
                                ref("NC1", OP_C, "com.example.pricing.Tax", 11), null),
                        Transition.of(MutantStatus.NO_COVERAGE, MutantStatus.SURVIVED,
                                ref("S2", OP_A, "com.example.pay.Cart", 4), null),
                        Transition.of(MutantStatus.KILLED, MutantStatus.TIMED_OUT,
                                ref("AbsentT", OP_B, "com.example.gone.Gone", 9), null),
                        Transition.of(MutantStatus.KILLED, MutantStatus.UNSTABLE_KILL,
                                ref("AbsentU", OP_B, "com.example.gone.Gone", 10), null),
                        Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED,
                                ref("AbsentV", OP_B, "com.example.gone.Gone", 11), "t2"),
                        Transition.of(MutantStatus.SURVIVED, MutantStatus.SURVIVED,
                                ref("AbsentE", OP_B, "com.example.gone.Gone", 12), null),
                        Transition.of(MutantStatus.SURVIVED, MutantStatus.NO_COVERAGE,
                                ref("AbsentN", OP_B, "com.example.gone.Gone", 13), null)),
                List.of(IntroducedMutant.of(ref("New1", OP_A, "com.example.pay.Cart", 8),
                        MutantResult.of(MutantStatus.SURVIVED, null))),
                List.of(RemovedMutant.of(ref("Rem1", OP_B, "com.example.pay.Cart", 9),
                        MutantResult.of(MutantStatus.KILLED, "t3"))));
    }

    @Test
    void coverageTabEmptyRendersAbsentState() {
        // spec: R5 — an empty coverage list renders the absent state, never a failure
        assertEquals(COV_EMPTY, CoverageTab.render(List.of(), Map.of(), List.of()));
    }

    @Test
    void coverageTabRendersRichTree() {
        // spec: R5 — the coverage tree marks every line and annotates mutant lines; fully pinned
        List<MutationFinding> findings = findings();
        assertEquals(COV_RICH, CoverageTab.render(coverage(), byClass(findings), findings));
    }

    @Test
    void deltasTabRendersFullWindowAndDelta(@TempDir Path dir) throws IOException {
        // spec: R5 — the Deltas tab's windowed counts, linked changes and coverage change; fully pinned
        Path log = writeLog(dir);
        Path series = writeSeries(dir);
        assertEquals(DELTAS_FULL, DeltasTab.render(
                log, currentDelta(), findings(), coverage(), series.toString()));
    }

    @Test
    void deltasTabAbsentStates() {
        // spec: R5 — no delta log renders the absent state, with or without a current delta
        assertEquals(DELTAS_ABSENT_NULL_DELTA, DeltasTab.render(
                null, null, findings(), coverage(), null));
        assertEquals(DELTAS_ABSENT_WITH_DELTA, DeltasTab.render(
                null, currentDelta(), findings(), coverage(), null));
    }

    @Test
    void deltasTabSingleRunWindowHasNoRebaseline(@TempDir Path dir) throws IOException {
        // spec: R5 — a single-run log has no re-baseline boundary
        Path log = writeOneRunLog(dir);
        assertEquals(DELTAS_SINGLE_RUN, DeltasTab.render(
                log, null, findings(), coverage(), null));
    }

    @Test
    void deltasTabRebaselineNote(@TempDir Path dir) throws IOException {
        // spec: R5 — a re-baseline delta renders its reason note, null reason included
        Path log = writeLog(dir);
        Path series = writeSeries(dir);
        assertEquals(DELTAS_REBASELINE, DeltasTab.render(
                log, RunDelta.rebaseline("config hash changed", List.of()),
                findings(), coverage(), series.toString()));
        assertEquals(DELTAS_REBASELINE_NULL_REASON, DeltasTab.render(
                log, RunDelta.rebaseline(null, List.of()),
                findings(), coverage(), null));
    }

    @Test
    void deltasTabCoverageChangeStates(@TempDir Path dir) throws IOException {
        // spec: R5 — an unchanged or unreadable coverage series renders its absent state
        Path log = writeLog(dir);
        Path unchanged = writeUnchangedSeries(dir);
        Path bad = writeBadFile(dir, "bad.jsonl");
        assertEquals(DELTAS_UNCHANGED_COVERAGE, DeltasTab.render(
                log, null, findings(), coverage(), unchanged.toString()));
        assertEquals(DELTAS_UNREADABLE_SERIES, DeltasTab.render(
                log, null, findings(), coverage(), bad.toString()));
    }

    @Test
    void trendsTabRendersFullChartsAndMatrices(@TempDir Path dir) throws IOException {
        // spec: R5 — the Trends tab's charts, thresholds and matrices; fully pinned
        Path log = writeLog(dir);
        Path series = writeSeries(dir);
        assertEquals(TRENDS_FULL, TrendsTab.render(
                log, currentDelta(), findings(), coverage(), series.toString(),
                thresholdsConfig(), 75.5));
    }

    @Test
    void trendsTabAbsentStateRendersCurrentOnly() {
        // spec: R5 — no log or series renders the current run only
        assertEquals(TRENDS_ABSENT, TrendsTab.render(
                null, null, findings(), coverage(), null,
                ReportConfig.defaults(), 100.0));
    }

    @Test
    void trendsTabInvalidLogIsBestEffort(@TempDir Path dir) throws IOException {
        // spec: R5 — an unreadable log renders the absent state, never a failure
        Path bad = writeBadFile(dir, "bad-log.jsonl");
        assertEquals(TRENDS_INVALID_LOG, TrendsTab.render(
                bad, null, findings(), coverage(), null,
                ReportConfig.defaults(), 12.5));
    }

    @Test
    void reportWithTabsRendersTheTabBlock(@TempDir Path dir) throws IOException {
        // spec: R5 — the report embeds the three tab panels in order
        List<MutationFinding> findings = findings();
        Path log = writeLog(dir);
        Path series = writeSeries(dir);
        String html = ReportWriter.write(findings, log, thresholdsConfig(),
                List.of(), List.of(), TabData.of(coverage(), byClass(findings),
                        series.toString(), currentDelta()));
        assertTrue(html.contains("<div class=\"tabs\" id=\"tabs\">\n"
                + "<input type=\"radio\" name=\"bradley-tab\" id=\"tab-coverage\" checked=\"checked\">\n"
                + "<label for=\"tab-coverage\">Coverage</label>\n"
                + "<input type=\"radio\" name=\"bradley-tab\" id=\"tab-deltas\">\n"
                + "<label for=\"tab-deltas\">Deltas</label>\n"
                + "<input type=\"radio\" name=\"bradley-tab\" id=\"tab-trends\">\n"
                + "<label for=\"tab-trends\">Trends</label>\n"
                + "<section class=\"tab-panel\" id=\"panel-coverage\">\n<h2>Coverage</h2>\n"
                + COV_RICH
                + "</section>\n<section class=\"tab-panel\" id=\"panel-deltas\">\n<h2>Deltas</h2>\n"
                + DELTAS_FULL
                + "</section>\n"));
        assertTrue(html.contains("<section class=\"tab-panel\" id=\"panel-trends\">\n"
                + "<h2>Trends</h2>\n<h3>Bradley score</h3>\n"));
        assertTrue(html.contains("</section>\n</div>\n"));
    }

    @Test
    void deltasTabCurrentRowKeepsCountsInTheirOwnColumns() {
        // spec: R5 — the current-run row keeps verdict/fixed/added/removed in their own columns
        RunDelta delta = RunDelta.delta(
                List.of(
                        Transition.of(MutantStatus.KILLED, MutantStatus.SURVIVED,
                                ref("N1", OP_A, "com.example.pay.Cart", 1), "t"),
                        Transition.of(MutantStatus.SURVIVED, MutantStatus.KILLED,
                                ref("N2", OP_A, "com.example.pay.Cart", 2), "t2")),
                List.of(
                        IntroducedMutant.of(ref("N3", OP_A, "com.example.pay.Cart", 3),
                                MutantResult.of(MutantStatus.SURVIVED, null)),
                        IntroducedMutant.of(ref("N4", OP_A, "com.example.pay.Cart", 4),
                                MutantResult.of(MutantStatus.SURVIVED, null))),
                List.of());
        String html = DeltasTab.render(null, delta, findings(), coverage(), null);
        assertTrue(html.contains("<tr data-run=\"current\" data-verdict-changes=\"2\""
                + " data-fixed=\"1\" data-added=\"2\" data-removed=\"0\">"
                + "<td>current</td><td>2</td><td>1</td><td>2</td><td>0</td></tr>"), html);
    }
}
