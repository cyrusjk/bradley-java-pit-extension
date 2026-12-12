/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import bradley.pit.annotation.IdentifierParser;
import java.util.Set;
import java.util.function.Function;

/**
 * The result-time backup for mutator-name validation (contract P7.2 O7): a test executing from a
 * class the startup sweep did not cover (suite reference, inherited attribution) is checked here,
 * when its result is resolved. A class the sweep covered is skipped — every executed test's names
 * pass exactly one check (P7.2 I6). Riding the {@code @Stake} read path reuses the existing
 * classpath byte lookup; no new bytecode-reading machinery is introduced.
 */
public final class ResultTimeNameCheck {

    private final Set<String> sweptClasses;
    private final Set<String> universe;
    private final Function<String, byte[]> classBytes;

    public ResultTimeNameCheck(
            Set<String> sweptClasses, Set<String> universe, Function<String, byte[]> classBytes) {
        this.sweptClasses = Set.copyOf(sweptClasses);
        this.universe = Set.copyOf(universe);
        this.classBytes = classBytes;
    }

    /**
     * Validates the mutator names at {@code testIdentifier}'s element when its class was not swept;
     * a swept class, or one whose bytes cannot be read, contributes no check and no failure.
     */
    public void check(String testIdentifier) {
        String className = IdentifierParser.classNameOf(testIdentifier);
        if (sweptClasses.contains(className)) {
            return;
        }
        String methodName = IdentifierParser.methodNameOf(testIdentifier);
        MutatorNameValidator.checkAtResultTime(
                className, methodName, classBytes.apply(className), universe);
    }
}
