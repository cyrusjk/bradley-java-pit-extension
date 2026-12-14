/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationIdentifier;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationContext;

/**
 * A self-counted mutation index for streaming (non-buffering) mutators. PIT's shared instruction
 * index is incremented by the outermost visitor, so a buffering mutator upstream of a streaming one
 * inflates it and the streaming mutator registers at the wrong index; a self-counted index is the
 * same in {@code findMutations} and {@code getMutation} regardless of what sits upstream. Each
 * {@link #register} reserves the next index, so a site that emits two mutants (a two-way swap) is
 * just two calls.
 */
public final class ChainIndex {

    private final MutationContext context;
    private final MethodMutatorFactory factory;
    private final Location location;
    private int index;

    public ChainIndex(final MutationContext context, final MethodMutatorFactory factory,
            final MethodInfo methodInfo) {
        this.context = context;
        this.factory = factory;
        this.location = Location.location(
                ClassName.fromString(context.getClassInfo().getName()),
                methodInfo.getName(),
                methodInfo.getMethodDescriptor());
    }

    /** Register a mutation at the next self-counted index, returning its identifier. */
    public MutationIdentifier register(final String description) {
        final MutationIdentifier id = reserve();
        commit(id, description);
        return id;
    }

    /**
     * Reserve the next self-counted identifier without registering it. Lets a mutator that must
     * register only after the inner mutators have (at {@code visitEnd}) fix the shared position
     * first and still hand {@link #commit} a stable identifier.
     */
    public MutationIdentifier reserve() {
        index++;
        return new MutationIdentifier(location, index, factory.getGloballyUniqueId());
    }

    /** Register a previously {@link #reserve}d identifier. */
    public void commit(final MutationIdentifier id, final String description) {
        context.registerMutation(id, description);
    }
}
