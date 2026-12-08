/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.jspecify.annotations.Nullable;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * The C2 frame model, shared by every operator that rewrites the operand stack (removal, argument
 * swap, and the coming builder chain). A hand-rolled simulation of the operand stack over a buffered
 * method: it tracks depth and erased shape ({@code I}/{@code J}/{@code F}/{@code D}/{@code R}) per
 * instruction, and records the shape at each jump target so a join whose predecessors disagree is
 * refused rather than guessed.
 *
 * <p>Subclasses supply the site predicate and the rewrite; this class supplies the simulation, the
 * buffered recording, and the argument-extent lookup. Every mutator registers at a self-counted
 * instruction index (see {@link #register}), so a buffering mutator shares a run with any other
 * mutator without the index collision that once forced the "one buffering mutator per run" rule. An
 * operator that needs no lookbehind may still override {@link #record} to stream instead of buffer.
 */
public abstract class AbstractFrameMutator extends MethodVisitor {

    protected final MethodMutatorFactory factory;
    protected final MutationContext context;
    protected final MethodInfo methodInfo;
    protected final MethodVisitor delegate;

    private final Map<Label, char[]> joins = new HashMap<>();
    protected final java.util.Set<Label> handlers = new java.util.HashSet<>();
    protected final java.util.Set<Label> jumpTargets = new java.util.HashSet<>();
    private final List<Character> stack = new ArrayList<>();
    protected final List<Ev> events = new ArrayList<>();

    protected boolean shapeKnown = true;

    /**
     * The mutator's own instruction index, counted once per event it sees. PIT's shared index is
     * incremented by the outermost visitor, so a buffering mutator upstream of this one inflates it
     * and this mutator registers at the wrong index; a self-counted index is the same in
     * {@code findMutations} and {@code getMutation} regardless of what sits upstream.
     */
    private int instructionIndex = 0;

    private boolean reachable = true;
    private boolean awaitingFrame;
    @Nullable private Label pendingLabel;
    protected boolean unknown;
    @Nullable protected String why;
    protected int maxStack;
    protected int maxLocals;
    protected String last = "?";

    /**
     * Opcode of the most recent value-producing instruction, or -1 when that instruction was not a
     * bare constant push. A field-write operator uses this to recognise a write of the field type's
     * default ({@code ICONST_0}, {@code ACONST_NULL}, ...), which is an equivalent mutant.
     */
    protected int lastValueOpcode = -1;

    protected static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    protected AbstractFrameMutator(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate) {
        super(Opcodes.ASM9, delegate);
        this.factory = factory;
        this.context = context;
        this.methodInfo = methodInfo;
        this.delegate = delegate;
    }

    // ---------------------------------------------------------------- stack simulation

    private static int size(final char kind) {
        return kind == 'J' || kind == 'D' ? 2 : 1;
    }

    protected int depth() {
        int total = 0;
        for (final char kind : stack) {
            total += size(kind);
        }
        return total;
    }

    private void push(final char kind) {
        stack.add(kind);
    }

    private void popN(final int values, final char... expected) {
        for (int i = 0; i < values; i++) {
            if (stack.isEmpty()) {
                skip("stack underflow");
                return;
            }
            final char actual = stack.remove(stack.size() - 1);
            final char want = i < expected.length ? expected[i] : 'T';
            if (want != 'T' && actual != 'T' && want != actual) {
                skip("unexpected stack shape at " + last + " [expect " + new String(expected)
                        + "]: " + actual + " where " + want + " was required; stack now " + stack);
                return;
            }
        }
    }

    private void popSlots(final int slots) {
        int left = slots;
        while (left > 0 && !stack.isEmpty()) {
            left -= size(stack.remove(stack.size() - 1));
        }
        if (left > 0) {
            skip("stack underflow");
        }
    }

    private static char kindOf(final Type type) {
        if (null == type) {
            return 'T';
        }
        switch (type.getSort()) {
            case Type.BOOLEAN: case Type.CHAR: case Type.SHORT: case Type.INT: case Type.BYTE:
                return 'I';
            case Type.LONG: return 'J';
            case Type.FLOAT: return 'F';
            case Type.DOUBLE: return 'D';
            case Type.VOID: return 'T';
            default: return 'R';
        }
    }

    /** Kind of a field descriptor. */
    private static char fieldKind(final String desc) {
        return null == desc ? 'T' : kindOf(Type.getType(desc));
    }

    /** Kind of a method's return value. */
    private static char retKind(final String desc) {
        return null == desc ? 'T' : kindOf(Type.getReturnType(desc));
    }

    private static char[] argKinds(final String desc) {
        if (null == desc) {
            return new char[0];
        }
        final Type[] args = Type.getArgumentTypes(desc);
        final char[] kinds = new char[args.length];
        for (int i = 0; i < args.length; i++) {
            kinds[i] = kindOf(args[i]);
        }
        return kinds;
    }

    /** Pops the arguments of a descriptor, last argument on top. */
    private void popArgs(final char[] kinds) {
        final char[] top = new char[kinds.length];
        for (int i = 0; i < kinds.length; i++) {
            top[i] = kinds[kinds.length - 1 - i];
        }
        popN(kinds.length, top);
    }

    private void skip(final String reason) {
        if (shapeKnown) {
            shapeKnown = false;
            unknown = true;
            stack.clear();
            why = reason;
        }
    }

    private void at(final Label label) {
        if (unknown) {
            return;
        }
        final char[] expected = joins.get(label);
        if (!reachable) {
            // Entered by a jump, so the linear stack says nothing about here: adopt what the jump
            // carried, or wait for the stack map frame javac emits at the same position.
            reachable = true;
            if (null != expected) {
                adopt(expected);
            } else {
                stack.clear();
                awaitingFrame = true;
            }
            return;
        }
        if (null == expected) {
            joins.put(label, toChars(stack));
        } else if (!sameShape(expected, stack)) {
            skip("two predecessors disagree about the stack at a join");
        }
    }

    private void adopt(final char[] shape) {
        stack.clear();
        for (final char kind : shape) {
            stack.add(kind);
        }
    }

    private static char[] toChars(final List<Character> values) {
        final char[] chars = new char[values.size()];
        for (int i = 0; i < chars.length; i++) {
            chars[i] = values.get(i);
        }
        return chars;
    }

    private static boolean sameShape(final char[] expected, final List<Character> actual) {
        if (expected.length != actual.size()) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            final char a = expected[i];
            final char b = actual.get(i);
            if (a != b && a != 'T' && b != 'T') {
                return false;
            }
        }
        return true;
    }

    private char top(final int depthFromTop) {
        final int index = stack.size() - 1 - depthFromTop;
        return index < 0 || index >= stack.size() ? 'T' : stack.get(index);
    }

    protected void simulateInvoke(final int opcode, final String desc) {
        popArgs(argKinds(desc));
        if (opcode != Opcodes.INVOKESTATIC) {
            popN(1, 'R');
        }
        final char ret = retKind(desc);
        if (ret != 'T') {
            push(ret);
        }
    }

    private void simulate(final int opcode) {
        last = "opcode " + opcode;
        switch (opcode) {
            case Opcodes.NOP: case Opcodes.IINC: break;
            case Opcodes.ACONST_NULL: push('R'); break;
            case Opcodes.ICONST_M1: case Opcodes.ICONST_0: case Opcodes.ICONST_1:
            case Opcodes.ICONST_2: case Opcodes.ICONST_3: case Opcodes.ICONST_4:
            case Opcodes.ICONST_5: push('I'); break;
            case Opcodes.LCONST_0: case Opcodes.LCONST_1: push('J'); break;
            case Opcodes.FCONST_0: case Opcodes.FCONST_1: case Opcodes.FCONST_2: push('F'); break;
            case Opcodes.DCONST_0: case Opcodes.DCONST_1: push('D'); break;
            case Opcodes.POP: popN(1); break;
            case Opcodes.POP2: popSlots(2); break;
            case Opcodes.DUP: push(top(0)); break;
            case Opcodes.DUP_X1: {
                // [v2, v1] -> [v1, v2, v1]: duplicate the top value and insert it below v2.
                final char v1 = stack.remove(stack.size() - 1);
                final char v2 = stack.remove(stack.size() - 1);
                push(v1);
                push(v2);
                push(v1);
                break;
            }
            case Opcodes.DUP_X2: {
                // [v3, v2, v1] -> [v1, v3, v2, v1], or [v2, v1] -> [v1, v2, v1] when v2 is two-slot.
                final char v1 = stack.remove(stack.size() - 1);
                final char v2 = stack.remove(stack.size() - 1);
                if (size(v2) == 2) {
                    push(v1);
                    push(v2);
                    push(v1);
                } else {
                    final char v3 = stack.remove(stack.size() - 1);
                    push(v1);
                    push(v3);
                    push(v2);
                    push(v1);
                }
                break;
            }
            case Opcodes.DUP2: {
                if (size(top(0)) == 2) {
                    push(top(0));
                } else {
                    final char v0 = top(0);
                    final char v1 = top(1);
                    push(v1);
                    push(v0);
                }
                break;
            }
            case Opcodes.DUP2_X1: {
                // [v3, v2, v1] -> [v2, v1, v3, v2, v1], or [v2, v1] -> [v1, v2, v1] when v1 is two-slot.
                final char v1 = stack.remove(stack.size() - 1);
                if (size(v1) == 2) {
                    final char v2 = stack.remove(stack.size() - 1);
                    push(v1);
                    push(v2);
                    push(v1);
                } else {
                    final char v2 = stack.remove(stack.size() - 1);
                    final char v3 = stack.remove(stack.size() - 1);
                    push(v2);
                    push(v1);
                    push(v3);
                    push(v2);
                    push(v1);
                }
                break;
            }
            case Opcodes.DUP2_X2: {
                final char v1 = stack.remove(stack.size() - 1);
                final char v2 = stack.remove(stack.size() - 1);
                if (size(v1) == 2) {
                    if (size(v2) == 2) {
                        // Form 4: v1, v2 two-slot. [v2, v1] -> [v1, v2, v1].
                        push(v1);
                        push(v2);
                        push(v1);
                    } else {
                        // Form 3: v1 two-slot, v2/v3 one-slot. [v3, v2, v1] -> [v1, v3, v2, v1].
                        final char v3 = stack.remove(stack.size() - 1);
                        push(v1);
                        push(v3);
                        push(v2);
                        push(v1);
                    }
                } else {
                    final char v3 = stack.remove(stack.size() - 1);
                    if (size(v3) == 2) {
                        // Form 2: v1/v2 one-slot, v3 two-slot. [v3, v2, v1] -> [v2, v1, v3, v2, v1].
                        push(v2);
                        push(v1);
                        push(v3);
                        push(v2);
                        push(v1);
                    } else {
                        // Form 1: all one-slot. [v4, v3, v2, v1] -> [v2, v1, v4, v3, v2, v1].
                        final char v4 = stack.remove(stack.size() - 1);
                        push(v2);
                        push(v1);
                        push(v4);
                        push(v3);
                        push(v2);
                        push(v1);
                    }
                }
                break;
            }
            case Opcodes.SWAP: {
                final char v0 = stack.remove(stack.size() - 1);
                final char v1 = stack.remove(stack.size() - 1);
                push(v0);
                push(v1);
                break;
            }
            case Opcodes.IALOAD: popN(1, 'I'); popN(1, 'R'); push('I'); break;
            case Opcodes.LALOAD: popN(1, 'I'); popN(1, 'R'); push('J'); break;
            case Opcodes.FALOAD: popN(1, 'I'); popN(1, 'R'); push('F'); break;
            case Opcodes.DALOAD: popN(1, 'I'); popN(1, 'R'); push('D'); break;
            case Opcodes.AALOAD: popN(1, 'I'); popN(1, 'R'); push('R'); break;
            case Opcodes.BALOAD: case Opcodes.CALOAD: case Opcodes.SALOAD:
                popN(1, 'I'); popN(1, 'R'); push('I'); break;
            case Opcodes.IASTORE: case Opcodes.FASTORE: case Opcodes.AASTORE:
            case Opcodes.BASTORE: case Opcodes.CASTORE: case Opcodes.SASTORE:
                popN(1, 'T'); popN(1, 'I'); popN(1, 'R'); break;
            case Opcodes.LASTORE: case Opcodes.DASTORE:
                popN(1, 'T'); popN(1, 'I'); popN(1, 'R'); break;
            case Opcodes.ARRAYLENGTH: popN(1, 'R'); push('I'); break;
            case Opcodes.ATHROW: popN(1, 'R'); stack.clear(); break;
            case Opcodes.MONITORENTER: case Opcodes.MONITOREXIT: popN(1, 'R'); break;
            case Opcodes.RETURN: stack.clear(); break;
            case Opcodes.IRETURN: popN(1, 'I'); stack.clear(); break;
            case Opcodes.LRETURN: popN(1, 'J'); stack.clear(); break;
            case Opcodes.FRETURN: popN(1, 'F'); stack.clear(); break;
            case Opcodes.DRETURN: popN(1, 'D'); stack.clear(); break;
            case Opcodes.ARETURN: popN(1, 'R'); stack.clear(); break;
            case Opcodes.INEG: case Opcodes.FNEG: popN(1, 'T'); push(opcode == Opcodes.INEG ? 'I' : 'F'); break;
            case Opcodes.LNEG: popN(1, 'J'); push('J'); break;
            case Opcodes.DNEG: popN(1, 'D'); push('D'); break;
            case Opcodes.I2F: popN(1, 'I'); push('F'); break;
            case Opcodes.I2L: popN(1, 'I'); push('J'); break;
            case Opcodes.I2D: popN(1, 'I'); push('D'); break;
            case Opcodes.L2I: popN(1, 'J'); push('I'); break;
            case Opcodes.L2F: popN(1, 'J'); push('F'); break;
            case Opcodes.L2D: popN(1, 'J'); push('D'); break;
            case Opcodes.F2I: popN(1, 'F'); push('I'); break;
            case Opcodes.F2L: popN(1, 'F'); push('J'); break;
            case Opcodes.F2D: popN(1, 'F'); push('D'); break;
            case Opcodes.D2I: popN(1, 'D'); push('I'); break;
            case Opcodes.D2L: popN(1, 'D'); push('J'); break;
            case Opcodes.D2F: popN(1, 'D'); push('F'); break;
            case Opcodes.I2B: case Opcodes.I2C: case Opcodes.I2S: popN(1, 'I'); push('I'); break;
            case Opcodes.LCMP: popN(1, 'J'); popN(1, 'J'); push('I'); break;
            case Opcodes.FCMPL: case Opcodes.FCMPG: popN(1, 'F'); popN(1, 'F'); push('I'); break;
            case Opcodes.DCMPL: case Opcodes.DCMPG: popN(1, 'D'); popN(1, 'D'); push('I'); break;
            case Opcodes.IADD: case Opcodes.ISUB: case Opcodes.IMUL: case Opcodes.IDIV:
            case Opcodes.IREM: case Opcodes.ISHL: case Opcodes.ISHR: case Opcodes.IUSHR:
            case Opcodes.IAND: case Opcodes.IOR: case Opcodes.IXOR:
                popN(1, 'I'); popN(1, 'I'); push('I'); break;
            case Opcodes.FADD: case Opcodes.FSUB: case Opcodes.FMUL: case Opcodes.FDIV:
            case Opcodes.FREM:
                popN(1, 'F'); popN(1, 'F'); push('F'); break;
            case Opcodes.LADD: case Opcodes.LSUB: case Opcodes.LMUL: case Opcodes.LDIV:
            case Opcodes.LREM: case Opcodes.LAND: case Opcodes.LOR: case Opcodes.LXOR:
                popN(1, 'J'); popN(1, 'J'); push('J'); break;
            case Opcodes.LSHL: case Opcodes.LSHR: case Opcodes.LUSHR:
                popN(1, 'I'); popN(1, 'J'); push('J'); break;
            case Opcodes.DADD: case Opcodes.DSUB: case Opcodes.DMUL: case Opcodes.DDIV:
            case Opcodes.DREM:
                popN(1, 'D'); popN(1, 'D'); push('D'); break;
            default:
                skip("unmodelled insn " + opcode);
                break;
        }
    }

    // ---------------------------------------------------------------- recording

    /** Advance the self-counted instruction index: once per event, before it is recorded. */
    protected final void tick() {
        instructionIndex++;
    }

    /**
     * Register a mutation with the mutator's own index instead of PIT's shared, upstream-inflated
     * one, so the identifier is identical whether this mutator runs alone or behind a buffering one.
     */
    protected final MutationIdentifier register(final String description) {
        final MutationIdentifier id = new MutationIdentifier(
                Location.location(
                        ClassName.fromString(context.getClassInfo().getName()),
                        methodInfo.getName(),
                        methodInfo.getMethodDescriptor()),
                instructionIndex,
                factory.getGloballyUniqueId());
        context.registerMutation(id, description);
        return id;
    }

    /** Buffer one instruction. Overridden by streaming operators to emit immediately instead. */
    protected void record(final String sig, final Consumer<MethodVisitor> replay) {
        tick();
        events.add(new Ev(sig, replay, depth()));
    }

    /**
     * Record one instruction into a bounded window, streaming the oldest once it exceeds
     * {@code window}. The bounded form lets a lookbehind mutator stream to the delegate without
     * buffering the whole method into memory.
     */
    protected final void recordBounded(final String sig, final Consumer<MethodVisitor> replay,
            final int window) {
        tick();
        events.add(new Ev(sig, replay, depth()));
        while (events.size() > window) {
            events.remove(0).replay.accept(delegate);
        }
    }

    /** Stream every held instruction and empty the window. */
    protected final void flushWindow() {
        for (final Ev ev : events) {
            ev.replay.accept(delegate);
        }
        events.clear();
    }

    /** A buffered instruction: its identity (for expression comparison), its replay, and its depth. */
    protected static final class Ev {
        final String sig;
        final Consumer<MethodVisitor> replay;
        final int depthBefore;
        @Nullable Label label;

        Ev(final String sig, final Consumer<MethodVisitor> replay, final int depthBefore) {
            this.sig = sig;
            this.replay = replay;
            this.depthBefore = depthBefore;
        }

        private void markLabel(final Label value) {
            this.label = value;
        }
    }

    @Override
    public void visitFrame(final int type, final int numLocal, final Object[] local,
            final int numStack, final Object[] stackTypes) {
        record("frame", mv -> mv.visitFrame(type, numLocal, local, numStack, stackTypes));
        if (awaitingFrame && null != pendingLabel) {
            stack.clear();
            for (int i = 0; i < numStack; i++) {
                stack.add('T');
            }
            joins.put(pendingLabel, toChars(stack));
            awaitingFrame = false;
        }
    }

    @Override
    public void visitLineNumber(final int lineNumber, final Label start) {
        record("line:" + lineNumber, mv -> mv.visitLineNumber(lineNumber, start));
    }

    @Override
    public void visitLabel(final Label label) {
        pendingLabel = label;
        if (handlers.contains(label)) {
            stack.clear();
            stack.add('R');
            unknown = false;
        } else {
            at(label);
        }
        record("label", mv -> mv.visitLabel(label));
        if (!events.isEmpty()) {
            events.get(events.size() - 1).markLabel(label);
        }
    }

    @Override
    public void visitInsn(final int opcode) {
        record("I" + opcode, mv -> mv.visitInsn(opcode));
        simulate(opcode);
        lastValueOpcode = opcode;
        if (opcode == Opcodes.ATHROW || (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN)) {
            reachable = false;
            stack.clear();
        }
    }

    @Override
    public void visitIntInsn(final int opcode, final int operand) {
        record("II" + opcode + ":" + operand, mv -> mv.visitIntInsn(opcode, operand));
        lastValueOpcode = -1;
        if (opcode == Opcodes.NEWARRAY) {
            popN(1, 'I');
            push('R');
        } else {
            push('I');
        }
    }

    @Override
    public void visitVarInsn(final int opcode, final int var) {
        record("V" + opcode + ":" + var, mv -> mv.visitVarInsn(opcode, var));
        lastValueOpcode = -1;
        switch (opcode) {
            case Opcodes.ILOAD: push('I'); break;
            case Opcodes.LLOAD: push('J'); break;
            case Opcodes.FLOAD: push('F'); break;
            case Opcodes.DLOAD: push('D'); break;
            case Opcodes.ALOAD: push('R'); break;
            case Opcodes.ISTORE: popN(1, 'I'); break;
            case Opcodes.LSTORE: popN(1, 'J'); break;
            case Opcodes.FSTORE: popN(1, 'F'); break;
            case Opcodes.DSTORE: popN(1, 'D'); break;
            case Opcodes.ASTORE: popN(1, 'R'); break;
            case Opcodes.RET: skip("ret is not modelled"); break;
            default: skip("unmodelled var insn " + opcode); break;
        }
    }

    @Override
    public void visitTypeInsn(final int opcode, final String type) {
        record("T" + opcode + ":" + type, mv -> mv.visitTypeInsn(opcode, type));
        lastValueOpcode = -1;
        switch (opcode) {
            case Opcodes.NEW: push('R'); break;
            case Opcodes.ANEWARRAY: popN(1, 'I'); push('R'); break;
            case Opcodes.CHECKCAST: popN(1, 'R'); push('R'); break;
            case Opcodes.INSTANCEOF: popN(1, 'R'); push('I'); break;
            default: skip("unmodelled type insn " + opcode); break;
        }
    }

    @Override
    public void visitFieldInsn(final int opcode, final String owner, final String name,
            final String desc) {
        record("F" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitFieldInsn(opcode, owner, name, desc));
        simulateFieldInsn(opcode, name, desc);
    }

    /** Stack effect of a field instruction: a write pops the value then the object, a read pops the object then pushes the value. */
    protected void simulateFieldInsn(final int opcode, final String name, final String desc) {
        final char kind = fieldKind(desc);
        switch (opcode) {
            case Opcodes.GETSTATIC: push(kind); break;
            case Opcodes.PUTSTATIC: popN(1, kind); break;
            case Opcodes.GETFIELD: popN(1, 'R'); push(kind); break;
            case Opcodes.PUTFIELD: popN(1, kind); popN(1, 'R'); break;
            default: skip("unmodelled field insn " + opcode); break;
        }
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        last = "invoke " + owner + "." + name + desc;
        record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
        lastValueOpcode = -1;
        simulateInvoke(opcode, desc);
    }

    @Override
    public void visitInvokeDynamicInsn(final String name, final String descriptor,
            final Handle bootstrap, final Object... bootstrapArgs) {
        record("D" + name + ":" + descriptor,
                mv -> mv.visitInvokeDynamicInsn(name, descriptor, bootstrap, bootstrapArgs));
        lastValueOpcode = -1;
        popArgs(argKinds(descriptor));
        final char ret = retKind(descriptor);
        if (ret != 'T') {
            push(ret);
        }
    }

    @Override
    public void visitJumpInsn(final int opcode, final Label label) {
        record("J" + opcode, mv -> mv.visitJumpInsn(opcode, label));
        if (opcode == Opcodes.JSR) {
            skip("jsr is not modelled");
            return;
        }
        switch (opcode) {
            case Opcodes.IFEQ: case Opcodes.IFNE: case Opcodes.IFLT:
            case Opcodes.IFGE: case Opcodes.IFGT: case Opcodes.IFLE:
                popN(1, 'I');
                break;
            case Opcodes.IFNULL: case Opcodes.IFNONNULL:
                popN(1, 'R');
                break;
            case Opcodes.IF_ICMPEQ: case Opcodes.IF_ICMPNE: case Opcodes.IF_ICMPLT:
            case Opcodes.IF_ICMPGE: case Opcodes.IF_ICMPGT: case Opcodes.IF_ICMPLE:
                popN(1, 'I'); popN(1, 'I');
                break;
            case Opcodes.IF_ACMPEQ: case Opcodes.IF_ACMPNE:
                popN(1, 'R'); popN(1, 'R');
                break;
            default:
                break;
        }
        jumpTargets.add(label);
        joins.put(label, toChars(stack));
        if (opcode == Opcodes.GOTO) {
            reachable = false;
            stack.clear();
        }
    }

    @Override
    public void visitLdcInsn(final Object value) {
        final char kind;
        if (value instanceof Long) {
            kind = 'J';
        } else if (value instanceof Double) {
            kind = 'D';
        } else if (value instanceof Float) {
            kind = 'F';
        } else if (value instanceof Integer) {
            kind = 'I';
        } else {
            kind = 'R';
        }
        record("L:" + value, mv -> mv.visitLdcInsn(value));
        lastValueOpcode = -1;
        push(kind);
    }

    @Override
    public void visitIincInsn(final int var, final int increment) {
        record("IINC:" + var + ":" + increment, mv -> mv.visitIincInsn(var, increment));
    }

    @Override
    public void visitTableSwitchInsn(final int min, final int max, final Label dflt,
            final Label... labels) {
        record("TSW", mv -> mv.visitTableSwitchInsn(min, max, dflt, labels));
        popN(1, 'I');
        final char[] shape = toChars(stack);
        joins.put(dflt, shape);
        for (final Label label : labels) {
            joins.put(label, shape);
        }
    }

    @Override
    public void visitLookupSwitchInsn(final Label dflt, final int[] keys, final Label[] labels) {
        record("LSW", mv -> mv.visitLookupSwitchInsn(dflt, keys, labels));
        popN(1, 'I');
        final char[] shape = toChars(stack);
        joins.put(dflt, shape);
        for (final Label label : labels) {
            joins.put(label, shape);
        }
    }

    @Override
    public void visitMultiANewArrayInsn(final String descriptor, final int numDimensions) {
        record("MANA:" + descriptor + ":" + numDimensions,
                mv -> mv.visitMultiANewArrayInsn(descriptor, numDimensions));
        lastValueOpcode = -1;
        for (int i = 0; i < numDimensions; i++) {
            popN(1, 'I');
        }
        push('R');
    }

    @Override
    public void visitTryCatchBlock(final Label start, final Label end, final Label handler,
            final String type) {
        record("trycatch", mv -> mv.visitTryCatchBlock(start, end, handler, type));
        handlers.add(handler);
        joins.put(handler, new char[] {'R'});
    }

    @Override
    public void visitLocalVariable(final String name, final String descriptor,
            final String signature, final Label start, final Label end, final int index) {
        record("local:" + name, mv -> mv.visitLocalVariable(name, descriptor, signature, start, end, index));
    }

    // ---------------------------------------------------------------- shared helpers

    /**
     * The first event of the argument expression whose top value occupies {@code slots} stack slots:
     * the nearest earlier instruction that started at the depth just below the argument. A zero-slot
     * call has no argument, so deletion begins at the call itself — the receiver is left in place.
     */
    protected int argStart(final int callIndex, final int slots) {
        if (slots == 0) {
            return callIndex;
        }
        final int floor = events.get(callIndex).depthBefore - slots;
        for (int j = callIndex - 1; j >= 0; j--) {
            final Ev ev = events.get(j);
            if (ev.depthBefore <= floor) {
                return ev.depthBefore == floor ? j : -1;
            }
        }
        return -1;
    }

    /** Log that a method yielded no mutants because its stack shape could not be established. */
    protected void warnSkipped() {
        LOG.warning(String.format(Locale.ROOT,
                "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                context.getClassInfo().getName(), methodInfo.getName(),
                null == why ? "the stack shape could not be established" : why));
    }

    protected void replayAll() {
        for (final Ev ev : events) {
            ev.replay.accept(delegate);
        }
    }

    /** Replay a single buffered instruction (any label it carries is included). */
    protected final void replayOne(final int index) {
        events.get(index).replay.accept(delegate);
    }

    /** The label a buffered instruction carries, or {@code null} if it marks no jumpable position. */
    @Nullable
    protected final Label labelOf(final int index) {
        return events.get(index).label;
    }
}
