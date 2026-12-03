/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.util.function.Predicate;
import java.util.stream.Stream;

/**
 * Run-time target of the call-swap mutant: returns the receiver and never invokes the predicate.
 *
 * <p>It exists so a removal can be expressed as a call substitution, which leaves the operand stack
 * and every frame unchanged. The mutated class loads this from the plugin jar, which PIT already puts
 * on the client classpath.
 */
public final class PassThrough {

    private PassThrough() {
    }

    /**
     * The mutable analogue of {@link Stream#filter}: same descriptor, no work.
     *
     * @param stream    the receiver, returned unchanged
     * @param predicate accepted and deliberately ignored; it is never invoked
     * @param <T>       element type
     * @return {@code stream}
     */
    public static <T> Stream<T> filter(final Stream<T> stream, final Predicate<T> predicate) {
        return stream;
    }
}
