/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.swap;

import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.jspecify.annotations.Nullable;

/**
 * {@code Stream.allMatch} ⇄ {@code Stream.anyMatch}, a frame-neutral name swap: the receiver and the
 * predicate are unchanged, only the method name is rewritten, so the descriptor and stack are
 * untouched.
 */
public final class SwapAllMatchMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_ALL_MATCH";

    private static final String OWNER = "java/util/stream/Stream";
    private static final String DESC = "(Ljava/util/function/Predicate;)Z";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapAllMatchVisitor(this, context, methodVisitor);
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
        return "swapped Stream.allMatch with anyMatch";
    }

    /** Rewrites {@code allMatch} ⇄ {@code anyMatch} at every matched interface call site. */
    private static final class SwapAllMatchVisitor extends MethodVisitor {

        private final MethodMutatorFactory factory;
        private final MutationContext context;

        SwapAllMatchVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodVisitor delegate) {
            super(Opcodes.ASM9, delegate);
            this.factory = factory;
            this.context = context;
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            final String other = other(name);
            if (Opcodes.INVOKEINTERFACE == opcode && itf && OWNER.equals(owner) && DESC.equals(desc)
                    && null != other) {
                final MutationIdentifier id = context.registerMutation(factory,
                        "swapped Stream." + name + " for Stream." + other);
                if (context.shouldMutate(id)) {
                    super.visitMethodInsn(opcode, owner, other, desc, itf);
                } else {
                    super.visitMethodInsn(opcode, owner, name, desc, itf);
                }
            } else {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
            }
        }

        @Nullable
        private static String other(final String name) {
            if ("allMatch".equals(name)) {
                return "anyMatch";
            }
            if ("anyMatch".equals(name)) {
                return "allMatch";
            }
            return null;
        }
    }
}
