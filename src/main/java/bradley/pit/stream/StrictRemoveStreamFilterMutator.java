/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stream;

import bradley.pit.frame.RemoveCallBase;

/**
 * Removes a {@code Stream.filter} stage together with the instructions that build its argument.
 *
 * <p>Stricter than {@link RemoveStreamFilterMutator}: a side-effecting argument expression is not
 * evaluated either, which is what "removal" means literally. The cost is real — a site whose
 * argument spans a jump target cannot be deleted cleanly, and is reported as unmutated rather than
 * guessed at.
 */
public final class StrictRemoveStreamFilterMutator extends RemovalMutatorFactory {

    /** The id a user writes in {@code mutators=}. */
    public static final String ID = "bradley.REMOVE_STREAM_FILTER_STRICT";

    public StrictRemoveStreamFilterMutator() {
        super(ID, StreamStage.FILTER, RemoveCallBase.Mode.STRICT);
    }
}
