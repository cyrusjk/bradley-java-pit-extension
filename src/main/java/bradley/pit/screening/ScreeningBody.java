/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import java.util.ArrayList;
import java.util.List;

import bradley.pit.ChainIndex;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Replaces a whole method body with the lattice constant for its return type. One mutant per method,
 * registered once at the method's first source line (so the reported position is the method, not a
 * spurious line 0), then either the constant-and-return is emitted or the original body is passed
 * through untouched. The events between {@code visitCode} and the first line number (try-catch
 * declarations, the entry label, an initial frame) are held back until that decision so a replaced
 * body never leaves a dangling label or an inconsistent frame behind.
 */
final class ScreeningBody extends MethodVisitor {

    private final ScreeningMutatorFactory factory;
    private final MutationContext context;
    private final MethodVisitor delegate;
    private final String description;
    private final Type returnType;
    private final List<Runnable> pending = new ArrayList<>();
    private final ChainIndex index;

    private boolean decided;
    private boolean replaced;
    private int entryLine = -1;
    private final MutationIdentifier reservedId;

    ScreeningBody(final ScreeningMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final String description) {
        super(Opcodes.ASM9, delegate);
        this.factory = factory;
        this.context = context;
        this.delegate = delegate;
        this.description = description;
        this.returnType = methodInfo.getReturnType();
        this.index = new ChainIndex(context, factory, methodInfo);
        this.reservedId = this.index.reserve();
    }

