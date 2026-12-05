/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.frame;

import java.util.ArrayList;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import org.jspecify.annotations.Nullable;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.Label;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Shared buffered body of the two P2.9 operators (REMOVE_LAST_VARARG / ADD_LAST_VARARG): locate a
 * call whose last argument is an inline trailing array literal (a length constant immediately before
 * an {@code anewarray}/{@code newarray}, then one store block per element), then rewrite the length
 * constant and drop ({@link Direction#REMOVE}) or duplicate ({@link Direction#ADD}) the last element's
 * store block. Both rewrites are frame-neutral, so no frame adjustment is needed. Contract:
 * {@code docs/contracts/P2.9.md}.
 */
public final class VarargMutatorBase extends AbstractFrameMutator {

    /** The direction of the count perturbation. */
    public enum Direction { REMOVE, ADD }

    private static final Logger LOG = Logger.getLogger("bradley.pit.vararg");

    private final Direction direction;
    private final List<Site> sites = new ArrayList<>();

    public VarargMutatorBase(final MethodMutatorFactory factory, final MutationContext context,
            final MethodInfo methodInfo, final MethodVisitor delegate, final Direction direction) {
        super(factory, context, methodInfo, delegate);
        this.direction = direction;
    }

    @Override
    public void visitCode() {
        record("code", MethodVisitor::visitCode);
    }

    @Override
    public void visitMethodInsn(final int opcode, final String owner, final String name,
            final String desc, final boolean itf) {
        record("M" + opcode + ":" + owner + "." + name + ":" + desc,
                mv -> mv.visitMethodInsn(opcode, owner, name, desc, itf));
        simulateInvoke(opcode, desc);
        if (!shapeKnown || unknown || !isCall(opcode)) {
            return;
        }
        final Site site = detect(events.size() - 1, desc);
        if (null == site) {
            return;
        }
        final MutationIdentifier id = context.registerMutation(factory, factory.description());
        site.mutate = context.shouldMutate(id);
        sites.add(site);
    }

    @Override
    public void visitMaxs(final int maxStack, final int maxLocals) {
        this.maxStack = maxStack;
        this.maxLocals = maxLocals;
    }

    @Override
    public void visitEnd() {
        emit();
        delegate.visitMaxs(maxStack, maxLocals);
        delegate.visitEnd();
    }

    private static boolean isCall(final int opcode) {
        return opcode == Opcodes.INVOKESTATIC || opcode == Opcodes.INVOKEVIRTUAL
                || opcode == Opcodes.INVOKEINTERFACE || opcode == Opcodes.INVOKESPECIAL;
    }

    @Nullable
    private Site detect(final int callIdx, final String desc) {
        final Type[] args = Type.getArgumentTypes(desc);
        if (args.length == 0 || args[args.length - 1].getSort() != Type.ARRAY) {
            return null;
        }
        final int lenIdx = argStart(callIdx, 1);
        if (lenIdx < 0) {
            return null;
        }
        final Integer n = lengthValue(events.get(lenIdx));
        if (null == n) {
            return null;
        }
        final int arrayIdx = nextInstruction(lenIdx, callIdx);
        if (arrayIdx < 0 || !isArrayNew(events.get(arrayIdx)) || arrayOfArrays(events.get(arrayIdx))) {
            return null;
        }
        if (hasJumpTarget(arrayIdx, callIdx)) {
            diagnostic("control flow crosses the array construction");
            return null;
        }
        final List<Block> blocks = parseBlocks(arrayIdx, callIdx);
        if (blocks.isEmpty()) {
            if (hasNestedArray(arrayIdx, callIdx)) {
                diagnostic("a nested inline array element is not this operator");
            }
            return null;
        }
        if (blocks.size() != n) {
            diagnostic("the length constant does not match the number of element stores");
            return null;
        }
        final Block last = blocks.get(blocks.size() - 1);
        if (!onlyChecksBetween(last.storeIdx, callIdx)) {
            return null;
        }
        return new Site(lenIdx, direction == Direction.REMOVE ? n - 1 : n + 1, n, last);
    }

    private List<Block> parseBlocks(final int arrayIdx, final int callIdx) {
        final int base = events.get(arrayIdx).depthBefore;
        final List<Block> blocks = new ArrayList<>();
        int i = arrayIdx;
        while (true) {
            i = nextInstruction(i, callIdx);
            if (i < 0) {
                break;
            }
            if (isCheckCast(events.get(i))) {
                break;  // an up-cast before the call ends the store blocks (O16)
            }
            if (!isDup(events.get(i)) || events.get(i).depthBefore != base) {
                return new ArrayList<>();
            }
            final int indexIdx = nextInstruction(i, callIdx);
            if (indexIdx < 0 || lengthValue(events.get(indexIdx)) == null) {
                return new ArrayList<>();
            }
            int storeIdx = -1;
            int valueSize = 0;
            for (int c = nextInstruction(indexIdx, callIdx); c >= 0; c = nextInstruction(c, callIdx)) {
                final int vs = storeValueSize(events.get(c));
                if (vs > 0) {
                    storeIdx = c;
                    valueSize = vs;
                    break;
                }
            }
            if (storeIdx < 0 || events.get(storeIdx).depthBefore != base + 2 + valueSize) {
                return new ArrayList<>();
            }
            blocks.add(new Block(i, indexIdx, storeIdx, insnOpcode(events.get(storeIdx))));
            i = storeIdx;
        }
        return blocks;
    }

    private void emit() {
        if (!shapeKnown) {
            warnSkipped();
            replayAll();
            return;
        }
        final Map<Integer, Integer> newLens = new HashMap<>();
        final Set<Integer> deleted = new HashSet<>();
        final Map<Integer, Site> appends = new HashMap<>();
        for (final Site site : sites) {
            if (!site.mutate) {
                continue;
            }
            newLens.put(site.lenIdx, site.newLen);
            if (direction == Direction.REMOVE) {
                for (int j = site.last.dupIdx; j <= site.last.storeIdx; j++) {
                    deleted.add(j);
                }
            } else {
                appends.put(site.last.storeIdx, site);
            }
        }
        for (int i = 0; i < events.size(); i++) {
            if (deleted.contains(i)) {
                continue;
            }
            final Integer newLen = newLens.get(i);
            if (newLen != null) {
                delegate.visitLdcInsn(newLen);
            } else {
                events.get(i).replay.accept(delegate);
            }
            final Site append = appends.get(i);
            if (append != null) {
                emitAppend(append);
            }
        }
    }

    private void emitAppend(final Site site) {
        delegate.visitInsn(Opcodes.DUP);
        delegate.visitLdcInsn(site.newIndex);
        for (int i = site.last.valueStart; i <= site.last.valueEnd; i++) {
            events.get(i).replay.accept(delegate);
        }
        delegate.visitInsn(site.last.storeOpcode);
    }

    private static final class Block {
        final int dupIdx;
        final int valueStart;
        final int valueEnd;
        final int storeIdx;
        final int storeOpcode;

        Block(final int dupIdx, final int indexIdx, final int storeIdx, final int storeOpcode) {
            this.dupIdx = dupIdx;
            this.valueStart = indexIdx + 1;
            this.valueEnd = storeIdx - 1;
            this.storeIdx = storeIdx;
            this.storeOpcode = storeOpcode;
        }
    }

    private static final class Site {
        final int lenIdx;
        final int newLen;
        final int newIndex;
        final Block last;
        boolean mutate;

        Site(final int lenIdx, final int newLen, final int newIndex, final Block last) {
            this.lenIdx = lenIdx;
            this.newLen = newLen;
            this.newIndex = newIndex;
            this.last = last;
        }
    }

    private int nextInstruction(final int from, final int limit) {
        for (int i = from + 1; i < limit; i++) {
            if (isInstruction(events.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isInstruction(final Ev ev) {
        final String s = ev.sig;
        return !("code".equals(s) || "label".equals(s) || "frame".equals(s)
                || "trycatch".equals(s) || s.startsWith("line:") || s.startsWith("local:"));
    }

    private static boolean isDup(final Ev ev) {
        return insnOpcode(ev) == Opcodes.DUP;
    }

    private static boolean isArrayNew(final Ev ev) {
        return ev.sig.startsWith("T" + Opcodes.ANEWARRAY + ":")
                || ev.sig.startsWith("II" + Opcodes.NEWARRAY + ":");
    }

    private static boolean arrayOfArrays(final Ev ev) {
        final String s = ev.sig;
        return s.startsWith("T" + Opcodes.ANEWARRAY + ":")
                && s.substring(s.indexOf(':') + 1).startsWith("[");
    }

    private static int insnOpcode(final Ev ev) {
        final String s = ev.sig;
        if (s.length() < 2 || s.charAt(0) != 'I' || !Character.isDigit(s.charAt(1))) {
            return -1;
        }
        int i = 1;
        while (i < s.length() && Character.isDigit(s.charAt(i))) {
            i++;
        }
        return Integer.parseInt(s.substring(1, i));
    }

    private static int storeValueSize(final Ev ev) {
        switch (insnOpcode(ev)) {
            case Opcodes.LASTORE: case Opcodes.DASTORE:
                return 2;
            case Opcodes.IASTORE: case Opcodes.FASTORE: case Opcodes.AASTORE:
            case Opcodes.BASTORE: case Opcodes.CASTORE: case Opcodes.SASTORE:
                return 1;
            default:
                return 0;
        }
    }

    @Nullable
    private static Integer lengthValue(final Ev ev) {
        final int op = insnOpcode(ev);
        if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) {
            return op - Opcodes.ICONST_0;
        }
        final String s = ev.sig;
        if (s.startsWith("II" + Opcodes.BIPUSH + ":") || s.startsWith("II" + Opcodes.SIPUSH + ":")) {
            return Integer.valueOf(s.substring(s.indexOf(':') + 1));
        }
        if (s.startsWith("L:")) {
            try {
                return Integer.valueOf(s.substring(2));
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    private boolean hasJumpTarget(final int from, final int to) {
        for (int i = from + 1; i < to; i++) {
            final Label label = events.get(i).label;
            if (label != null && (jumpTargets.contains(label) || handlers.contains(label))) {
                return true;
            }
        }
        return false;
    }

    private boolean onlyChecksBetween(final int from, final int to) {
        for (int i = from + 1; i < to; i++) {
            final Ev ev = events.get(i);
            if (isInstruction(ev) && !isCheckCast(ev)) {
                return false;
            }
        }
        return true;
    }

    private static boolean isCheckCast(final Ev ev) {
        return ev.sig.startsWith("T" + Opcodes.CHECKCAST + ":");
    }

    private boolean hasNestedArray(final int from, final int to) {
        for (int i = from + 1; i < to; i++) {
            if (isArrayNew(events.get(i))) {
                return true;
            }
        }
        return false;
    }

    private void diagnostic(final String reason) {
        LOG.warning(String.format(Locale.ROOT,
                "bradley.pit: %s.%s — %s; the trailing-array shape cannot be established, no mutant",
                context.getClassInfo().getName(), methodInfo.getName(), reason));
    }

    private void warnSkipped() {
        LOG.warning(String.format(Locale.ROOT,
                "bradley.pit: skipping %s.%s — %s; no mutants from this method",
                context.getClassInfo().getName(), methodInfo.getName(),
                null == why ? "the stack shape could not be established" : why));
    }
}
