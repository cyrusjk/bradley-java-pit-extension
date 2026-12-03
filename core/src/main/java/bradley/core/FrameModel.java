/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.core;

import bradley.api.TypeRef;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

/**
 * The operand stack at one instruction, as far as an operator needs to see it.
 *
 * <p>Probes return empty rather than throwing: an underflowing frame means "this operator does not
 * apply at this site", which is a normal outcome, not an error.
 *
 * <p>Deliberately not a verifier. It models depth and erased types in straight-line code; control
 * flow joins and generic signatures are the adapter's problem.
 */
public final class FrameModel {

    private final Deque<TypeRef> stack = new ArrayDeque<>();

    public void push(final TypeRef type) {
        if (!type.isStackValue()) {
            throw new IllegalArgumentException("void is not a stack value");
        }
        stack.push(type);
    }

    public Optional<TypeRef> pop() {
        return stack.isEmpty() ? Optional.empty() : Optional.of(stack.pop());
    }

    /** {@code peek(0)} is the top of the stack; out-of-range depths are empty. */
    public Optional<TypeRef> peek(final int depthFromTop) {
        if (depthFromTop < 0 || depthFromTop >= stack.size()) {
            return Optional.empty();
        }
        int i = 0;
        for (final TypeRef type : stack) {
            if (i++ == depthFromTop) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    public int depth() {
        return stack.size();
    }

    public void clear() {
        stack.clear();
    }

    /** Top-down copy, for diagnostics and assertions. Immutable. */
    public List<TypeRef> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(stack));
    }

    @Override
    public String toString() {
        return "frame" + snapshot();
    }
}
