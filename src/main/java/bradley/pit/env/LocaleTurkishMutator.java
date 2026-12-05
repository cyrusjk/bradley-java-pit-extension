/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import org.pitest.reloc.asm.Opcodes;

/** {@code Locale.getDefault()} returns the Turkish locale {@code tr_TR}. */
public final class LocaleTurkishMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.LOCALE_TURKISH";

    private static final List<Site> SITES = List.of(
            staticCall("java/util/Locale", "getDefault", "()Ljava/util/Locale;",
                    mv -> {
                        mv.visitTypeInsn(Opcodes.NEW, "java/util/Locale");
                        mv.visitInsn(Opcodes.DUP);
                        mv.visitLdcInsn("tr");
                        mv.visitLdcInsn("TR");
                        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/Locale", "<init>",
                                "(Ljava/lang/String;Ljava/lang/String;)V", false);
                    }));

    public LocaleTurkishMutator() {
        super(ID, "replaced the default locale with Turkish (tr_TR)", SITES);
    }
}
