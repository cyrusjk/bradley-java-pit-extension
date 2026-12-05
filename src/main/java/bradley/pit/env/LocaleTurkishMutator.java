/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

/** {@code Locale.getDefault()} returns the Turkish locale {@code tr_TR}. */
public final class LocaleTurkishMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.LOCALE_TURKISH";

    public LocaleTurkishMutator() {
        super(ID, "replaced the default locale with Turkish (tr_TR)");
    }
}
