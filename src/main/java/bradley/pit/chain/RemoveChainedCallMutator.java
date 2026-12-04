/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.chain;

import bradley.pit.frame.RemoveCallBase;

/** Removes an owner-typed call, discarding the argument (if any) and leaving the receiver. */
public final class RemoveChainedCallMutator extends ChainedCallMutatorFactory {

    public static final String ID = "bradley.REMOVE_CHAINED_CALL";

    public RemoveChainedCallMutator() {
        super(ID, RemoveCallBase.Mode.SWAP);
    }
}
