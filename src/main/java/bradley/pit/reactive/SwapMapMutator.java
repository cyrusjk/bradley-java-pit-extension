/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive;

import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Swaps a reactive flattening combinator ({@code concatMap}/{@code flatMap}/{@code switchMap}) for
 * each of the other two, on {@code reactor.core.publisher.Flux} and RxJava 3's
 * {@code Observable}/{@code Flowable}. The three combinators share one erased descriptor, so the
 * swap is a pure method-name rename. See {@code docs/contracts/P2.10.md}.
 */
public final class SwapMapMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP";

    private static final String FLUX = "reactor/core/publisher/Flux";
    private static final String FLUX_DESC = "(Ljava/util/function/Function;)Lreactor/core/publisher/Flux;";
    private static final String OBSERVABLE = "io/reactivex/rxjava3/core/Observable";
    private static final String OBSERVABLE_DESC =
            "(Lio/reactivex/rxjava3/functions/Function;)Lio/reactivex/rxjava3/core/Observable;";
    private static final String FLOWABLE = "io/reactivex/rxjava3/core/Flowable";
    private static final String FLOWABLE_DESC =
            "(Lio/reactivex/rxjava3/functions/Function;)Lio/reactivex/rxjava3/core/Flowable;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapMapVisitor(this, context, methodVisitor);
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

    /** Renames a matched combinator call to each of the other two names; frame-neutral. */
    private static final class SwapMapVisitor extends MethodVisitor {

        private final MethodMutatorFactory factory;
        private final MutationContext context;

        SwapMapVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodVisitor delegate) {
            super(Opcodes.ASM9, delegate);
            this.factory = factory;
            this.context = context;
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            final String[] alts = alternatives(name);
            if ((opcode == Opcodes.INVOKEVIRTUAL || opcode == Opcodes.INVOKEINTERFACE)
                    && alts.length == 2 && descMatches(owner, desc)) {
                // PIT keys a mutation by (location, instruction index, factory), so two mutants at
                // one call site need distinct indexes; the second borrows the next index through the
                // low-level registerMutation(id, description) overload.
                final MutationIdentifier first = context.registerMutation(factory,
                        "swapped " + name + " for " + alts[0]);
                final MutationIdentifier second = new MutationIdentifier(first.getLocation(),
                        first.getFirstIndex() + 1, factory.getGloballyUniqueId());
                context.registerMutation(second, "swapped " + name + " for " + alts[1]);
                final String emitted;
                if (context.shouldMutate(first)) {
                    emitted = alts[0];
                } else if (context.shouldMutate(second)) {
                    emitted = alts[1];
                } else {
                    emitted = name;
                }
                super.visitMethodInsn(opcode, owner, emitted, desc, itf);
            } else {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
            }
        }

        /** The two other combinator names for a combinator, or an empty array if not a combinator. */
        private static String[] alternatives(final String name) {
            switch (name) {
                case "concatMap":
                    return new String[] {"flatMap", "switchMap"};
                case "flatMap":
                    return new String[] {"concatMap", "switchMap"};
                case "switchMap":
                    return new String[] {"concatMap", "flatMap"};
                default:
                    return new String[0];
            }
        }

        /** The single-argument Function descriptor is per-owner: Reactor vs RxJava differ. */
        private static boolean descMatches(final String owner, final String desc) {
            if (FLUX.equals(owner)) {
                return FLUX_DESC.equals(desc);
            }
            if (OBSERVABLE.equals(owner)) {
                return OBSERVABLE_DESC.equals(desc);
            }
            return FLOWABLE.equals(owner) && FLOWABLE_DESC.equals(desc);
        }
    }
}
