/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive.mutiny;

import bradley.pit.ChainIndex;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Swaps {@code Multi.flatMap} ⇄ {@code Multi.concatMap} (a pure name rename). See
 * {@code docs/history/contracts/P2.12.md}.
 */
public final class SwapMapMutinyMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP_MUTINY";

    private static final String MULTI = "io/smallrye/mutiny/Multi";
    private static final String DESC = "(Ljava/util/function/Function;)Lio/smallrye/mutiny/Multi;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapMapMutinyVisitor(this, context, methodInfo, methodVisitor);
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
        return "swapped a Mutiny Multi flattening combinator (flatMap/concatMap) for the other";
    }

    /** Renames a matched {@code Multi} combinator to the one other name; frame-neutral, streams. */
    private static final class SwapMapMutinyVisitor extends MethodVisitor {

        private final MutationContext context;
        private final ChainIndex index;

        SwapMapMutinyVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodInfo methodInfo, final MethodVisitor delegate) {
            super(Opcodes.ASM9, delegate);
            this.context = context;
            this.index = new ChainIndex(context, factory, methodInfo);
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            if (opcode == Opcodes.INVOKEINTERFACE && MULTI.equals(owner) && DESC.equals(desc)
                    && ("flatMap".equals(name) || "concatMap".equals(name))) {
                final String other = "flatMap".equals(name) ? "concatMap" : "flatMap";
                final MutationIdentifier id = index.register(
                        "swapped " + name + " for " + other);
                super.visitMethodInsn(opcode, owner, context.shouldMutate(id) ? other : name, desc, itf);
            } else {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
            }
        }
    }
}
