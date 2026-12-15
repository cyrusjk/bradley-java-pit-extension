/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.stake;

import bradley.pit.annotation.AnnotationReader;
import bradley.pit.annotation.Disposition;
import bradley.pit.annotation.ScannedClass;
import bradley.pit.annotation.TestAnnotationHandler;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code @Stake}'s handler in the annotation pipeline: the effective stake declaration per test
 * method (delegating to {@link StakeResolver#declaration} for method-over-class and the
 * empty/omitted convention), and the finding's aggregated stake (the maximum-level stake among the
 * owning tests that apply to the operator). The effect is the resolved {@link Stake}; conclusions
 * (fails the build, SARIF level) are derived by consumers from it.
 */
@Slf4j
public final class StakeHandler implements TestAnnotationHandler<StakeDeclaration> {

    private static final StakeReader READER = new StakeReader();

    @Override
    public AnnotationReader<StakeDeclaration> reader() {
        return READER;
    }

    @Override
    public StakeDeclaration effective(
            ScannedClass classDeclarations, String className, String methodName, String paramDescriptor) {
        StakeDeclaration declaration =
                StakeResolver.declaration(classDeclarations, methodName, paramDescriptor);
        log.debug("Resolved @Stake for {}#{}: {}", className, methodName,
                null == declaration ? "none" : declaration.getLevel());
        return declaration;
    }

    @Override
    public void decide(
            List<StakeDeclaration> effectiveDeclarations, String operator, Disposition disposition) {
        List<Stake> stakes = new ArrayList<>(effectiveDeclarations.size());
        for (StakeDeclaration declaration : effectiveDeclarations) {
            stakes.add(StakeResolver.toStake(declaration));
        }
        disposition.add(StakeResolver.resolve(stakes, operator));
    }
}
