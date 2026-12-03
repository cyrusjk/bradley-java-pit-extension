/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import bradley.api.TypeRef;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class FrameModelTest {

    private static final TypeRef INT = TypeRef.ofDescriptor("I");
    private static final TypeRef LIST = TypeRef.ofDescriptor("Ljava/util/List;");

    // oracle: JVMS §2.11.2 — the operand stack is LIFO, so an operator that removes a call site
    // must pop the arguments in reverse order; getting this wrong silently corrupts the frame.
    @Test
    void popsInReverseOrderOfPushing() {
        final FrameModel frame = new FrameModel();
        frame.push(LIST);
        frame.push(INT);
        assertEquals(Optional.of(INT), frame.pop());
        assertEquals(Optional.of(LIST), frame.pop());
        assertEquals(0, frame.depth());
    }

    // oracle: DESIGN.md C1 — legality is decided by probing the frame, and a probe must never throw:
    // an underflowing frame means "this operator does not apply here", not "crash the analysis".
    @Test
    void underflowIsEmptyNotAnException() {
        final FrameModel frame = new FrameModel();
        assertEquals(Optional.empty(), frame.pop());
        assertEquals(Optional.empty(), frame.peek(0));
        assertEquals(0, frame.depth());
    }

    // oracle: JVMS §2.11.2 — peek(0) is the top of the stack; a negative or too-deep index has no
    // value to return and must be empty rather than wrap around.
    @Test
    void peekCountsFromTheTopAndBoundsChecks() {
        final FrameModel frame = new FrameModel();
        frame.push(LIST);
        frame.push(INT);
        assertEquals(Optional.of(INT), frame.peek(0));
        assertEquals(Optional.of(LIST), frame.peek(1));
        assertEquals(Optional.empty(), frame.peek(2));
        assertEquals(Optional.empty(), frame.peek(-1));
    }

    // oracle: DESIGN.md C6 — an extreme-mutation rewrite replaces a body and discards whatever the
    // frame held, so clear() must leave an empty frame rather than a partially popped one.
    @Test
    void clearEmptiesTheFrame() {
        final FrameModel frame = new FrameModel();
        frame.push(INT);
        frame.push(LIST);
        frame.clear();
        assertEquals(0, frame.depth());
        assertTrue(frame.snapshot().isEmpty());
        assertFalse(frame.peek(0).isPresent());
    }
}
