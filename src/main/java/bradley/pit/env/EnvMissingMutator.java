/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

/** {@code System.getenv(...)} returns the "unset" value: {@code null} keyed, an empty map whole. */
public final class EnvMissingMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.ENV_MISSING";

    public EnvMissingMutator() {
        super(ID, "replaced the environment read with 'unset'");
    }
}
