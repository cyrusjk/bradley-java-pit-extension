/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.bytecode;

import bradley.pit.identity.MethodSource;
import bradley.pit.identity.MutantIdentity;
import bradley.pit.identity.MutantKey;
import java.util.function.Function;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The keyer handed to the P5.5 collector: resolves a {@link MutationDetails} to its class bytes,
 * extracts the method's instruction stream, and derives the P3.1 content-addressed key.
 */
public final class BytecodeKeyer implements Function<MutationDetails, MutantKey> {

    private final Function<String, byte[]> classBytes;
    private final MutantIdentity identity;

    public BytecodeKeyer(Function<String, byte[]> classBytes, MutantIdentity identity) {
        this.classBytes = classBytes;
        this.identity = identity;
    }

    @Override
    public MutantKey apply(MutationDetails mutant) {
        Location location = mutant.getId().getLocation();
        String className = location.getClassName().asJavaName();
        String methodName = location.getMethodName();
        String methodDesc = location.getMethodDesc();
        byte[] bytes = classBytes.apply(className);
        if (bytes == null) {
            throw new IllegalStateException("no class bytes for " + className);
        }
        String instructions = InstructionStream.extract(bytes, methodName, methodDesc);
        MethodSource method = MethodSource.of(className, methodName, methodDesc, instructions);
        return identity.key(method, mutant);
    }
}
