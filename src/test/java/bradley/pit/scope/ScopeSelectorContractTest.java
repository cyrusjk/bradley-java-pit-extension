/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.scope;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Blind acceptance tests for the P5.1 change-scope-selector contract, derived only from
 * {@code docs/history/contracts/P5.1.md} and the public API of the S1 skeleton. Every test that reaches
 * {@link ScopeSelector#evaluate} is expected to fail (red) with {@link UnsupportedOperationException}
 * until the selector algebra is implemented — that is the correct failure mode of the skeleton.
 */
class ScopeSelectorContractTest {

    // ---------------------------------------------------------------- O1

    @Test
    void changedLinesSelectsChangedLineButNotUnchangedLineOfChangedClass() {
        // spec: P5.1#O1 — discriminator: two mutants in one changed class — one on a changed line, one on an
        // unchanged line — only the first is selected. changedLines selects by line, not by class.
        ScopeSelector changedLines = ScopeSelector.changedLines();

        assertEquals(ScopeVerdict.IN_SCOPE,
                changedLines.evaluate(MutantFacts.of(true, true, false, false, false)),
                "a mutant on a changed line is in scope under changedLines");

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                changedLines.evaluate(MutantFacts.of(false, true, false, false, false)),
                "a mutant on an unchanged line of a changed class must not be selected by changedLines");
    }

    // ---------------------------------------------------------------- O2

    @Test
    void untouchedMutantExcludedByChangedLinesAndChangedClasses() {
        // spec: P5.1#O2 — discriminator: a mutant with no diff entry is out of scope, not unverdictable.
        MutantFacts untouched = MutantFacts.of(false, false, false, false, false);

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                ScopeSelector.changedLines().evaluate(untouched),
                "changedLines must exclude an untouched mutant, not default it to in-scope");

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                ScopeSelector.changedClasses().evaluate(untouched),
                "changedClasses must exclude an untouched mutant, not default it to in-scope");
    }

    // ---------------------------------------------------------------- O3

    @Test
    void newlyCoveredByTestsSelectsOnlyTheCoveredMutant() {
        // spec: P5.1#O3 — discriminator: two mutants in a class a new test touches — one the test covers, one it
        // does not — only the covered one is selected.
        ScopeSelector newlyCovered = ScopeSelector.newlyCoveredByTests();

        assertEquals(ScopeVerdict.IN_SCOPE,
                newlyCovered.evaluate(MutantFacts.of(false, false, false, true, false)),
                "a mutant covered by a new test is in scope");

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                newlyCovered.evaluate(MutantFacts.of(false, false, false, false, false)),
                "a mutant a new test does not cover must not be selected by newlyCoveredByTests");
    }

    // ---------------------------------------------------------------- O4

    @Test
    void differenceExcludesWhatIntersectionIncludes() {
        // spec: P5.1#O4 — discriminator: a mutant in a ∩ b — assert a − b excludes it while a ∩ b includes it.
        MutantFacts inBoth = MutantFacts.of(true, true, false, false, false);
        ScopeSelector a = ScopeSelector.changedLines();
        ScopeSelector b = ScopeSelector.changedClasses();

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                a.minus(b).evaluate(inBoth),
                "a − b must exclude a mutant that is in both a and b");

        assertEquals(ScopeVerdict.IN_SCOPE,
                a.intersect(b).evaluate(inBoth),
                "a ∩ b must include a mutant that is in both a and b");
    }

    // ---------------------------------------------------------------- O5

    @Test
    void baselineStatusSelectsKnownMutantAndNotExcludesIt() {
        // spec: P5.1#O5 — discriminator: a mutant with no baseline record vs one with a record — only the latter
        // is excluded by `not baselineStatus`.
        MutantFacts withRecord = MutantFacts.of(false, false, false, false, true);
        MutantFacts noRecord = MutantFacts.of(false, false, false, false, false);

        assertEquals(ScopeVerdict.IN_SCOPE,
                ScopeSelector.baselineStatus().evaluate(withRecord),
                "baselineStatus selects a mutant with a baseline record");

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                ScopeSelector.baselineStatus().not().evaluate(withRecord),
                "not baselineStatus excludes a mutant with a baseline record");

        assertEquals(ScopeVerdict.IN_SCOPE,
                ScopeSelector.baselineStatus().not().evaluate(noRecord),
                "not baselineStatus must not exclude a mutant with no baseline record");
    }

    @Test
    void minusBaselineStatusAlsoExcludesKnownMutant() {
        // spec: P5.1#O5 — alternative spelling `− baselineStatus` behaves the same as `not baselineStatus`.
        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                ScopeSelector.changedCode()
                        .minus(ScopeSelector.baselineStatus())
                        .evaluate(MutantFacts.of(false, true, false, false, true)),
                "changed-code − baselineStatus must exclude a known changed mutant");
    }

    // ---------------------------------------------------------------- O6

    @Test
    void changedCodeIntersectNotGeneratedRemovesGeneratedClassesOnly() {
        // spec: P5.1#O6 — discriminator: a generated class in the changed set is excluded, a non-generated changed
        // class remains. `not` applies to its operand (generated), not to the whole expression.
        ScopeSelector changedCodeMinusGenerated =
                ScopeSelector.changedCode().intersect(ScopeSelector.generated().not());

        MutantFacts generatedChanged = MutantFacts.of(false, true, true, false, false);
        MutantFacts nonGeneratedChanged = MutantFacts.of(false, true, false, false, false);

        assertEquals(ScopeVerdict.OUT_OF_SCOPE,
                changedCodeMinusGenerated.evaluate(generatedChanged),
                "changed-code ∩ not generated must exclude a generated changed class");

        assertEquals(ScopeVerdict.IN_SCOPE,
                changedCodeMinusGenerated.evaluate(nonGeneratedChanged),
                "changed-code ∩ not generated must keep a non-generated changed class");

        assertEquals(ScopeVerdict.IN_SCOPE,
                ScopeSelector.changedCode().evaluate(generatedChanged),
                "changed-code alone must not exclude a generated changed class");
    }

    // ---------------------------------------------------------------- I1

    @Test
    void selectionIsDeterministic() {
        // spec: P5.1#I1 — the same selector and facts yield the same verdict every time.
        ScopeSelector selector = ScopeSelector.changedCode().intersect(ScopeSelector.generated().not());
        MutantFacts facts = MutantFacts.of(false, true, false, false, false);

        assertEquals(selector.evaluate(facts), selector.evaluate(facts),
                "the same selector and facts must produce the same verdict on every evaluation");
    }

    // ---------------------------------------------------------------- I2

    @Test
    void everyPrimitiveAndPresetIsTotal() {
        // spec: P5.1#I2 — a selector is total — every mutant receives a definite verdict; there is no unknown
        // that silently defaults to out-of-scope. A mutant with no data for any primitive still gets
        // a non-null verdict from every selector.
        MutantFacts noData = MutantFacts.of(false, false, false, false, false);

        List<ScopeSelector> selectors = List.of(
                ScopeSelector.changedLines(),
                ScopeSelector.changedClasses(),
                ScopeSelector.generated(),
                ScopeSelector.newlyCoveredByTests(),
                ScopeSelector.baselineStatus(),
                ScopeSelector.changedCode(),
                ScopeSelector.changedTests(),
                ScopeSelector.both());

        for (ScopeSelector selector : selectors) {
            ScopeVerdict verdict = selector.evaluate(noData);
            assertNotNull(verdict, "every selector must return a verdict, never an unknown");
            assertTrue(verdict == ScopeVerdict.IN_SCOPE || verdict == ScopeVerdict.OUT_OF_SCOPE,
                    "a verdict must be a definite in/out value, got: " + verdict);
        }
    }

    // ---------------------------------------------------------------- I3

    @Test
    void changedCodePresetEqualsItsExpansion() {
        // spec: P5.1#I3 — changed-code selects exactly changedLines ∪ changedClasses, with no hidden clause (e.g.
        // no hardcoded generated-code exclusion beyond the written expansion).
        ScopeSelector preset = ScopeSelector.changedCode();
        ScopeSelector expansion = ScopeSelector.changedLines().union(ScopeSelector.changedClasses());

        List<MutantFacts> mutants = List.of(
                MutantFacts.of(true, true, false, false, false),
                MutantFacts.of(true, false, false, false, false),
                MutantFacts.of(false, true, false, false, false),
                MutantFacts.of(false, false, false, false, false),
                MutantFacts.of(false, true, true, false, false));

        for (MutantFacts facts : mutants) {
            assertEquals(expansion.evaluate(facts), preset.evaluate(facts),
                    "changed-code must equal changedLines ∪ changedClasses for " + facts);
        }
    }

    @Test
    void changedTestsAndBothPresetsEqualTheirExpansions() {
        // spec: P5.1#I3 — the other two presets are also just their written expansions.
        List<MutantFacts> mutants = List.of(
                MutantFacts.of(true, true, false, true, false),
                MutantFacts.of(false, false, false, true, false),
                MutantFacts.of(true, false, false, false, false),
                MutantFacts.of(false, false, false, false, false));

        ScopeSelector changedTestsPreset = ScopeSelector.changedTests();
        ScopeSelector changedTestsExpansion =
                ScopeSelector.newlyCoveredByTests().union(ScopeSelector.changedLines());

        for (MutantFacts facts : mutants) {
            assertEquals(changedTestsExpansion.evaluate(facts), changedTestsPreset.evaluate(facts),
                    "changed-tests must equal newlyCoveredByTests ∪ changedLines for " + facts);
        }

        ScopeSelector bothPreset = ScopeSelector.both();
        ScopeSelector bothExpansion = ScopeSelector.changedCode().union(ScopeSelector.changedTests());

        for (MutantFacts facts : mutants) {
            assertEquals(bothExpansion.evaluate(facts), bothPreset.evaluate(facts),
                    "both must equal changed-code ∪ changed-tests for " + facts);
        }
    }
}
