/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.profile;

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

/** Acceptance tests for contract P8.5: the group registers profiles into PIT's mutator registry. */
class ProfilesGroupTest {

    @TempDir Path tempDir;

    private final Map<String, List<MethodMutatorFactory>> registry = new LinkedHashMap<>();

    @BeforeEach
    void seedRegistry() {
        registry.put("MATH", List.of(new Stub("MATH")));
        registry.put("INVERT_NEGS", List.of(new Stub("INVERT_NEGS")));
        registry.put("FAST", List.of(new Stub("FAST")));
    }

    @AfterEach
    void clearProperty() {
        System.clearProperty(ProfilesGroup.PROPERTY);
    }

    private void useProfilesFile(String... lines) {
        Path file = tempDir.resolve("profiles.toml");
        try {
            Files.write(file, List.of(lines));
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
        System.setProperty(ProfilesGroup.PROPERTY, file.toString());
    }

    private List<String> idsOf(String profile) {
        List<String> ids = new ArrayList<>();
        for (MethodMutatorFactory f : registry.get(profile)) {
            ids.add(f.getName());
        }
        return ids;
    }

    @Test
    void absentPropertyLeavesTheRegistryUntouched() {
        // spec: P8.5#O8 — no property, no change: the registry is exactly as before P8.5.
        new ProfilesGroup().register(registry);
        assertEquals(List.of("MATH", "INVERT_NEGS", "FAST"), new ArrayList<>(registry.keySet()));
    }

    @Test
    void registersEachProfileAsItsMutatorExpansion() {
        // spec: P8.5#O1 — a profile's name resolves to exactly its member list.
        useProfilesFile("[profiles.ci]", "mutators = \"MATH,INVERT_NEGS\"");
        new ProfilesGroup().register(registry);
        assertTrue(registry.containsKey("ci"));
        assertEquals(List.of("MATH", "INVERT_NEGS"), idsOf("ci"));
    }

    @Test
    void profileMembersComposeSetsAndOtherProfilesLazily() {
        // spec: P8.5#O4 — members may name a set, group or another profile, declared later.
        useProfilesFile(
                "[profiles.ci]", "mutators = \"SET,dev\"",
                "[profiles.dev]", "mutators = \"INVERT_NEGS\"");
        registry.put("SET", new java.util.AbstractList<MethodMutatorFactory>() {
            @Override public MethodMutatorFactory get(int i) { return new Stub("MATH"); }
            @Override public int size() { return 1; }
        });
        new ProfilesGroup().register(registry);
        assertEquals(List.of("MATH", "INVERT_NEGS"), idsOf("ci"));
    }

    @Test
    void aCycleFailsNamingTheCyclePath() {
        // spec: P8.5#O4 — profiles that reference each other fail loudly.
        useProfilesFile("[profiles.a]", "mutators = \"b\"", "[profiles.b]", "mutators = \"a\"");
        new ProfilesGroup().register(registry);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> idsOf("a"));
        assertTrue(e.getMessage().contains("cycle"), e.getMessage());
        assertTrue(e.getMessage().contains("a"), e.getMessage());
        assertTrue(e.getMessage().contains("b"), e.getMessage());
    }

    @Test
    void anUnknownMemberFailsNamingTheProfileAndTheMember() {
        // spec: P8.5#O4 — an unknown member fails naming the profile and the member.
        useProfilesFile("[profiles.ci]", "mutators = \"MATH,NOPE\"");
        new ProfilesGroup().register(registry);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> idsOf("ci"));
        assertTrue(e.getMessage().contains("ci"), e.getMessage());
        assertTrue(e.getMessage().contains("NOPE"), e.getMessage());
    }

    @Test
    void aCollidingProfileNameFailsNamingTheName() {
        // spec: P8.5#O10 — a profile name already in the registry fails loudly.
        useProfilesFile("[profiles.MATH]", "mutators = \"INVERT_NEGS\"");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new ProfilesGroup().register(registry));
        assertTrue(e.getMessage().contains("MATH"), e.getMessage());
    }

    @Test
    void blankPropertyFailsNamingTheProperty() {
        // spec: P8.5#O9 — a blank property is not a file path.
        System.setProperty(ProfilesGroup.PROPERTY, "  ");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new ProfilesGroup().register(registry));
        assertTrue(e.getMessage().contains(ProfilesGroup.PROPERTY), e.getMessage());
    }

    @Test
    void missingFileFailsNamingThePath() {
        // spec: P8.5#O9 — the property naming a missing file fails naming the path.
        System.setProperty(ProfilesGroup.PROPERTY, tempDir.resolve("absent.toml").toString());
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new ProfilesGroup().register(registry));
        assertTrue(e.getMessage().contains("absent.toml"), e.getMessage());
    }

    @Test
    void malformedFileFailsNamingTheLine() {
        // spec: P8.5#O9 — a malformed file fails before mutation work, naming the line.
        useProfilesFile("[profiles.ci]", "mutators = MATH");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> new ProfilesGroup().register(registry));
        assertTrue(e.getMessage().contains("line 2"), e.getMessage());
    }

    private static final class Stub implements MethodMutatorFactory {
        private final String name;

        Stub(String name) {
            this.name = name;
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public String getGloballyUniqueId() {
            return getClass().getName() + "_" + name;
        }
    }
}
