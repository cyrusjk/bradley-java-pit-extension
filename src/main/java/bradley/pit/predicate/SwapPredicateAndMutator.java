/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.predicate;

import bradley.pit.ChainIndex;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * {@code Predicate.and(x)} rewritten to {@code Predicate.or(x)}: the receiver and argument are
 * unchanged, only the method name differs. Contract: {@code docs/history/contracts/P2.8.md}.
 */
public final class SwapPredicateAndMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_PREDICATE_AND";

    private static final String OWNER = "java/util/function/Predicate";
    private static final String DESC = "(Ljava/util/function/Predicate;)Ljava/util/function/Predicate;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapVisitor(this, context, methodInfo, "and", "or", methodVisitor);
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
        return "swapped Predicate.and for Predicate.or";
    }

    /** Rewrites {@code from} to {@code to} at every matched interface call site; frame-neutral. */
    private static final class SwapVisitor extends MethodVisitor {

        private final MutationContext context;
        private final ChainIndex index;
        private final String from;
        private final String to;

        SwapVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodInfo methodInfo, final String from, final String to,
                final MethodVisitor delegate) {
            super(Opcodes.ASM9, delegate);
            this.context = context;
            this.index = new ChainIndex(context, factory, methodInfo);
            this.from = from;
            this.to = to;
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            if (opcode == Opcodes.INVOKEINTERFACE && itf && OWNER.equals(owner)
                    && from.equals(name) && DESC.equals(desc)) {
                final MutationIdentifier id = index.register(
                        "swapped Predicate." + from + " for Predicate." + to);
                if (context.shouldMutate(id)) {
                    super.visitMethodInsn(opcode, owner, to, desc, itf);
                } else {
                    super.visitMethodInsn(opcode, owner, name, desc, itf);
                }
            } else {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
            }
        }
    }
}
