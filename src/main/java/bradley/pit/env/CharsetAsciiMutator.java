/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import org.pitest.reloc.asm.Opcodes;

/** {@code Charset.defaultCharset()} returns {@code US-ASCII}. */
public final class CharsetAsciiMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CHARSET_ASCII";

    private static final List<Site> SITES = List.of(
            staticCall("java/nio/charset/Charset", "defaultCharset",
                    "()Ljava/nio/charset/Charset;",
                    mv -> mv.visitFieldInsn(Opcodes.GETSTATIC,
                            "java/nio/charset/StandardCharsets", "US_ASCII",
                            "Ljava/nio/charset/Charset;")));

    public CharsetAsciiMutator() {
        super(ID, "replaced the default charset with US-ASCII", SITES);
    }
}
