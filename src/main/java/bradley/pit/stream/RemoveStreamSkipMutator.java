/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.skip} stage, discarding the count and leaving the receiver. */
public final class RemoveStreamSkipMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_SKIP";

    public RemoveStreamSkipMutator() {
        super(ID, StreamStage.SKIP, RemoveCallBase.Mode.SWAP);
    }
}
