/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

/** {@code Charset.defaultCharset()} returns {@code ISO-8859-1}. */
public final class CharsetIso88591Mutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CHARSET_ISO_8859_1";

    public CharsetIso88591Mutator() {
        super(ID, "replaced the default charset with ISO-8859-1");
    }
}
