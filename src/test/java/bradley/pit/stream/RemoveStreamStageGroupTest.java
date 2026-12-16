/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;

/** The family alias selects the swap form of each role, never the strict form. */
class RemoveStreamStageGroupTest {

    @Test
    void aliasSelectsTheSwapFormsOnly() {
        // spec: docs/history/contracts/P2.1.md, Surface — the alias is the default removal; the _STRICT forms
        // delete the argument expression too (a different semantic), so they are opt-in, not alias members.
        final List<MethodMutatorFactory> all = List.of(
                new RemoveStreamFilterMutator(), new StrictRemoveStreamFilterMutator(),
                new RemoveStreamSortedMutator(), new StrictRemoveStreamSortedMutator(),
                new RemoveStreamDistinctMutator(),
                new RemoveStreamLimitMutator(), new StrictRemoveStreamLimitMutator(),
                new RemoveStreamSkipMutator(), new StrictRemoveStreamSkipMutator());
        final Map<String, List<MethodMutatorFactory>> mutators = new HashMap<>();
        for (final MethodMutatorFactory m : all) {
            mutators.put(m.getName(), List.of(m));
        }
        new RemoveStreamStageGroup().register(mutators);

        final List<String> ids = mutators.get("bradley.REMOVE_STREAM_STAGE").stream()
                .map(MethodMutatorFactory::getName).sorted().collect(Collectors.toList());
        assertEquals(List.of(
                "bradley.REMOVE_STREAM_DISTINCT",
                "bradley.REMOVE_STREAM_FILTER",
                "bradley.REMOVE_STREAM_LIMIT",
                "bradley.REMOVE_STREAM_SKIP",
                "bradley.REMOVE_STREAM_SORTED"), ids);
        for (final String id : ids) {
            assertFalse(id.endsWith("_STRICT"),
                    "the strict forms delete the argument expression too, so they must not be alias members");
        }
    }
}
