/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.distinct} stage. Zero-argument, so swap and strict coincide. */
public final class RemoveStreamDistinctMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_DISTINCT";

    public RemoveStreamDistinctMutator() {
        super(ID, StreamStage.DISTINCT, RemoveCallBase.Mode.SWAP);
    }
}
