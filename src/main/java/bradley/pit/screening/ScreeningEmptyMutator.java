/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.screening;

import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;
import org.pitest.reloc.asm.Type;

/**
 * Screening mutation of a method whose return type's empty instance is the convention ({@code String},
 * collections, {@code Optional}, {@code Stream}, and the reactive {@code Mono}/{@code Flux}/
 * {@code Maybe}/{@code Flowable}): the body returns that empty instance, not null.
 */
// "empty"/"of" are JVM method names (each invokes a different class's same-named factory), not
// magic strings to dedupe.
@SuppressWarnings("PMD.AvoidDuplicateLiterals")
public final class ScreeningEmptyMutator extends ScreeningMutatorFactory {

    public static final String ID = "bradley.SCREENING_EMPTY";

    public ScreeningEmptyMutator() {
        super(ID, "replaced the entire body with an empty value");
    }

    @Override
    boolean matches(final MethodInfo methodInfo) {
        return sliceOf(methodInfo.getReturnType()) == Slice.EMPTY;
    }

    @Override
    void emitConstant(final Type returnType, final MethodVisitor mv) {
        empty(returnType.getInternalName(), mv);
    }

    private static void empty(final String internalName, final MethodVisitor mv) {
        switch (internalName) {
            case "java/lang/String":
                mv.visitLdcInsn("");
                break;
            case "java/util/Collection":
            case "java/util/List":
                invoke(mv, "java/util/List", "of", "()Ljava/util/List;", true);
                break;
            case "java/util/Set":
                invoke(mv, "java/util/Set", "of", "()Ljava/util/Set;", true);
                break;
            case "java/util/Map":
                invoke(mv, "java/util/Map", "of", "()Ljava/util/Map;", true);
                break;
            case "java/util/Optional":
                invoke(mv, "java/util/Optional", "empty", "()Ljava/util/Optional;", false);
                break;
            case "java/util/OptionalInt":
                invoke(mv, "java/util/OptionalInt", "empty", "()Ljava/util/OptionalInt;", false);
                break;
            case "java/util/OptionalLong":
                invoke(mv, "java/util/OptionalLong", "empty", "()Ljava/util/OptionalLong;", false);
                break;
            case "java/util/OptionalDouble":
                invoke(mv, "java/util/OptionalDouble", "empty", "()Ljava/util/OptionalDouble;", false);
                break;
            case "java/util/stream/Stream":
                invoke(mv, "java/util/stream/Stream", "empty", "()Ljava/util/stream/Stream;", true);
                break;
            case "reactor/core/publisher/Mono":
                invoke(mv, "reactor/core/publisher/Mono", "empty", "()Lreactor/core/publisher/Mono;", false);
                break;
            case "reactor/core/publisher/Flux":
                invoke(mv, "reactor/core/publisher/Flux", "empty", "()Lreactor/core/publisher/Flux;", false);
                break;
            case "io/reactivex/rxjava3/core/Maybe":
                invoke(mv, "io/reactivex/rxjava3/core/Maybe", "empty",
                        "()Lio/reactivex/rxjava3/core/Maybe;", false);
                break;
            case "io/reactivex/rxjava3/core/Flowable":
                invoke(mv, "io/reactivex/rxjava3/core/Flowable", "empty",
                        "()Lio/reactivex/rxjava3/core/Flowable;", false);
                break;
            default:
                throw new IllegalStateException("not an empty-convention type: " + internalName);
        }
    }

    private static void invoke(final MethodVisitor mv, final String owner, final String name,
            final String descriptor, final boolean isInterface) {
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, owner, name, descriptor, isInterface);
    }
}
