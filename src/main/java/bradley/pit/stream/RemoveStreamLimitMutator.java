/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.limit} stage, discarding the bound and leaving the receiver. */
public final class RemoveStreamLimitMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_LIMIT";

    public RemoveStreamLimitMutator() {
        super(ID, StreamStage.LIMIT, RemoveCallBase.Mode.SWAP);
    }
}
