/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.env;

import java.util.List;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/** A current-time call returns the epoch boundary (1970-01-01T00:00:00Z), type-correct per call. */
@SuppressWarnings("PMD.AvoidDuplicateLiterals") // owner/name/desc are JVM identifiers, not magic strings
public final class ClockEpochMutator extends EnvironmentMutatorFactory {

    public static final String ID = "bradley.CLOCK_EPOCH";

    private static final List<Site> SITES = List.of(
            staticCall("java/lang/System", "currentTimeMillis", "()J",
                    mv -> mv.visitInsn(Opcodes.LCONST_0)),
            staticCall("java/lang/System", "nanoTime", "()J",
                    mv -> mv.visitInsn(Opcodes.LCONST_0)),
            staticCall("java/time/Instant", "now", "()Ljava/time/Instant;",
                    mv -> mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/Instant", "EPOCH",
                            "Ljava/time/Instant;")),
            staticCall("java/time/LocalDate", "now", "()Ljava/time/LocalDate;",
                    mv -> {
                        mv.visitInsn(Opcodes.LCONST_0);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/LocalDate", "ofEpochDay",
                                "(J)Ljava/time/LocalDate;", false);
                    }),
            staticCall("java/time/LocalTime", "now", "()Ljava/time/LocalTime;",
                    mv -> {
                        mv.visitInsn(Opcodes.LCONST_0);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/LocalTime", "ofNanoOfDay",
                                "(J)Ljava/time/LocalTime;", false);
                    }),
            staticCall("java/time/LocalDateTime", "now", "()Ljava/time/LocalDateTime;",
                    mv -> {
                        mv.visitInsn(Opcodes.LCONST_0);
                        mv.visitInsn(Opcodes.ICONST_0); // nanoOfSecond is an int, not a long
                        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/ZoneOffset", "UTC",
                                "Ljava/time/ZoneOffset;");
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/LocalDateTime",
                                "ofEpochSecond", "(JILjava/time/ZoneOffset;)Ljava/time/LocalDateTime;",
                                false);
                    }),
            staticCall("java/time/OffsetDateTime", "now", "()Ljava/time/OffsetDateTime;",
                    mv -> emitEpochInstant(mv, "java/time/OffsetDateTime",
                            "Ljava/time/OffsetDateTime;")),
            staticCall("java/time/OffsetTime", "now", "()Ljava/time/OffsetTime;",
                    mv -> emitEpochInstant(mv, "java/time/OffsetTime", "Ljava/time/OffsetTime;")),
            staticCall("java/time/ZonedDateTime", "now", "()Ljava/time/ZonedDateTime;",
                    mv -> emitEpochInstant(mv, "java/time/ZonedDateTime",
                            "Ljava/time/ZonedDateTime;")),
            staticCall("java/time/Year", "now", "()Ljava/time/Year;",
                    mv -> {
                        mv.visitIntInsn(Opcodes.SIPUSH, 1970);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/Year", "of",
                                "(I)Ljava/time/Year;", false);
                    }),
            staticCall("java/time/YearMonth", "now", "()Ljava/time/YearMonth;",
                    mv -> {
                        mv.visitIntInsn(Opcodes.SIPUSH, 1970);
                        mv.visitInsn(Opcodes.ICONST_1);
                        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/YearMonth", "of",
                                "(II)Ljava/time/YearMonth;", false);
                    }),
            staticCall("java/time/Clock", "systemUTC", "()Ljava/time/Clock;",
                    ClockEpochMutator::emitFixedEpochClock),
            staticCall("java/time/Clock", "systemDefaultZone", "()Ljava/time/Clock;",
                    ClockEpochMutator::emitFixedEpochClock),
            constructorCall("java/util/Date", "()V",
                    mv -> {
                        discardUninitialisedRefs(mv);
                        emitEpochDate(mv);
                    }),
            constructorCall("java/util/Date", "(J)V",
                    mv -> {
                        mv.visitInsn(Opcodes.POP2); // the long arg sits above the NEW/DUP refs
                        discardUninitialisedRefs(mv);
                        emitEpochDate(mv);
                    }),
            staticCall("java/util/Calendar", "getInstance", "()Ljava/util/Calendar;",
                    ClockEpochMutator::emitEpochCalendar),
            constructorCall("java/util/GregorianCalendar", "()V",
                    mv -> {
                        discardUninitialisedRefs(mv);
                        emitEpochCalendar(mv);
                    }));

    public ClockEpochMutator() {
        super(ID, "replaced the current time with the epoch", SITES);
    }

    /** {@code getstatic Instant.EPOCH; getstatic ZoneOffset.UTC; invokestatic <owner>.ofInstant}. */
    private static void emitEpochInstant(final MethodVisitor mv, final String owner,
            final String retDesc) {
        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/Instant", "EPOCH", "Ljava/time/Instant;");
        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/ZoneOffset", "UTC",
                "Ljava/time/ZoneOffset;");
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, owner, "ofInstant",
                "(Ljava/time/Instant;Ljava/time/ZoneId;)" + retDesc, false);
    }

    /** {@code Clock.fixed(Instant.EPOCH, ZoneOffset.UTC)}. */
    private static void emitFixedEpochClock(final MethodVisitor mv) {
        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/Instant", "EPOCH", "Ljava/time/Instant;");
        mv.visitFieldInsn(Opcodes.GETSTATIC, "java/time/ZoneOffset", "UTC",
                "Ljava/time/ZoneOffset;");
        mv.visitMethodInsn(Opcodes.INVOKESTATIC, "java/time/Clock", "fixed",
                "(Ljava/time/Instant;Ljava/time/ZoneId;)Ljava/time/Clock;", false);
    }

    /** {@code new Date(0L)}. */
    private static void emitEpochDate(final MethodVisitor mv) {
        mv.visitTypeInsn(Opcodes.NEW, "java/util/Date");
        mv.visitInsn(Opcodes.DUP);
        mv.visitInsn(Opcodes.LCONST_0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/Date", "<init>", "(J)V", false);
    }

    /** {@code new GregorianCalendar(1970, 0, 1)} — epoch day, midnight, default zone. */
    private static void emitEpochCalendar(final MethodVisitor mv) {
        mv.visitTypeInsn(Opcodes.NEW, "java/util/GregorianCalendar");
        mv.visitInsn(Opcodes.DUP);
        mv.visitIntInsn(Opcodes.SIPUSH, 1970);
        mv.visitInsn(Opcodes.ICONST_0);
        mv.visitInsn(Opcodes.ICONST_1);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/util/GregorianCalendar", "<init>",
                "(III)V", false);
    }

    /** Pops the two uninitialised refs javac's {@code NEW}/{@code DUP} left on the stack. */
    private static void discardUninitialisedRefs(final MethodVisitor mv) {
        mv.visitInsn(Opcodes.POP);
        mv.visitInsn(Opcodes.POP);
    }
}
