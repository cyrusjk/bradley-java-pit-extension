/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.predicate;

import org.jspecify.annotations.Nullable;

import bradley.pit.ChainIndex;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * {@code Predicate.negate()} and {@code Predicate.not(x)}: the negation is removed, so the receiver
 * (for {@code negate}) or the argument (for {@code not}) becomes the result. Contract:
 * {@code docs/history/contracts/P2.8.md}.
 */
public final class RemovePredicateNegationMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.REMOVE_PREDICATE_NEGATION";

    private static final String OWNER = "java/util/function/Predicate";
    private static final String NEGATE_DESC = "()Ljava/util/function/Predicate;";
    private static final String NOT_DESC = "(Ljava/util/function/Predicate;)Ljava/util/function/Predicate;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new NegationVisitor(this, context, methodInfo, methodVisitor);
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
        return "removed the Predicate negation (negate()/not())";
    }

    /**
     * Deletes the matched call and emits nothing: both forms are 1-in-1-out, so the receiver (for
     * {@code negate()}) or the argument (for {@code not(x)}) is already the result and the frame is
     * unchanged. The static {@code not} must not be popped — its argument is the result.
     */
    private static final class NegationVisitor extends MethodVisitor {

        private final MutationContext context;
        private final ChainIndex index;

        NegationVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodInfo methodInfo, final MethodVisitor delegate) {
            super(Opcodes.ASM9, delegate);
            this.context = context;
            this.index = new ChainIndex(context, factory, methodInfo);
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            final String form = form(opcode, owner, name, desc);
            if (null == form) {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
                return;
            }
            final MutationIdentifier id = index.register("removed " + form);
            if (!context.shouldMutate(id)) {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
            }
            // else: emit nothing — the receiver/argument already holds the un-negated result.
        }

        @Nullable
        private static String form(final int opcode, final String owner, final String name,
                final String desc) {
            if (!OWNER.equals(owner)) {
                return null;
            }
            if (opcode == Opcodes.INVOKEINTERFACE && "negate".equals(name) && NEGATE_DESC.equals(desc)) {
                return "Predicate.negate()";
            }
            // The ASM itf flag is a constant-pool tag (InterfaceMethodref vs Methodref), not dispatch
            // semantics: invokestatic on a static interface method is legal bytecode with either tag,
            // so the static not() form must match regardless of itf.
            if (opcode == Opcodes.INVOKESTATIC && "not".equals(name) && NOT_DESC.equals(desc)) {
                return "Predicate.not()";
            }
            return null;
        }
    }
}
