/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/**
 * Removes a {@code Stream.filter} stage by discarding its argument and leaving the receiver.
 *
 * <p>Frame-neutral by construction: discarding the argument leaves the same single value on top, so
 * no stack shape has to be modelled to make the mutant legal. The predicate is built but never
 * invoked; the expression that <em>builds</em> it still runs. That difference is deliberate and is
 * why {@link StrictRemoveStreamFilterMutator} exists as a separate operator rather than a flag.
 */
public final class RemoveStreamFilterMutator extends RemovalMutatorFactory {

    /** The id a user writes in {@code mutators=}. */
    public static final String ID = "bradley.REMOVE_STREAM_FILTER";

    public RemoveStreamFilterMutator() {
        super(ID, StreamStage.FILTER, RemoveCallBase.Mode.SWAP);
    }
}
