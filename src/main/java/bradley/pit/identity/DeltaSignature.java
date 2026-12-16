/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.List;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The semantic delta signature (contract C5): a canonical description of the observable change a
 * mutant makes, used as the key's discriminator so two operators that make the same change at the
 * same source site share a signature. The effect and its target are read from the operator's
 * mutation description, never from instruction offsets (which differ between operators on one
 * site); the source line anchors the site so repeated identical writes in one method stay distinct.
 *
 * <p>Where the description names no recognised target (or is absent, or the source line is
 * missing), the signature falls back to the positional instruction indexes with a recorded reason
 * slug: {@code pos:<indexes>#<reason>}. The semantic signature is {@code sem:<effect>:<target>@L<line>}.
 */
public final class DeltaSignature {

    private DeltaSignature() {}

    /** The semantic delta signature for a mutant: deterministic, total, never empty. */
    public static String of(MutationDetails mutant) {
        String description = mutant.getDescription();
        if (null == description || description.trim().isEmpty()) {
            return positional(mutant, "no-description");
        }
        String effect = semanticEffect(description.trim());
        if (null == effect) {
            return positional(mutant, "no-target");
        }
        if (mutant.getLineNumber() < 1) {
            return positional(mutant, "no-source-line");
        }
        return "sem:" + effect + "@L" + mutant.getLineNumber();
    }

    /** The canonical effect and target of a target-bearing mutation description, or null. */
    private static @Nullable String semanticEffect(String description) {
        String removed = "removed the write to ";
        if (description.startsWith(removed)) {
            String field = description.substring(removed.length()).trim();
            return field.isEmpty() ? null : "field-write-removed:" + field;
        }
        String replacedPrefix = "replaced the value written to ";
        String replacedSuffix = " with its default";
        if (description.startsWith(replacedPrefix) && description.endsWith(replacedSuffix)) {
            String field = description
                    .substring(replacedPrefix.length(), description.length() - replacedSuffix.length())
                    .trim();
            return field.isEmpty() ? null : "field-default-written:" + field;
        }
        return null;
    }

    private static String positional(MutationDetails mutant, String reason) {
        List<Integer> indexes = mutant.getId().getIndexes();
        String rendered = indexes.isEmpty()
                ? "<none>"
                : indexes.stream().map(String::valueOf).collect(Collectors.joining(","));
        return "pos:" + rendered + "#" + reason;
    }
}
