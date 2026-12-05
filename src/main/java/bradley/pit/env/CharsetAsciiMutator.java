/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

/** {@code Charset.defaultCharset()} returns {@code US-ASCII}. */
public final class CharsetAsciiMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CHARSET_ASCII";

    public CharsetAsciiMutator() {
        super(ID, "replaced the default charset with US-ASCII");
    }
}
