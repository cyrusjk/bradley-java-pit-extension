/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.sorted} stage, discarding the comparator (if any) and leaving the receiver. */
public final class RemoveStreamSortedMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_SORTED";

    public RemoveStreamSortedMutator() {
        super(ID, StreamStage.SORTED, RemoveCallBase.Mode.SWAP);
    }
}
