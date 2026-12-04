/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/** Removes a {@code Stream.sorted} stage, deleting the comparator expression too. */
public final class StrictRemoveStreamSortedMutator extends RemovalMutatorFactory {

    public static final String ID = "bradley.REMOVE_STREAM_SORTED_STRICT";

    public StrictRemoveStreamSortedMutator() {
        super(ID, StreamStage.SORTED, RemoveCallBase.Mode.STRICT);
    }
}
