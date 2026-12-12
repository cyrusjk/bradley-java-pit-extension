/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Default identity derivation.
 *
 * <p>The address is the mutant's own PIT location (class, method, descriptor, line) plus the
 * operator id and the ordinal we assign; {@code MethodSource} supplies the content for the key's hash
 * and is unused by {@link #addresses}. The key is {@code (SHA-256(content), operatorId,
 * deltaSignature)} — content-addressed and rename-stable, where the content is the method's
 * dependency closure supplied by the keyer.
 *
 * <p>shortcut: the delta signature is the mutation's instruction indexes (positional), so O3
 * ("same observable effect, different offset -> one key") is deferred until operators report their
 * semantic delta; indexes discriminate (I4) and are stable for the same bytecode (I2's scope), but
 * not across javac versions.
 */
public final class DefaultMutantIdentity implements MutantIdentity {

    @Override
    public List<MutantAddress> addresses(MethodSource method, List<MutationDetails> mutants) {
        List<MutationDetails> sorted = new ArrayList<>(mutants);
        sorted.sort(addressOrder());

        List<MutantAddress> result = new ArrayList<>(sorted.size());
        int ordinal = 1;
        int previousLine = Integer.MIN_VALUE;
        String previousOperator = null;
        for (MutationDetails mutant : sorted) {
            if (mutant.getLineNumber() != previousLine
                    || !mutant.getMutator().equals(previousOperator)) {
                ordinal = 1;
                previousLine = mutant.getLineNumber();
                previousOperator = mutant.getMutator();
            }
            Location location = mutant.getId().getLocation();
            result.add(
                    MutantAddress.of(
                            location.getClassName().asJavaName(),
                            location.getMethodName(),
                            location.getMethodDesc(),
                            mutant.getLineNumber(),
                            mutant.getMutator(),
                            ordinal));
            ordinal++;
        }
        return result;
    }

    @Override
    public MutantKey key(MethodSource method, MutationDetails mutant) {
        return MutantKey.of(
                sha256Hex(method.getInstructions()),
                mutant.getMutator(),
                canonicalIndexes(mutant.getId().getIndexes()));
    }

    /** The deterministic order {@link #addresses} assigns ordinals in: line, then mutator, then indexes. */
    public static Comparator<MutationDetails> addressOrder() {
        return Comparator.comparingInt(MutationDetails::getLineNumber)
                .thenComparing(MutationDetails::getMutator)
                .thenComparing(DefaultMutantIdentity::compareIndexes);
    }

    /** Compares two mutants by their full instruction-index lists, element by element. */
    private static int compareIndexes(MutationDetails a, MutationDetails b) {
        List<Integer> ai = a.getId().getIndexes();
        List<Integer> bi = b.getId().getIndexes();
        int n = Math.min(ai.size(), bi.size());
        for (int i = 0; i < n; i++) {
            int c = Integer.compare(ai.get(i), bi.get(i));
            if (c != 0) {
                return c;
            }
        }
        return Integer.compare(ai.size(), bi.size());
    }

    private static String canonicalIndexes(List<Integer> indexes) {
        if (indexes.isEmpty()) {
            return "<none>";
        }
        return indexes.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static String sha256Hex(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(Character.forDigit((b >> 4) & 0xF, 16))
                        .append(Character.forDigit(b & 0xF, 16));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
