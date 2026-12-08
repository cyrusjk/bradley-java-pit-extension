/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.reactive.akka;

import java.util.Locale;
import java.util.function.Consumer;
import java.util.logging.Logger;

import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

import bradley.pit.frame.AbstractFrameMutator;

/**
 * Swaps {@code flatMapConcat(Function)} ⇄ {@code flatMapMerge(int, Function)} on Akka Streams
 * {@code Source}/{@code Flow} — an arity-changing swap. See {@code docs/contracts/P2.12.md}.
 */
public final class SwapMapAkkaMutator implements MethodMutatorFactory {

    public static final String ID = "bradley.SWAP_MAP_AKKA";

    private static final String SOURCE = "akka/stream/javadsl/Source";
    private static final String FLOW = "akka/stream/javadsl/Flow";
    private static final String CONCAT_SRC = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String MERGE_SRC = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Source;";
    private static final String CONCAT_FLOW = "(Lakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";
    private static final String MERGE_FLOW = "(ILakka/japi/function/Function;)Lakka/stream/javadsl/Flow;";

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new SwapMapAkkaVisitor(this, context, methodInfo, methodVisitor);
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
        return "swapped an Akka Streams flattening combinator (flatMapConcat/flatMapMerge) for the other";
    }

    /** +1 to insert the leading {@code int} (concat→merge), -1 to drop it (merge→concat), 0 to skip. */
    private static int direction(final int opcode, final String owner, final String name,
            final String desc) {
        if (opcode != Opcodes.INVOKEVIRTUAL) {
            return 0;
        }
        final boolean src = SOURCE.equals(owner);
        final boolean flw = FLOW.equals(owner);
        if (!src && !flw) {
            return 0;
        }
        if ("flatMapConcat".equals(name)) {
            return (src && CONCAT_SRC.equals(desc)) || (flw && CONCAT_FLOW.equals(desc)) ? 1 : 0;
        }
        if ("flatMapMerge".equals(name)) {
            return (src && MERGE_SRC.equals(desc)) || (flw && MERGE_FLOW.equals(desc)) ? -1 : 0;
        }
        return 0;
    }

    private static String mergeDesc(final String owner) {
        return SOURCE.equals(owner) ? MERGE_SRC : MERGE_FLOW;
    }

    private static String concatDesc(final String owner) {
        return SOURCE.equals(owner) ? CONCAT_SRC : CONCAT_FLOW;
    }

    /**
     * Streams with a bounded window: locates the leading {@code int} argument's extent to insert or
     * drop it, then flushes inline at the site, never buffering the whole method.
     */
    private static final class SwapMapAkkaVisitor extends AbstractFrameMutator {

        private static final Logger LOG = Logger.getLogger("bradley.pit.reactive.akka");

        /** Upper bound on the argument window held before it must flush. */
        private static final int WINDOW = 256;

        private boolean needsExtraSlot;

        SwapMapAkkaVisitor(final MethodMutatorFactory factory, final MutationContext context,
                final MethodInfo methodInfo, final MethodVisitor delegate) {
            super(factory, context, methodInfo, delegate);
        }

        @Override
        protected void record(final String sig, final Consumer<MethodVisitor> replay) {
            recordBounded(sig, replay, WINDOW);
        }

        @Override
        public void visitCode() {
            record("code", MethodVisitor::visitCode);
        }

        @Override
        public void visitMaxs(final int maxStack, final int maxLocals) {
            this.maxStack = maxStack;
            this.maxLocals = maxLocals;
        }

        @Override
        public void visitEnd() {
            flushWindow();
            // The insert direction pushes one extra slot at its site's peak.
            delegate.visitMaxs(needsExtraSlot ? maxStack + 1 : maxStack, maxLocals);
            delegate.visitEnd();
        }

        @Override
        public void visitMethodInsn(final int opcode, final String owner, final String name,
                final String desc, final boolean itf) {
            last = "invoke " + owner + "." + name + desc;
            record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                    mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
            final int eventIndex = events.size() - 1;
            simulateInvoke(opcode, desc);

            final int dir = direction(opcode, owner, name, desc);
            if (dir == 0 || !shapeKnown || unknown) {
                return;
            }
            // The Function is the trailing single-slot argument; the int is the single slot below it.
            final int funcStart = argStart(eventIndex, 1);
            if (funcStart < 0) {
                return;
            }
            final int intStart = dir < 0 ? argStart(eventIndex, 2) : -1;
            if (dir < 0 && (intStart < 0 || jumpsInto(intStart, funcStart))) {
                LOG.warning(String.format(Locale.ROOT,
                        "bradley.pit: %s.%s — the parallelism argument spans a jump target, so it"
                                + " cannot be dropped cleanly; the site is left unmutated",
                        context.getClassInfo().getName(), methodInfo.getName()));
                flushWindow();
                return;
            }
            final String newName = dir > 0 ? "flatMapMerge" : "flatMapConcat";
            final String newDesc = dir > 0 ? mergeDesc(owner) : concatDesc(owner);
            final MutationIdentifier id = context.registerMutation(factory,
                    "swapped " + name + " for " + newName);
            if (context.shouldMutate(id)) {
                emitMutated(eventIndex, dir, intStart, funcStart, owner, newName, newDesc);
            } else {
                flushWindow();
            }
        }

        /** Emit up to the int/Function, drop or insert the int, then emit the Function and rewrite the call. */
        private void emitMutated(final int event, final int dir, final int intStart,
                final int funcStart, final String owner, final String newName,
                final String newDesc) {
            final int emitTo = dir < 0 ? intStart : funcStart;
            for (int i = 0; i < emitTo; i++) {
                replayOne(i);
            }
            if (dir < 0) {
                // Delete only the int's instructions; the Function (from funcStart) stays.
                for (int i = intStart; i < funcStart; i++) {
                    if (null != labelOf(i)) {
                        replayOne(i);
                    }
                }
            } else {
                delegate.visitInsn(Opcodes.ICONST_1);
                needsExtraSlot = true;
            }
            for (int i = funcStart; i < event; i++) {
                replayOne(i);
            }
            delegate.visitMethodInsn(Opcodes.INVOKEVIRTUAL, owner, newName, newDesc, false);
            events.subList(0, event + 1).clear();
        }

        private boolean jumpsInto(final int from, final int to) {
            for (int j = from; j < to; j++) {
                final Label label = labelOf(j);
                if (label != null && (jumpTargets.contains(label) || handlers.contains(label))) {
                    return true;
                }
            }
            return false;
        }
    }
}
