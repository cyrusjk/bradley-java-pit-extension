/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.skip} stage, deleting the count expression too. */
public final class StrictRemoveStreamSkipMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_SKIP_STRICT";

    public StrictRemoveStreamSkipMutator() {
        super(ID, StreamStage.SKIP, RemoveCallBase.Mode.STRICT);
    }
}