    /** True for an ordinary method with a body: not a constructor, initialiser, or synthetic/native/abstract. */
    static boolean eligible(final MethodInfo methodInfo) {
        final int access = methodInfo.getAccess();
        if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE
                | Opcodes.ACC_SYNTHETIC | Opcodes.ACC_BRIDGE)) != 0) {
            return false;
        }
        return !methodInfo.isConstructor() && !"<clinit>".equals(methodInfo.getName());
    }

    private void decide() {
        if (decided) {
            return;
        }
        decided = true;
        delegate.visitCode();
        replaced = context.shouldMutate(reservedId);
        if (replaced) {
            factory.emitConstant(returnType, delegate);
            delegate.visitInsn(returnOpcode(returnType));
        } else {
            for (final Runnable replay : pending) {
                replay.run();
            }
        }
        pending.clear();
    }

    /**
     * Point the shared position at the method's entry before registering. A buffering upstream
     * mutator replays this method only at its {@code visitEnd}, by which point the shared
     * line/block is the last statement's; the entry block is always 0 and the entry line is the
     * {@code visitLineNumber} that triggered this decision.
     */
    private void stampEntry() {
        context.registerNewMethodStart();
        if (entryLine > 0) {
            context.registerCurrentLine(entryLine);
        }
    }

    private static int returnOpcode(final Type type) {
        switch (type.getSort()) {
            case Type.VOID:
                return Opcodes.RETURN;
            case Type.BOOLEAN: case Type.BYTE: case Type.SHORT: case Type.CHAR: case Type.INT:
                return Opcodes.IRETURN;
            case Type.LONG:
                return Opcodes.LRETURN;
            case Type.FLOAT:
                return Opcodes.FRETURN;
            case Type.DOUBLE:
                return Opcodes.DRETURN;
            default:
                return Opcodes.ARETURN;
        }
    }

    @Override
    public void visitCode() {
        // The decision needs the first source line, which arrives after visitCode; emitted in decide().
    }

    @Override
    public void visitTryCatchBlock(final Label start, final Label end, final Label handler,
            final String type) {
        if (!decided) {
            pending.add(() -> delegate.visitTryCatchBlock(start, end, handler, type));
        } else if (!replaced) {
            delegate.visitTryCatchBlock(start, end, handler, type);
        }
    }

    @Override
    public void visitLabel(final Label label) {
        if (!decided) {
            pending.add(() -> delegate.visitLabel(label));
        } else if (!replaced) {
            delegate.visitLabel(label);
        }
    }

    @Override
    public void visitFrame(final int type, final int numLocal, final Object[] local,
            final int numStack, final Object[] stack) {
        if (!decided) {
            pending.add(() -> delegate.visitFrame(type, numLocal, local, numStack, stack));
        } else if (!replaced) {
            delegate.visitFrame(type, numLocal, local, numStack, stack);
        }
    }

    @Override
    public void visitLineNumber(final int line, final Label start) {
        if (!decided) {
            entryLine = line;
        }
        decide();
        if (!replaced) {
            delegate.visitLineNumber(line, start);
        }
    }

    @Override
    public void visitInsn(final int opcode) {
        decide();
        if (!replaced) {
            delegate.visitInsn(opcode);
        }
    }

    @Override
    public void visitIntInsn(final int opcode, final int operand) {
        decide();
        if (!replaced) {
            delegate.visitIntInsn(opcode, operand);
        }
    }

    @Override
    public void visitVarInsn(final int opcode, final int varIndex) {
        decide();
        if (!replaced) {
            delegate.visitVarInsn(opcode, varIndex);
        }
    }

    @Override
    public void visitTypeInsn(final int opcode, final String type) {
        decide();
        if (!replaced) {
            delegate.visitTypeInsn(opcode, type);
        }
    }

    @Override
    public void visitFieldInsn(final int opcode, final String owner, final String name,
            final String descriptor) {
        decide();
        if (!replaced) {
            delegate.visitFieldInsn(opcode, owner, name, descriptor);
        }
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String descriptor, final boolean isInterface) {
        decide();
        if (!replaced) {
            delegate.visitMethodInsn(opcode, owner, name, descriptor, isInterface);
        }
    }

    @Override
    public void visitInvokeDynamicInsn(final String name, final String descriptor,
            final org.pitest.reloc.asm.Handle bootstrapMethodHandle,
            final Object... bootstrapMethodArguments) {
        decide();
        if (!replaced) {
            delegate.visitInvokeDynamicInsn(name, descriptor, bootstrapMethodHandle, bootstrapMethodArguments);
        }
    }

    @Override
    public void visitJumpInsn(final int opcode, final Label label) {
        decide();
        if (!replaced) {
            delegate.visitJumpInsn(opcode, label);
        }
    }

    @Override
    public void visitLdcInsn(final Object value) {
        decide();
        if (!replaced) {
            delegate.visitLdcInsn(value);
        }
    }

    @Override
    public void visitIincInsn(final int varIndex, final int increment) {
        decide();
        if (!replaced) {
            delegate.visitIincInsn(varIndex, increment);
        }
    }

    @Override
    public void visitTableSwitchInsn(final int min, final int max, final Label dflt,
            final Label... labels) {
        decide();
        if (!replaced) {
            delegate.visitTableSwitchInsn(min, max, dflt, labels);
        }
    }

    @Override
    public void visitLookupSwitchInsn(final Label dflt, final int[] keys, final Label[] labels) {
        decide();
        if (!replaced) {
            delegate.visitLookupSwitchInsn(dflt, keys, labels);
        }
    }

    @Override
    public void visitMultiANewArrayInsn(final String descriptor, final int numDimensions) {
        decide();
        if (!replaced) {
            delegate.visitMultiANewArrayInsn(descriptor, numDimensions);
        }
    }

    @Override
    public void visitLocalVariable(final String name, final String descriptor,
            final String signature, final Label start, final Label end, final int index) {
        decide();
        if (!replaced) {
            delegate.visitLocalVariable(name, descriptor, signature, start, end, index);
        }
    }

    @Override
    public void visitMaxs(final int maxStack, final int maxLocals) {
        decide(); // a method without source lines still emits its single mutant
        // The replacement pushes at most two slots (a long/double constant), never more than the
        // original body, so the original maximum is a safe upper bound.
        delegate.visitMaxs(maxStack, maxLocals);
    }

    @Override
    public void visitEnd() {
        if (!decided) {
            decide();
        }
        delegate.visitEnd();
        // Register last, after the inner mutators have: they register at their own visitEnd,
        // reached through the delegate call above, so stamping the entry here keeps it out of
        // their registrations. A buffering upstream mutator has run the shared line/block to the
        // method's end; the entry block is always 0 and the entry line is the first source line.
        stampEntry();
        index.commit(reservedId, description);
    }
}
