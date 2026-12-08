/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.ArrayDeque;
import java.util.Deque;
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
 *
 * <p>A constructor site is only matched when it is a {@code new} expression, never a {@code super()}
 * or {@code this()} call: the latter also compiles to {@code INVOKESPECIAL <owner>.<init>} but has
 * no preceding {@code NEW}/{@code DUP}, so it carries a single uninitialised reference and the
 * boundary emitter's two-slot discard would underflow the stack. A LIFO stack of {@code NEW} owners
 * (pushed on {@code NEW}, popped on the matching {@code <init>}) distinguishes the two.
 */
final class EnvironmentVisitor extends MethodVisitor {

    private final EnvironmentMutatorFactory factory;
    private final MutationContext context;
    private final MethodVisitor delegate;
    private final ChainIndex index;
    private final Deque<String> pendingNew = new ArrayDeque<>();

    EnvironmentVisitor(final EnvironmentMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate) {
        super(Opcodes.ASM9, delegate);
        this.factory = factory;
        this.context = context;
        this.delegate = delegate;
        this.index = new ChainIndex(context, factory, methodInfo);
    }

    @Override
    public void visitTypeInsn(final int opcode, final String type) {
        if (opcode == Opcodes.NEW) {
            pendingNew.push(type);
        }
        delegate.visitTypeInsn(opcode, type);
    }

    /** True (and pops) when the {@code <init>} call is the matching {@code new} for the owner. */
    private boolean isNewInit(final String owner) {
        if (!pendingNew.isEmpty() && pendingNew.peek().equals(owner)) {
            pendingNew.pop();
            return true;
        }
        return false;
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        // A constructor call is only a mutable site when it is a `new` expression (a matching NEW is
        // pending); `super()`/`this()` compile to the same INVOKESPECIAL <init> but must be skipped.
        // Every other call (static, virtual, interface) matches normally.
        final boolean constructorCall = opcode == Opcodes.INVOKESPECIAL && "<init>".equals(name);
        final Consumer<MethodVisitor> boundary =
                constructorCall && !isNewInit(owner)
                        ? null
                        : factory.boundary(opcode, owner, name, desc);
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
