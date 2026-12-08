/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.function.Consumer;

import bradley.pit.ChainIndex;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Rewrites a matched environment read to its boundary value. The emitter writes straight to the
 * delegate (not back through this visitor) so a boundary that itself contains a call can never
 * re-match and recurse.
 */
final class EnvironmentVisitor extends MethodVisitor {

    private final EnvironmentMutatorFactory factory;
    private final MutationContext context;
    private final MethodVisitor delegate;
    private final ChainIndex index;

    EnvironmentVisitor(final EnvironmentMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate) {
        super(Opcodes.ASM9, delegate);
        this.factory = factory;
        this.context = context;
        this.delegate = delegate;
        this.index = new ChainIndex(context, factory, methodInfo);
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        final Consumer<MethodVisitor> boundary = factory.boundary(opcode, owner, name, desc);
        if (null == boundary) {
            delegate.visitMethodInsn(opcode, owner, name, desc, itf);
            return;
        }
        final MutationIdentifier id = index.register(factory.description());
        if (context.shouldMutate(id)) {
            boundary.accept(delegate);
        } else {
            delegate.visitMethodInsn(opcode, owner, name, desc, itf);
        }
    }
}
