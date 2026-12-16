/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import java.util.function.Consumer;
import org.jspecify.annotations.Nullable;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Common body of the environment-mutation factories: one id, selectable via {@code mutators=}. Each
 * concrete factory is one environment dimension (clock, locale, charset×2, env) and declares its
 * matched call sites as data ({@link #boundary}); the boundary value is the whole of the semantics.
 * The substitution is a fixed, local rewrite whose net stack effect follows from the matched call's
 * descriptor alone (pop its arguments, push the boundary value), so there is no operand-stack
 * simulation and no buffering.
 *
 * <p>Contract: {@code docs/history/contracts/P2.5.md}.
 */
abstract class EnvironmentMutatorFactory implements MethodMutatorFactory {

    private final String id;
    private final String description;
    private final List<Site> sites;

    EnvironmentMutatorFactory(final String id, final String description, final List<Site> sites) {
        this.id = id;
        this.description = description;
        this.sites = sites;
    }

    @Override
    public MethodVisitor create(final MutationContext context, final MethodInfo methodInfo,
            final MethodVisitor methodVisitor) {
        return new EnvironmentVisitor(this, context, methodInfo, methodVisitor);
    }

    @Override
    public String getGloballyUniqueId() {
        return id;
    }

    @Override
    public String getName() {
        return id;
    }

    @Override
    public String description() {
        return description;
    }

    /** The boundary emitter for a matched call, or {@code null} if the call is not a site. */
    @Nullable
    final Consumer<MethodVisitor> boundary(final int opcode, final String owner, final String name,
            final String desc) {
        for (final Site site : sites) {
            if (site.matches(opcode, owner, name, desc)) {
                return site.getEmitter();
            }
        }
        return null;
    }

    /** A matched call site and the boundary bytecode to substitute for it. */
    protected static final class Site {

        private final int opcode;
        private final String owner;
        private final String name;
        private final String desc;
        private final Consumer<MethodVisitor> emitter;

        Site(final int opcode, final String owner, final String name, final String desc,
                final Consumer<MethodVisitor> emitter) {
            this.opcode = opcode;
            this.owner = owner;
            this.name = name;
            this.desc = desc;
            this.emitter = emitter;
        }

        boolean matches(final int op, final String o, final String n, final String d) {
            return opcode == op && owner.equals(o) && name.equals(n) && desc.equals(d);
        }

        Consumer<MethodVisitor> getEmitter() {
            return emitter;
        }
    }

    /** A {@code INVOKESTATIC} site. */
    protected static Site staticCall(final String owner, final String name, final String desc,
            final Consumer<MethodVisitor> emitter) {
        return new Site(Opcodes.INVOKESTATIC, owner, name, desc, emitter);
    }

    /** A {@code INVOKESPECIAL} {@code <init>} site (a constructor). */
    protected static Site constructorCall(final String owner, final String desc,
            final Consumer<MethodVisitor> emitter) {
        return new Site(Opcodes.INVOKESPECIAL, owner, "<init>", desc, emitter);
    }
}
