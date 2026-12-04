/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.limit} stage, deleting the bound expression too. */
public final class StrictRemoveStreamLimitMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_LIMIT_STRICT";

    public StrictRemoveStreamLimitMutator() {
        super(ID, StreamStage.LIMIT, RemoveCallBase.Mode.STRICT);
    }
}
