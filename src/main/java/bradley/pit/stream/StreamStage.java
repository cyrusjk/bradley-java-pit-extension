/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import java.util.Arrays;
import java.util.List;
import org.pitest.reloc.asm.Opcodes;
import bradley.pit.frame.CallMatcher;

/** One {@code Stream} stage a removal operator targets: a method name plus the descriptors it matches. */
final class StreamStage implements CallMatcher {

    static final String STREAM = "java/util/stream/Stream";

    static final StreamStage FILTER = new StreamStage("filter",
            "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;");
    static final StreamStage SORTED = new StreamStage("sorted",
            "()Ljava/util/stream/Stream;",
            "(Ljava/util/Comparator;)Ljava/util/stream/Stream;");
    static final StreamStage DISTINCT = new StreamStage("distinct",
            "()Ljava/util/stream/Stream;");
    static final StreamStage LIMIT = new StreamStage("limit",
            "(J)Ljava/util/stream/Stream;");
    static final StreamStage SKIP = new StreamStage("skip",
            "(J)Ljava/util/stream/Stream;");

    private final String name;
    private final List<String> descriptors;

    StreamStage(final String name, final String... descriptors) {
        this.name = name;
        this.descriptors = Arrays.asList(descriptors);
    }

    String getName() {
        return name;
    }

    /** True only for the exact owner, name, descriptor and interface flag of this stage's calls. */
    @Override
    public boolean matches(final int opcode, final String owner, final String name, final String desc,
            final boolean itf) {
        return opcode == Opcodes.INVOKEINTERFACE
                && itf
                && STREAM.equals(owner)
                && this.name.equals(name)
                && descriptors.contains(desc);
    }
}
