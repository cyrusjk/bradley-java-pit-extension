/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.history;

import bradley.pit.identity.MutantAddress;
import bradley.pit.identity.MutantKey;
import java.util.Objects;

/**
 * A mutant's identity (key) plus its navigable location (address) at record time. The key is
 * authoritative for identity; the address is a snapshot that may go stale after a refactor.
 */
public final class MutantRef {

    private final MutantKey key;
    private final MutantAddress address;

    private MutantRef(MutantKey key, MutantAddress address) {
        this.key = key;
        this.address = address;
    }

    public static MutantRef of(MutantKey key, MutantAddress address) {
        return new MutantRef(key, address);
    }

    public MutantKey getKey() {
        return key;
    }

    public MutantAddress getAddress() {
        return address;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof MutantRef)) {
            return false;
        }
        MutantRef that = (MutantRef) other;
        return key.equals(that.key) && address.equals(that.address);
    }

    @Override
    public int hashCode() {
        return Objects.hash(key, address);
    }

    @Override
    public String toString() {
        return key + " @ " + address;
    }
}
