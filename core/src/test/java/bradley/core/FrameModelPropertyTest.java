/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.api.TypeRef;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The frame is the substrate every operator reasons on, so the invariant is stated over arbitrary
 * sequences rather than over hand-picked cases: depth never goes negative and always equals the
 * count of successful operations.
 */
class FrameModelPropertyTest {

    private static final List<TypeRef> TYPES = List.of(
            TypeRef.ofDescriptor("I"),
            TypeRef.ofDescriptor("J"),
            TypeRef.ofDescriptor("Ljava/lang/String;"),
            TypeRef.ofDescriptor("[B"));

    // oracle: JVMS §2.11.2 — a stack's depth is pushes minus pops, and neither operation may make
    // it negative; 200k random sequences is the cheapest way to state that without enumerating.
    @Test
    void depthTracksSuccessfulOperations() {
        final Random random = new Random(20261203L);
        final FrameModel frame = new FrameModel();
        int expectedDepth = 0;
        for (int i = 0; i < 200_000; i++) {
            if (random.nextBoolean()) {
                frame.push(TYPES.get(random.nextInt(TYPES.size())));
                expectedDepth++;
            } else {
                final boolean popped = frame.pop().isPresent();
                if (popped) {
                    expectedDepth--;
                }
                assertTrue(expectedDepth >= 0);
            }
            assertEquals(expectedDepth, frame.depth(), "depth diverged at step " + i);
        }
    }
}
