/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.chain;

import bradley.pit.frame.RemoveCallBase;

/** Removes an owner-typed call, deleting the argument expression so it is never evaluated. */
public final class StrictRemoveChainedCallMutator extends ChainedCallMutatorFactory {

    public static final String ID = "bradley.REMOVE_CHAINED_CALL_STRICT";

    public StrictRemoveChainedCallMutator() {
        super(ID, RemoveCallBase.Mode.STRICT);
    }
}
