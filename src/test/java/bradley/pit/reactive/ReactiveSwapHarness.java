/* SPDX-License-Identifier: Apache-2.0 */
package bradley.pit.reactive;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.pitest.classinfo.ClassName;
import org.pitest.mutationtest.engine.Mutant;
import org.pitest.mutationtest.engine.Mutater;
import org.pitest.mutationtest.engine.MutationDetails;
import org.pitest.mutationtest.engine.gregor.GregorMutationEngine;
import org.pitest.mutationtest.engine.gregor.MethodInfo;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;
import org.pitest.mutationtest.engine.gregor.MutationEngineConfiguration;
import org.pitest.reloc.asm.ClassReader;
import org.pitest.reloc.asm.ClassVisitor;
import org.pitest.reloc.asm.MethodVisitor;
import org.pitest.reloc.asm.Opcodes;

/**
 * Shared PIT-driving harness for the reactive swap family (P2.10/P2.12). Drives
 * {@link GregorMutationEngine} with the given factories, enumerates mutants, reads the emitted
 * bytecode to assert the direction of each swap, and loads mutants in a throw-away loader so the
 * JVM verifier — not a hand-rolled check — decides legality.
 */
final class ReactiveSwapHarness {

    static final class Call {

        private final int opcode;
        private final String owner;
        private final String name;
        private final String descriptor;

        Call(final int opcode, final String owner, final String name, final String descriptor) {
            this.opcode = opcode;
            this.owner = owner;
            this.name = name;
            this.descriptor = descriptor;
        }

        int getOpcode() {
            return opcode;
        }

        String getOwner() {
            return owner;
        }

        String getName() {
            return name;
        }

        String getDescriptor() {
            return descriptor;
        }

        @Override
        public String toString() {
            return owner + "." + name + " " + descriptor;
        }
    }

    static Mutater mutater(final MethodMutatorFactory... factories) {
        final MutationEngineConfiguration configuration = new MutationEngineConfiguration() {
            @Override
            public Collection<? extends MethodMutatorFactory> mutators() {
                return List.of(factories);
            }

            @Override
            public Predicate<MethodInfo> methodFilter() {
                return method -> true;
            }
        };
        return new GregorMutationEngine(configuration).createMutator(ReactiveSwapHarness::classBytes);
    }

    static List<MutationDetails> mutantsOf(final Class<?> fixture,
            final MethodMutatorFactory... factories) {
        return mutater(factories).findMutations(ClassName.fromString(fixture.getName()));
    }

    static MutationDetails only(final List<MutationDetails> found) {
        assertEquals(1, found.size(), "expected exactly one mutant, got: " + found);
        return found.get(0);
    }

    static byte[] mutantBytes(final MutationDetails details,
            final MethodMutatorFactory... factories) {
        return mutater(factories).getMutation(details.getId()).getBytes();
    }

    static Class<?> mutantClass(final Class<?> fixture, final MutationDetails details,
            final MethodMutatorFactory... factories) throws Exception {
        final Mutant mutant = mutater(factories).getMutation(details.getId());
        return define(fixture.getName(), mutant.getBytes());
    }

    /** Every method invocation in a class, in bytecode order. */
    static List<Call> callsIn(final byte[] bytes) {
        final List<Call> calls = new ArrayList<>();
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name, final String desc,
                    final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitMethodInsn(final int opcode, final String owner, final String name,
                            final String descriptor, final boolean isInterface) {
                        calls.add(new Call(opcode, owner, name, descriptor));
                    }
                };
            }
        }, 0);
        return calls;
    }

    static boolean hasCall(final byte[] bytes, final String owner, final String name) {
        return callsIn(bytes).stream().anyMatch(c -> c.getOwner().equals(owner) && c.getName().equals(name));
    }

    static boolean hasAnyCall(final byte[] bytes, final String owner, final String... names) {
        final List<String> wanted = List.of(names);
        return callsIn(bytes).stream()
                .anyMatch(c -> c.getOwner().equals(owner) && wanted.contains(c.getName()));
    }

    static boolean containsIconst1(final byte[] bytes) {
        final boolean[] found = { false };
        new ClassReader(bytes).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public MethodVisitor visitMethod(final int access, final String name, final String desc,
                    final String signature, final String[] exceptions) {
                return new MethodVisitor(Opcodes.ASM9) {
                    @Override
                    public void visitInsn(final int opcode) {
                        if (opcode == Opcodes.ICONST_1) {
                            found[0] = true;
                        }
                    }
                };
            }
        }, 0);
        return found[0];
    }

    static Object invokeStatic(final Class<?> type, final String method) throws Exception {
        final Method target = type.getDeclaredMethod(method);
        target.setAccessible(true);
        return target.invoke(null);
    }

    static int staticInt(final Class<?> type, final String field) throws Exception {
        final Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        return f.getInt(null);
    }

    static void setStaticInt(final Class<?> type, final String field, final int value) throws Exception {
        final Field f = type.getDeclaredField(field);
        f.setAccessible(true);
        f.setInt(null, value);
    }

    /** Loads a mutant beside its original: the child loader answers for the mutated name only. */
    static Class<?> define(final String name, final byte[] bytes) throws ClassNotFoundException {
        final ClassLoader loader = new ClassLoader(ReactiveSwapHarness.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(final String requested, final boolean resolve)
                    throws ClassNotFoundException {
                if (!name.equals(requested)) {
                    return super.loadClass(requested, resolve);
                }
                synchronized (getClassLoadingLock(requested)) {
                    final Class<?> loaded = findLoadedClass(requested);
                    return null == loaded ? defineClass(requested, bytes, 0, bytes.length) : loaded;
                }
            }
        };
        return Class.forName(name, true, loader);
    }

    private static Optional<byte[]> classBytes(final String name) {
        final String resource = name.replace('.', '/') + ".class";
        try (InputStream in = ReactiveSwapHarness.class.getResourceAsStream("/" + resource)) {
            if (null == in) {
                return Optional.empty();
            }
            return Optional.of(in.readAllBytes());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
