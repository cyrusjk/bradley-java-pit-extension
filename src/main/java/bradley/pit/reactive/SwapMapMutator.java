/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;

/**
 * Swaps a reactive flattening combinator ({@code concatMap}/{@code flatMap}/{@code switchMap}) for
 * each of the other two, on {@code reactor.core.publisher.Flux} and RxJava 3's
 * {@code Observable}/{@code Flowable}. The three combinators share one erased descriptor, so the
 * swap is a pure method-name rename. See {@code docs/contracts/P2.10.md}.
 *
 * <p>Skeleton — {@link #create} throws until S5.
 */
public final class SwapMapMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        throw new UnsupportedOperationException("P2.10 S1 skeleton — create() is S5");
    }

    @Override
    public String getGloballyUniqueId() {
        return ID;
    }

    @Override
    public String getName() {
        return ID;
    }

    @Override
    public String description() {
        return "swapped a reactive map combinator (concatMap/flatMap/switchMap) for another";
    }
}
