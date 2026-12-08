/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.logging.Logger;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Shared body of the field-write-removal operators: one mutant per {@code PUTFIELD} site.
 *
 * <p>{@link Mode#SWAP} discards the value and the object reference, so the field keeps its prior
 * value while both expressions still run. {@link Mode#STRICT} also deletes the instructions that
 * produced the value, so a side-effecting value expression is not evaluated either; the object
 * (target) expression always runs — it is the address of the write, not the value written.
 *
 * <p>Both modes stream to the delegate and mutate inline, so neither buffers the whole method.
 * STRICT holds only a bounded window of the current value expression — everything older streams — and
 * flushes it at the {@code PUTFIELD} site, deleting the value when the site is the rewrite target.
 */
public class RemoveFieldWriteBase extends AbstractFrameMutator {

    /** How much of the original write is removed. */
    public enum Mode { SWAP, STRICT }

    private static final Logger LOG = Logger.getLogger("bradley.pit.frame");

    /** Upper bound on the value-expression window STRICT holds before it must flush. */
    private static final int WINDOW = 256;

    private final Mode mode;

    public RemoveFieldWriteBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final Mode mode) {
        super(factory, context, methodInfo, delegate);
        this.mode = mode;
    }

    @Override
    protected void record(final String sig, final Consumer<MethodVisitor> replay) {
        tick();
        if (mode == Mode.SWAP) {
            replay.accept(delegate);
            return;
        }
        // STRICT: hold a bounded window of the value expression, streaming the oldest once it grows.
        events.add(new Ev(sig, replay, depth()));
        while (events.size() > WINDOW) {
            events.remove(0).replay.accept(delegate);
        }
    }

    @Override
    public void visitCode() {
        record("code", MethodVisitor::visitCode);
    }

    @Override
    public void visitMaxs(final int stackSize, final int localsSize) {
        if (mode == Mode.SWAP) {
            delegate.visitMaxs(stackSize, localsSize);
            return;
        }
        // STRICT holds the value expression, so the writer must not see a maximum before the held
        // instructions are flushed at visitEnd.
        this.maxStack = stackSize;
        this.maxLocals = localsSize;
    }

    @Override
    public void visitEnd() {
        if (mode == Mode.STRICT) {
            flushAll();
            delegate.visitMaxs(maxStack, maxLocals);
        }
        if (!shapeKnown) {
            warnSkipped();
        }
        delegate.visitEnd();
    }

    @Override
    public void visitFieldInsn(final int opcode, final String owner, final String name,
            final String desc) {
        last = "field " + owner + "." + name + ":" + desc;
        if (opcode == Opcodes.GETFIELD || opcode == Opcodes.GETSTATIC) {
            lastValueOpcode = -1; // a field read pushes a non-constant value
        }
        final boolean site = opcode == Opcodes.PUTFIELD;
        final int valueSlots = Type.getType(desc).getSize();
        final boolean isFinal = site && FieldFinality.isFinal(owner, name);

        if (site && mode == Mode.SWAP && shapeKnown && !unknown && !valueIsDefaultConst(desc)) {
            final MutationIdentifier id = register(describe(name, isFinal));
            if (context.shouldMutate(id)) {
                if (isFinal) {
                    emitDefaultWrite(opcode, owner, name, desc, valueSlots);
                } else {
                    emitSwap(valueSlots);
                }
                simulateFieldInsn(opcode, name, desc);
                return;
            }
            record("F" + opcode + ":" + owner + "." + name + ":" + desc,
                    mv -> mv.visitFieldInsn(opcode, owner, name, desc));
            simulateFieldInsn(opcode, name, desc);
            return;
        }

        record("F" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitFieldInsn(opcode, owner, name, desc));
        final int eventIndex = events.size() - 1;
        simulateFieldInsn(opcode, name, desc);

        if (site && mode == Mode.STRICT && shapeKnown && !unknown && !valueIsDefaultConst(desc)) {
            final int from = argStart(eventIndex, valueSlots);
            if (from < 0 || jumpsInto(from, eventIndex)) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the value of the write to %s spans a jump target, so"
                                + " deleting it would break the method; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName(), name));
                flushAll();
                return;
            }
            if (sharedValueStart(from) || containsNestedWrite(from, eventIndex)) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the value of the write to %s is shared by a chained"
                                + " assignment, so deleting it would break the sibling write;"
                                + " the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName(), name));
                flushAll();
                return;
            }
            final MutationIdentifier id = register(describe(name, isFinal));
            if (context.shouldMutate(id)) {
                emitMutated(from, eventIndex, isFinal, owner, name, desc);
            } else {
                flushAll();
            }
        }
    }

    /** Emit the window up to the value's start, delete the value, and replace the write. */
    private void emitMutated(final int from, final int eventIndex, final boolean isFinal,
            final String owner, final String name, final String desc) {
        for (int i = 0; i < from; i++) {
            events.get(i).replay.accept(delegate);
        }
        for (int i = from; i < eventIndex; i++) {
            if (null != events.get(i).label) {
                events.get(i).replay.accept(delegate);
            }
        }
        if (isFinal) {
            pushDefault(desc);
            delegate.visitFieldInsn(Opcodes.PUTFIELD, owner, name, desc);
        } else {
            delegate.visitInsn(Opcodes.POP);
        }
        events.subList(0, eventIndex + 1).clear();
    }

    /** Emit every held instruction and empty the window. */
    private void flushAll() {
        for (final Ev ev : events) {
            ev.replay.accept(delegate);
        }
        events.clear();
    }

    private String describe(final String fieldName, final boolean isFinal) {
        return isFinal
                ? "replaced the value written to " + fieldName + " with its default"
                : "removed the write to " + fieldName;
    }

    /**
     * True when the value on the stack is the field type's default constant ({@code 0}, {@code false},
     * or {@code null}). Removing such a write leaves the field at the value it already holds, so the
     * mutant is equivalent and is not emitted.
     *
     * <p>shortcut: only a bare single-instruction default is recognised; a write of the same value via
     * a non-constant expression (e.g. {@code x - x}) is still mutated. A reset-to-default after a
     * non-default value ({@code count = 0} where {@code count} was 5) is indistinguishable at the
     * bytecode level and is also skipped — an accepted, rare false negative.
     */
    private boolean valueIsDefaultConst(final String desc) {
        switch (desc.charAt(0)) {
            case 'J': return lastValueOpcode == Opcodes.LCONST_0;
            case 'F': return lastValueOpcode == Opcodes.FCONST_0;
            case 'D': return lastValueOpcode == Opcodes.DCONST_0;
            case 'L': case '[': return lastValueOpcode == Opcodes.ACONST_NULL;
            default: return lastValueOpcode == Opcodes.ICONST_0; // I, Z, B, C, S
        }
    }

    private boolean jumpsInto(final int from, final int to) {
        for (int j = from + 1; j < to; j++) {
            final org.pitest.reloc.asm.Label label = events.get(j).label;
            if (null != label && (jumpTargets.contains(label) || handlers.contains(label))) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when {@code argStart} landed on a DUP/SWAP stack-shuffle rather than the value's first
     * instruction — the chained-assignment case {@code this.x = this.y = v} shares the one value.
     */
    private boolean sharedValueStart(final int from) {
        return isShuffle(events.get(from).sig);
    }

    /** True when the value expression itself writes a field — a nested or sibling write. */
    private boolean containsNestedWrite(final int from, final int to) {
        for (int j = from; j < to; j++) {
            if (events.get(j).sig.startsWith("F" + Opcodes.PUTFIELD + ":")) {
                return true;
            }
        }
        return false;
    }

    /** Whether a recorded {@code visitInsn} signature is a DUP-family or SWAP stack-shuffle. */
    private boolean isShuffle(final String sig) {
        if (sig.length() < 2 || sig.charAt(0) != 'I') {
            return false;
        }
        final int opcode;
        try {
            opcode = Integer.parseInt(sig.substring(1));
        } catch (final NumberFormatException notAnInsn) {
            return false;
        }
        return opcode >= Opcodes.DUP && opcode <= Opcodes.SWAP;
    }

    /** Swap emission: drop the value (sized by its width), then the object reference. */
    private void emitSwap(final int valueSlots) {
        delegate.visitInsn(valueSlots == 2 ? Opcodes.POP2 : Opcodes.POP);
        delegate.visitInsn(Opcodes.POP);
    }

    /** Final-field emission: drop the value, push the field type's default, and keep the write. */
    private void emitDefaultWrite(
            final int opcode, final String owner, final String name, final String desc,
            final int valueSlots) {
        delegate.visitInsn(valueSlots == 2 ? Opcodes.POP2 : Opcodes.POP);
        pushDefault(desc);
        delegate.visitFieldInsn(opcode, owner, name, desc);
    }

    private void pushDefault(final String desc) {
        switch (desc.charAt(0)) {
            case 'J':
                delegate.visitInsn(Opcodes.LCONST_0);
                break;
            case 'F':
                delegate.visitInsn(Opcodes.FCONST_0);
                break;
            case 'D':
                delegate.visitInsn(Opcodes.DCONST_0);
                break;
            default:
                delegate.visitInsn(desc.charAt(0) == 'L' || desc.charAt(0) == '['
                        ? Opcodes.ACONST_NULL
                        : Opcodes.ICONST_0);
        }
    }
}
