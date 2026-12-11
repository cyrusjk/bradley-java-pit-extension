/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * Resolves each mutant in a class to its canonical address. The address's ordinal-within-line is
 * assigned by {@link MutantIdentity#addresses} over a whole method's mutants, so this groups the
 * class's mutants by method, sorts them identically to the identity's pass, and zips each mutant
 * back to its address.
 */
public final class MutantAddressResolver {

    private MutantAddressResolver() {}

    public static Map<MutationDetails, MutantAddress> resolve(
            MutantIdentity identity, List<MutationDetails> classMutants) {
        Map<String, List<MutationDetails>> byMethod = new LinkedHashMap<>();
        for (MutationDetails mutant : classMutants) {
            byMethod.computeIfAbsent(methodKey(mutant), k -> new ArrayList<>()).add(mutant);
        }
        Map<MutationDetails, MutantAddress> result = new LinkedHashMap<>();
        for (List<MutationDetails> methodMutants : byMethod.values()) {
            List<MutationDetails> sorted = new ArrayList<>(methodMutants);
            sorted.sort(DefaultMutantIdentity.addressOrder());
            Location location = methodMutants.get(0).getId().getLocation();
            MethodSource method = MethodSource.of(
                    location.getClassName().asJavaName(),
                    location.getMethodName(),
                    location.getMethodDesc(),
                    "");
            List<MutantAddress> addresses = identity.addresses(method, sorted);
            for (int i = 0; i < sorted.size(); i++) {
                result.put(sorted.get(i), addresses.get(i));
            }
        }
        return result;
    }

    private static String methodKey(MutationDetails mutant) {
        Location location = mutant.getId().getLocation();
        return location.getClassName().asJavaName()
                + "#" + location.getMethodName() + location.getMethodDesc();
    }
}
