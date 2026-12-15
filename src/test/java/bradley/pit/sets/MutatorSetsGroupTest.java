/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.sets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;

/**
 * Acceptance tests for contract P8.4: the group registers the file's sets into PIT's mutator
 * registry and resolves them on first use, so composition is order-independent and cycles and
 * unknown members fail loudly. The registry is hand-built with stub factories; the full
 * ServiceLoader path is the e2e gate.
 */
class MutatorSetsGroupTest {

    @TempDir Path tempDir;

    private final Map<String, List<MethodMutatorFactory>> registry = new LinkedHashMap<>();

    @BeforeEach
    void seedRegistry() {
        registry.put("MATH", List.of(new Stub("MATH")));
        registry.put("INVERT_NEGS", List.of(new Stub("INVERT_NEGS")));
    }

    @AfterEach
    void clearProperty() {
        System.clearProperty(MutatorSetsGroup.PROPERTY);
    }

    private Path setsFile(String name, String... lines) {
        Path file = tempDir.resolve(name);
        try {
            Files.write(file, List.of(lines));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        return file;
    }

    private void useSetsFile(String... lines) {
        System.setProperty(MutatorSetsGroup.PROPERTY,
                setsFile("sets.toml", lines).toString());
    }

    private List<String> idsOf(String setName) {
        List<String> ids = new ArrayList<>();
        for (MethodMutatorFactory f : registry.get(setName)) {
            ids.add(f.getName());
        }
        return ids;
    }

    @Test
    void absentPropertyLeavesTheRegistryUntouched() {
        // spec: P8.4#I1 — no property, no change: the registry is exactly as before P8.4.
        new MutatorSetsGroup().register(registry);
        assertEquals(List.of("MATH", "INVERT_NEGS"), new ArrayList<>(registry.keySet()));
    }

    @Test
    void registersEachSetNameInTheRegistry() {
        // spec: P8.4#O1 — a defined set is selectable: its name joins PIT's registry.
        useSetsFile("[sets]", "FAST = \"MATH,INVERT_NEGS\"");
        new MutatorSetsGroup().register(registry);
        assertTrue(registry.containsKey("FAST"));
        assertEquals(List.of("MATH", "INVERT_NEGS"), idsOf("FAST"));
    }

    @Test
    void blankPropertyFailsNamingTheProperty() {
        // spec: P8.4#O8 — the property names a file; a blank value is not a file.
        System.setProperty(MutatorSetsGroup.PROPERTY, "  ");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new MutatorSetsGroup().register(registry));
        assertTrue(e.getMessage().contains(MutatorSetsGroup.PROPERTY), e.getMessage());
    }

    @Test
    void missingFileFailsNamingThePath() {
        // spec: P8.4#O8 — the property names a missing file and the run fails naming the path.
        System.setProperty(MutatorSetsGroup.PROPERTY, tempDir.resolve("absent.toml").toString());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new MutatorSetsGroup().register(registry));
        assertTrue(e.getMessage().contains("absent.toml"), e.getMessage());
    }

    @Test
    void aSetResolvesThroughANestedSetDeclaredLaterInTheFile() {
        // spec: P8.4#O4 — a member may name another set; resolution defers to first use, so
        // declaration order within the file does not matter.
        useSetsFile("[sets]", "BIG = \"SMALL,MATH\"", "SMALL = \"INVERT_NEGS\"");
        new MutatorSetsGroup().register(registry);
        assertEquals(List.of("INVERT_NEGS", "MATH"), idsOf("BIG"));
    }

    @Test
    void aCycleFailsNamingTheCyclePath() {
        // spec: P8.4#O5 — sets that reference each other fail loudly, naming the cycle.
        useSetsFile("[sets]", "A = \"B\"", "B = \"A\"");
        new MutatorSetsGroup().register(registry);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> idsOf("A"));
        assertTrue(e.getMessage().contains("cycle"), e.getMessage());
        assertTrue(e.getMessage().contains("A"), e.getMessage());
        assertTrue(e.getMessage().contains("B"), e.getMessage());
    }

    @Test
    void anUnknownMemberFailsNamingTheSetAndTheMember() {
        // spec: P8.4#O6 — a member that names nothing fails, naming set and member.
        useSetsFile("[sets]", "FAST = \"MATH,NOPE\"");
        new MutatorSetsGroup().register(registry);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> idsOf("FAST"));
        assertTrue(e.getMessage().contains("FAST"), e.getMessage());
        assertTrue(e.getMessage().contains("NOPE"), e.getMessage());
    }

    @Test
    void aCollidingSetNameFailsNamingTheName() {
        // spec: P8.4#O9 — a set name already in the registry fails, naming the name.
        useSetsFile("[sets]", "MATH = \"INVERT_NEGS\"");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new MutatorSetsGroup().register(registry));
        assertTrue(e.getMessage().contains("MATH"), e.getMessage());
    }

    @Test
    void resolvingTwiceYieldsTheSameExpansion() {
        // spec: P8.4#I3 — resolution is deterministic: the same set expands identically.
        useSetsFile("[sets]", "FAST = \"MATH,INVERT_NEGS\"");
        new MutatorSetsGroup().register(registry);
        assertEquals(idsOf("FAST"), idsOf("FAST"));
    }

    /** A registry entry with a name and a globally unique id — the two abstract SPI methods. */
    private static final class Stub implements MethodMutatorFactory {
        private final String id;

        Stub(String id) {
            this.id = id;
        }

        @Override
        public String getName() {
            return id;
        }

        @Override
        public String getGloballyUniqueId() {
            return id;
        }
    }
}