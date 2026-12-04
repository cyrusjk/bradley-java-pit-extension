/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.pitest.reloc.asm.Handle;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;

/**
 * Shared body of the two {@code Stream.filter} operators: one mutant per matched call site.
 *
 * <p>{@link Mode#SWAP} rewrites the call to {@link PassThrough#filter}, which leaves the operand
 * stack and every frame unchanged. {@link Mode#STRICT} also deletes the instructions that produced
 * the argument, so a side-effecting argument is not evaluated either.
 *
 * <p>The method is buffered and simulated in order. Simulation supplies two things the emission
 * needs: the depth at every instruction (to find where an argument expression starts) and the
 * operand-stack shape at each jump target (to refuse a method whose shape cannot be established).
 * A refused method yields no mutants and one diagnostic naming it — never a guess.
 *
 * <p>Registration still happens during the visit, because PIT takes the source line and instruction
 * index from the state at that moment. A defect discovered at a join therefore only suppresses the
 * sites that come after it; a site registered earlier keeps its identity but is emitted unmutated.
 */
abstract class FilterMutatorBase extends MethodVisitor {

    /** How much of the original call is removed. */
    enum Mode { SWAP, STRICT }

    private static final Logger LOG = Logger.getLogger("bradley.pit");

    private final MethodMutatorFactory factory;
    private final MutationContext context;
    private final MethodInfo methodInfo;
    private final MethodVisitor delegate;
    private final Mode mode;

    private final List<Ev> events = new ArrayList<>();
    private final Map<Label, char[]> joins = new HashMap<>();
    private final java.util.Set<Label> handlers = new java.util.HashSet<>();
    private final java.util.Set<Label> jumpTargets = new java.util.HashSet<>();
    private final List<Site> sites = new ArrayList<>();
    private final List<Character> stack = new ArrayList<>();

    private boolean shapeKnown = true;
    private boolean reachable = true;
    private boolean awaitingFrame;
    private Label pendingLabel;
    private boolean unknown;
    private String why;
    private int maxStack;
    private int maxLocals;
    private String last = "?";

    FilterMutatorBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final Mode mode) {
        super(Opcodes.ASM9, delegate);
        this.factory = factory;
        this.context = context;
        this.methodInfo = methodInfo;
        this.delegate = delegate;
        this.mode = mode;
    }

    // ---------------------------------------------------------------- stack simulation

    private static int size(final char kind) {
        return kind == 'J' || kind == 'D' ? 2 : 1;
    }

    private int depth() {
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

    // ---------------------------------------------------------------- recording

    private void record(final Consumer<MethodVisitor> replay, final int delta) {
        if (mode == Mode.SWAP) {
            // Streaming, not buffered. PIT wraps each mutator in its own instruction counter, so a
            // buffering mutator replays instructions through the next mutator and inflates the
            // counter. Two chained buffers then disagree about an instruction's index, and PIT
            // reports RUN_ERROR for the mutants whose ids no longer match. The swap needs no
            // lookbehind, so it never buffers at all.
            replay.accept(delegate);
            return;
        }
        events.add(new Ev(replay, delta, depth()));
    }

    @Override
    public void visitCode() {
        record(MethodVisitor::visitCode, 0);
    }

    @Override
    public void visitMaxs(final int stackSize, final int localsSize) {
        if (mode == Mode.SWAP) {
            delegate.visitMaxs(stackSize, localsSize);
            return;
        }
        // Held back: the writer must not see a maximum before it has seen the instructions, and the
        // instructions only reach it once the whole method has been buffered.
        this.maxStack = stackSize;
        this.maxLocals = localsSize;
    }

    @Override
    public void visitEnd() {
        if (mode == Mode.SWAP) {
            if (!shapeKnown) {
                warnSkipped();
            }
            delegate.visitEnd();
            return;
        }
        emit();
        delegate.visitMaxs(maxStack, maxLocals);
        delegate.visitEnd();
    }

    @Override
    public void visitFrame(final int type, final int numLocal, final Object[] local,
            final int numStack, final Object[] stackTypes) {
        record(mv -> mv.visitFrame(type, numLocal, local, numStack, stackTypes), 0);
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
        record(mv -> mv.visitLineNumber(lineNumber, start), 0);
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
        record(mv -> mv.visitLabel(label), 0);
        if (!events.isEmpty()) {
            events.get(events.size() - 1).markLabel(label);
        }
    }

    @Override
    public void visitInsn(final int opcode) {
        record(mv -> mv.visitInsn(opcode), StreamFilterSites.delta(opcode, null, null, null, 0, null));
        simulate(opcode);
        if (opcode == Opcodes.ATHROW || (opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN)) {
            reachable = false;
            stack.clear();
        }
    }

    @Override
    public void visitIntInsn(final int opcode, final int operand) {
        final int delta = StreamFilterSites.delta(opcode, null, null, null, 0, null);
        record(mv -> mv.visitIntInsn(opcode, operand), delta);
        if (opcode == Opcodes.NEWARRAY) {
            popN(1, 'I');
            push('R');
        } else {
            push('I');
        }
    }

    @Override
    public void visitVarInsn(final int opcode, final int var) {
        record(mv -> mv.visitVarInsn(opcode, var), StreamFilterSites.delta(opcode, null, null, null, 0, null));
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
        record(mv -> mv.visitTypeInsn(opcode, type), StreamFilterSites.delta(opcode, null, null, null, 0, null));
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
        record(mv -> mv.visitFieldInsn(opcode, owner, name, desc),
                StreamFilterSites.delta(opcode, owner, name, desc, 0, null));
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
        final boolean site = StreamFilterSites.isFilter(opcode, owner, name, desc, itf);

        if (site && mode == Mode.SWAP && shapeKnown && !unknown) {
            final MutationIdentifier id = context.registerMutation(factory, describe());
            if (context.shouldMutate(id)) {
                delegate.visitMethodInsn(Opcodes.INVOKESTATIC, "bradley/pit/PassThrough",
                        StreamFilterSites.FILTER, StreamFilterSites.PASS_THROUGH_DESC, false);
                simulateInvoke(opcode, desc);
                return;
            }
            record(mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf),
                    StreamFilterSites.delta(opcode, owner, name, desc, 0, null));
            simulateInvoke(opcode, desc);
            return;
        }

        record(mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf),
                StreamFilterSites.delta(opcode, owner, name, desc, 0, null));
        final int eventIndex = events.size() - 1;
        simulateInvoke(opcode, desc);

        if (site && shapeKnown && !unknown && mode == Mode.STRICT) {
            // A label inside the range is only a problem if something jumps *to* it: deleting a range
            // a jump can enter midway leaves the stack as the jump expects it to be nowhere. Labels
            // that merely mark a position are replayed, not deleted.
            final int from = argumentStart(eventIndex);
            if (from < 0 || jumpsInto(from, eventIndex)) {
                // Refused at registration, not at emission: a registered mutation that emits the
                // original instruction is reported by PIT as a mutant that does nothing.
                LOG.warning(String.format(
                        "bradley.pit: %s.%s — the argument spans a jump target, so deleting it would"
                                + " break the method; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName()));
                return;
            }
            final MutationIdentifier id = context.registerMutation(factory, describe());
            sites.add(new Site(eventIndex, context.shouldMutate(id)));
        }
    }

    private void warnSkipped() {
        LOG.warning(String.format(
                "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                context.getClassInfo().getName(), methodInfo.getName(),
                null == why ? "the stack shape could not be established" : why));
    }

    private void simulateInvoke(final int opcode, final String desc) {
        popArgs(argKinds(desc));
        if (opcode != Opcodes.INVOKESTATIC) {
            popN(1, 'R');
        }
        final char ret = retKind(desc);
        if (ret != 'T') {
            push(ret);
        }
    }

    @Override
    public void visitInvokeDynamicInsn(final String name, final String descriptor,
            final Handle bootstrap, final Object... bootstrapArgs) {
        record(mv -> mv.visitInvokeDynamicInsn(name, descriptor, bootstrap, bootstrapArgs),
                StreamFilterSites.delta(Opcodes.INVOKEDYNAMIC, null, name, descriptor, 0, null));
        popArgs(argKinds(descriptor));
        final char ret = retKind(descriptor);
        if (ret != 'T') {
            push(ret);
        }
    }

    @Override
    public void visitJumpInsn(final int opcode, final Label label) {
        record(mv -> mv.visitJumpInsn(opcode, label),
                StreamFilterSites.delta(opcode, null, null, null, 0, null));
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
        record(mv -> mv.visitLdcInsn(value),
                StreamFilterSites.delta(Opcodes.LDC, null, null, null, 0, value));
        push(kind);
    }

    @Override
    public void visitIincInsn(final int var, final int increment) {
        record(mv -> mv.visitIincInsn(var, increment), 0);
    }

    @Override
    public void visitTableSwitchInsn(final int min, final int max, final Label dflt,
            final Label... labels) {
        record(mv -> mv.visitTableSwitchInsn(min, max, dflt, labels), -1);
        popN(1, 'I');
        final char[] shape = toChars(stack);
        joins.put(dflt, shape);
        for (final Label label : labels) {
            joins.put(label, shape);
        }
    }

    @Override
    public void visitLookupSwitchInsn(final Label dflt, final int[] keys, final Label[] labels) {
        record(mv -> mv.visitLookupSwitchInsn(dflt, keys, labels), -1);
        popN(1, 'I');
        final char[] shape = toChars(stack);
        joins.put(dflt, shape);
        for (final Label label : labels) {
            joins.put(label, shape);
        }
    }

    @Override
    public void visitMultiANewArrayInsn(final String descriptor, final int numDimensions) {
        record(mv -> mv.visitMultiANewArrayInsn(descriptor, numDimensions), 1 - numDimensions);
        for (int i = 0; i < numDimensions; i++) {
            popN(1, 'I');
        }
        push('R');
    }

    @Override
    public void visitTryCatchBlock(final Label start, final Label end, final Label handler,
            final String type) {
        record(mv -> mv.visitTryCatchBlock(start, end, handler, type), 0);
        handlers.add(handler);
        joins.put(handler, new char[] {'R'});
    }

    @Override
    public void visitLocalVariable(final String name, final String descriptor,
            final String signature, final Label start, final Label end, final int index) {
        record(mv -> mv.visitLocalVariable(name, descriptor, signature, start, end, index), 0);
    }

    // ---------------------------------------------------------------- simple instructions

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
                final char v0 = top(0);
                final char v1 = top(1);
                stack.remove(stack.size() - 1);
                stack.add(stack.size() - 1, v0);
                stack.add(v1);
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
            case Opcodes.SWAP: {
                final char v0 = stack.remove(stack.size() - 1);
                final char v1 = stack.remove(stack.size() - 1);
                push(v0);
                push(v1);
                break;
            }
            case Opcodes.DUP_X2: case Opcodes.DUP2_X1: case Opcodes.DUP2_X2:
                skip("uncommon stack-manipulation opcode " + opcode);
                break;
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

    private char top(final int depthFromTop) {
        final int index = stack.size() - 1 - depthFromTop;
        return index < 0 || index >= stack.size() ? 'T' : stack.get(index);
    }

    // ---------------------------------------------------------------- emission

    private static final class Ev {
        private final Consumer<MethodVisitor> replay;
        private final int delta;
        private final int depthBefore;
        private Label label;

        Ev(final Consumer<MethodVisitor> replay, final int delta, final int depthBefore) {
            this.replay = replay;
            this.delta = delta;
            this.depthBefore = depthBefore;
        }

        private void markLabel(final Label value) {
            this.label = value;
        }
    }

    private static final class Site {
        private final int event;
        private final boolean mutate;

        Site(final int event, final boolean mutate) {
            this.event = event;
            this.mutate = mutate;
        }

        int event() {
            return event;
        }

        boolean mutate() {
            return mutate;
        }
    }

    private void emit() {
        if (!shapeKnown) {
            LOG.warning(String.format(
                    "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                    context.getClassInfo().getName(), methodInfo.getName(),
                    null == why ? "the stack shape could not be established" : why));
            replayAll();
            return;
        }

        final Map<Integer, Site> byEvent = new HashMap<>();
        for (final Site site : sites) {
            if (site.mutate()) {
                byEvent.put(site.event(), site);
            }
        }

        // Decided before emitting: a deletion range starts before the site, so it cannot be applied
        // once the earlier instructions have already been written.
        final java.util.Set<Integer> deleted = new java.util.HashSet<>();
        final java.util.Set<Integer> swapped = new java.util.HashSet<>();
        for (final Integer index : byEvent.keySet()) {
            if (mode == Mode.SWAP) {
                swapped.add(index);
                continue;
            }
            final int from = argumentStart(index);
            if (from < 0) {
                continue;
            }
            for (int j = from; j <= index; j++) {
                deleted.add(j);
            }
        }

        for (int i = 0; i < events.size(); i++) {
            if (deleted.contains(i)) {
                if (null != events.get(i).label) {
                    events.get(i).replay.accept(delegate);
                }
                continue;
            }
            if (swapped.contains(i)) {
                delegate.visitMethodInsn(Opcodes.INVOKESTATIC, "bradley/pit/PassThrough",
                        StreamFilterSites.FILTER, StreamFilterSites.PASS_THROUGH_DESC, false);
                continue;
            }
            events.get(i).replay.accept(delegate);
        }
    }

    private void replayAll() {
        for (final Ev ev : events) {
            ev.replay.accept(delegate);
        }
    }

    /**
     * The first event of the argument expression: the nearest earlier instruction that started at the
     * depth below the single argument value.
     */
    private int argumentStart(final int callIndex) {
        final int floor = events.get(callIndex).depthBefore - 1;
        for (int j = callIndex - 1; j >= 0; j--) {
            final Ev ev = events.get(j);
            if (ev.depthBefore <= floor) {
                return ev.depthBefore == floor ? j : -1;
            }
        }
        return -1;
    }

    private boolean jumpsInto(final int from, final int to) {
        for (int j = from + 1; j < to; j++) {
            final Label label = events.get(j).label;
            if (null != label && (jumpTargets.contains(label) || handlers.contains(label))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasLabel(final int from, final int to) {
        for (int j = from; j < to; j++) {
            if (null != events.get(j).label) {
                return true;
            }
        }
        return false;
    }

    private String describe() {
        return "removed the Stream.filter stage";
    }
}
