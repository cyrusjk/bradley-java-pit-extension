/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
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
 */
public class RemoveFieldWriteBase extends AbstractFrameMutator {

    /** How much of the original write is removed. */
    public enum Mode { SWAP, STRICT }

    private final Mode mode;
    private final List<Site> sites = new java.util.ArrayList<>();

    public RemoveFieldWriteBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final Mode mode) {
        super(factory, context, methodInfo, delegate);
        this.mode = mode;
    }

    @Override
    protected void record(final String sig, final Consumer<MethodVisitor> replay) {
        // Streaming in SWAP mode: the swap needs no lookbehind, so it never buffers (see the
        // one-buffering-mutator-per-run constraint in RemoveCallBase).
        if (mode == Mode.SWAP) {
            replay.accept(delegate);
            return;
        }
        super.record(sig, replay);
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
    public void visitFieldInsn(final int opcode, final String owner, final String name,
            final String desc) {
        last = "field " + owner + "." + name + ":" + desc;
        final boolean site = opcode == Opcodes.PUTFIELD;
        final int valueSlots = Type.getType(desc).getSize();
        final boolean isFinal = site && FieldFinality.isFinal(owner, name);

        if (site && mode == Mode.SWAP && shapeKnown && !unknown) {
            final MutationIdentifier id = context.registerMutation(factory, describe(name, isFinal));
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

        if (site && mode == Mode.STRICT && shapeKnown && !unknown) {
            // Deleting the value's instructions only breaks the method if a jump can enter the range
            // midway; the object reference (pushed earlier) is kept and popped at emission.
            final int from = argStart(eventIndex, valueSlots);
            if (from < 0 || jumpsInto(from, eventIndex)) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the value of the write to %s spans a jump target, so"
                                + " deleting it would break the method; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName(), name));
                return;
            }
            if (sharedValueStart(from) || containsNestedWrite(from, eventIndex)) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the value of the write to %s is shared by a chained"
                                + " assignment, so deleting it would break the sibling write;"
                                + " the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName(), name));
                return;
            }
            final MutationIdentifier id = context.registerMutation(factory, describe(name, isFinal));
            sites.add(new Site(eventIndex, context.shouldMutate(id), valueSlots, isFinal, owner, name,
                    desc));
        }
    }

    private String describe(final String fieldName, final boolean isFinal) {
        return isFinal
                ? "replaced the value written to " + fieldName + " with its default"
                : "removed the write to " + fieldName;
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
     * instruction. That happens in a chained assignment ({@code this.x = this.y = v}), where javac
     * shares the one value across both writes with a {@code DUP_X1}/{@code DUP2_X1}; the shuffle sits
     * at the value's floor depth, so the depth-based walk returns it as the "start". Deleting from
     * there leaves the shared value to corrupt the sibling write.
     */
    private boolean sharedValueStart(final int from) {
        return isShuffle(events.get(from).sig);
    }

    /**
     * True when the value expression itself writes a field — the outer write of a chained assignment
     * ({@code this.x = this.y = v}) or a nested assignment. Deleting the value would also delete the
     * nested write, which is a separate mutation site, so the site is refused instead.
     */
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

    private static final class Site {
        private final int event;
        private final boolean mutate;
        private final int valueSlots;
        private final boolean isFinal;
        private final String owner;
        private final String name;
        private final String desc;

        Site(final int event, final boolean mutate, final int valueSlots, final boolean isFinal,
                final String owner, final String name, final String desc) {
            this.event = event;
            this.mutate = mutate;
            this.valueSlots = valueSlots;
            this.isFinal = isFinal;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
        }
    }

    private void emit() {
        if (!shapeKnown) {
            warnSkipped();
            replayAll();
            return;
        }

        final Map<Integer, Site> byEvent = new HashMap<>();
        for (final Site site : sites) {
            if (site.mutate) {
                byEvent.put(site.event, site);
            }
        }

        // Delete the value's instructions; the object reference (pushed before the value) stays and
        // is discarded by a POP emitted in place of the write.
        final java.util.Set<Integer> deleted = new java.util.HashSet<>();
        for (final Map.Entry<Integer, Site> entry : byEvent.entrySet()) {
            final int index = entry.getKey();
            final int from = argStart(index, entry.getValue().valueSlots);
            if (from < 0) {
                continue;
            }
            for (int j = from; j < index; j++) {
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
            if (byEvent.containsKey(i)) {
                final Site site = byEvent.get(i);
                if (site.isFinal) {
                    // A final field cannot be left unassigned: the value's instructions are already
                    // deleted, so push the default and write it — the field holds the wrong value.
                    pushDefault(site.desc);
                    delegate.visitFieldInsn(Opcodes.PUTFIELD, site.owner, site.name, site.desc);
                } else {
                    // The write itself becomes a POP: the object reference is still on the stack and
                    // is discarded, leaving the field untouched and the stack balanced.
                    delegate.visitInsn(Opcodes.POP);
                }
                continue;
            }
            events.get(i).replay.accept(delegate);
        }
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
