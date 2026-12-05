/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import org.pitest.reloc.asm.Opcodes;

/** {@code System.getenv(...)} returns the "unset" value: {@code null} keyed, an empty map whole. */
public final class EnvMissingMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.ENV_MISSING";

    private static final List<Site> SITES = List.of(
            staticCall("java/lang/System", "getenv", "(Ljava/lang/String;)Ljava/lang/String;",
                    mv -> {
                        mv.visitInsn(Opcodes.POP); // discard the key, then push the unset value
                        mv.visitInsn(Opcodes.ACONST_NULL);
                    }),
            staticCall("java/lang/System", "getenv", "()Ljava/util/Map;",
                    mv -> mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Map", "of",
                            "()Ljava/util/Map;", true)));

    public EnvMissingMutator() {
        super(ID, "replaced the environment read with 'unset'", SITES);
    }
}
