/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.reloc.asm.Opcodes;

/** What a {@code Stream.filter} call site is. */
final class StreamFilterSites {

    static final String STREAM = "java/util/stream/Stream";
    static final String FILTER = "filter";
    static final String FILTER_DESC =
            "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;";

    /** Descriptor of the pass-through used by the swap mutant: the receiver becomes an argument. */
    static final String PASS_THROUGH_DESC =
            "(Ljava/util/stream/Stream;Ljava/util/function/Predicate;)Ljava/util/stream/Stream;";

    private StreamFilterSites() {
    }

    /** True only for the exact owner, name, descriptor and interface flag of {@code Stream.filter}. */
    static boolean isFilter(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        return opcode == Opcodes.INVOKEINTERFACE
                && itf
                && STREAM.equals(owner)
                && FILTER.equals(name)
                && FILTER_DESC.equals(desc);
    }
}
