/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import org.pitest.reloc.asm.Opcodes;

/** {@code Charset.defaultCharset()} returns {@code ISO-8859-1}. */
public final class CharsetIso88591Mutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CHARSET_ISO_8859_1";

    private static final List<Site> SITES = List.of(
            staticCall("java/nio/charset/Charset", "defaultCharset",
                    "()Ljava/nio/charset/Charset;",
                    mv -> mv.visitFieldInsn(Opcodes.GETSTATIC,
                            "java/nio/charset/StandardCharsets", "ISO_8859_1",
                            "Ljava/nio/charset/Charset;")));

    public CharsetIso88591Mutator() {
        super(ID, "replaced the default charset with ISO-8859-1", SITES);
    }
}
