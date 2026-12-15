/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.sets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Acceptance tests for contract P8.4 (the sets-file grammar of {@code MutatorSetsConfig}). */
class MutatorSetsConfigTest {

    @TempDir Path tempDir;

    @Test
    void parsesTheSetsTable() {
        // spec: P8.4#O1 — a set is its expansion: the file's grammar carries the member list
        // verbatim, in declaration order.
        MutatorSetsConfig config = MutatorSetsConfig.parse(
                "# a comment\n"
                + "[sets]\n"
                + "FAST = \"MATH,INVERT_NEGS\"\n"
                + "VETTING = \"bradley.SCREENING,DEFAULTS\"\n");
        assertEquals(List.of("MATH", "INVERT_NEGS"), config.membersOf("FAST"));
        assertEquals(List.of("bradley.SCREENING", "DEFAULTS"), config.membersOf("VETTING"));
    }

    @Test
    void parsesDottedSetKeys() {
        // spec: P8.4#O1 — the P8.2 grammar accepts table headers and dotted keys alike.
        MutatorSetsConfig config = MutatorSetsConfig.parse("sets.FAST = \"MATH, INVERT_NEGS\"\n");
        assertEquals(List.of("MATH", "INVERT_NEGS"), config.membersOf("FAST"));
    }

    @Test
    void trimsMembersAroundCommas() {
        // spec: P8.4#O1 — whitespace around a comma is the author's formatting, not a member.
        MutatorSetsConfig config = MutatorSetsConfig.parse("[sets]\nFAST = \"MATH , INVERT_NEGS\"\n");
        assertEquals(List.of("MATH", "INVERT_NEGS"), config.membersOf("FAST"));
    }

    @Test
    void rejectsAnUnknownTable() {
        // spec: P8.4#O8 — the file names one table; anything else is an unknown table.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse("[other]\nFAST = \"MATH\"\n"));
        assertTrue(e.getMessage().contains("unknown table"), e.getMessage());
        assertTrue(e.getMessage().contains("line 1"), e.getMessage());
    }

    @Test
    void rejectsATopLevelKeyOutsideTheSetsNamespace() {
        // spec: P8.4#O8 — a bare key is neither a set name nor a known config key.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse("FAST = \"MATH\"\n"));
        assertTrue(e.getMessage().contains("unknown"), e.getMessage());
    }

    @Test
    void rejectsADuplicateSetName() {
        // spec: P8.4#O8 — the same set twice is a duplicate, across both spellings.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse(
                        "sets.FAST = \"MATH\"\n[sets]\nFAST = \"INVERT_NEGS\"\n"));
        assertTrue(e.getMessage().contains("duplicate"), e.getMessage());
        assertTrue(e.getMessage().contains("line 3"), e.getMessage());
    }

    @Test
    void rejectsABlankValue() {
        // spec: P8.4#O8 — an empty set is a typo, not an empty selection.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse("[sets]\nFAST = \"\"\n"));
        assertTrue(e.getMessage().contains("blank"), e.getMessage());
    }

    @Test
    void rejectsAnEmptyMember() {
        // spec: P8.4#O8 — a trailing comma yields an empty member and fails.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse("[sets]\nFAST = \"MATH,\"\n"));
        assertTrue(e.getMessage().contains("empty member"), e.getMessage());
        assertTrue(e.getMessage().contains("FAST"), e.getMessage());
    }

    @Test
    void rejectsASetNameThatIsNotASingleToken() {
        // spec: P8.4#O8 — a set name must be selectable through --mutators, so no whitespace.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse("[sets]\nFAST SET = \"MATH\"\n"));
        assertTrue(e.getMessage().contains("single token"), e.getMessage());
    }

    @Test
    void namesTheOffendingLine() {
        // spec: P8.4#I4 — failure precedes mutation work and names the offending line.
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.parse(
                        "[sets]\nFAST = \"MATH\"\nBROKEN = MATH\n"));
        assertTrue(e.getMessage().contains("line 3"), e.getMessage());
    }

    @Test
    void loadNamesAnUnreadableFile() {
        // spec: P8.4#O8 — a missing file fails naming the path, not a silent empty set.
        Path missing = tempDir.resolve("absent.toml");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> MutatorSetsConfig.load(missing));
        assertTrue(e.getMessage().contains(missing.toString()), e.getMessage());
    }
}