/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.jspecify.annotations.Nullable;
import org.pitest.mutationtest.engine.Location;
import org.pitest.mutationtest.engine.MutationDetails;

/**
 * The semantic delta signature (contract C5): a canonical description of the observable change a
 * mutant makes, used as the key's discriminator so two operators that make the same change at the
 * same source site share a signature. The effect and its target are read from the operator's
 * mutation description, never from instruction offsets (which differ between operators on one
 * site); the source line anchors the site so repeated identical writes in one method stay distinct.
 *
 * <p>Stream stages name the stage but not the predicate they consume; when the constant-pool index
 * is available the lambda or method-reference target is resolved from it and folded into the
 * target (C5 Amendment 1), so a stage removal and a boolean-true mutant inside the predicate, or
 * the same stage under two operators, share one signature. Where the description names no
 * recognised target, or the source line is missing, the signature falls back to the positional
 * instruction indexes with a recorded reason slug: {@code pos:<indexes>#<reason>}. The semantic
 * signature is {@code sem:<effect>:<target>@L<line>}.
 */
public final class DeltaSignature {

    private static final String BOOLEAN_TRUE_RETURN = "replaced boolean return with true for ";
    private static final Set<String> STREAM_STAGES =
            Set.of("filter", "sorted", "distinct", "limit", "skip");

    private DeltaSignature() {}

    /** The semantic delta signature for a mutant: deterministic, total, never empty. */
    public static String of(MutationDetails mutant) {
        return of(mutant, null);
    }

    /**
     * The semantic delta signature with the constant-pool index for lambda/stream targets; a null
     * index keeps the description-only form (stream targets fall back to {@code stream}).
     */
    public static String of(MutationDetails mutant, @Nullable LambdaTargetIndex lambdaTargets) {
        String description = mutant.getDescription();
        if (null == description || description.trim().isEmpty()) {
            return positional(mutant, "no-description");
        }
        String trimmed = description.trim();

        String fieldEffect = semanticEffect(trimmed);
        if (null != fieldEffect) {
            return anchored(fieldEffect, mutant, mutant.getLineNumber());
        }

        String stage = streamStage(trimmed);
        if (null != stage) {
            Location location = mutant.getId().getLocation();
            String target = null == lambdaTargets ? null : lambdaTargets.lambdaTargetAt(
                    location.getClassName().asJavaName(),
                    location.getMethodName(),
                    location.getMethodDesc(),
                    mutant.getLineNumber(),
                    stage);
            if (null == target || target.isEmpty()) {
                target = "stream";
            }
            return anchored("stream-" + stage + "-removed:" + target, mutant,
                    mutant.getLineNumber());
        }

        if (trimmed.startsWith(BOOLEAN_TRUE_RETURN)) {
            String raw = trimmed.substring(BOOLEAN_TRUE_RETURN.length());
            int split = raw.lastIndexOf("::");
            if (split > 0 && split + 2 < raw.length()) {
                String owner = raw.substring(0, split).trim();
                String name = raw.substring(split + 2).trim();
                String target = null == lambdaTargets
                        ? owner + "." + name
                        : lambdaTargets.canonicalTarget(owner, name);
                LambdaTargetIndex.StreamSite site =
                        null == lambdaTargets ? null : lambdaTargets.siteOf(target);
                if (null != site) {
                    return anchored("stream-" + site.getStage() + "-removed:" + target, mutant,
                            site.getLine());
                }
                return anchored("boolean-return-true:" + target, mutant, mutant.getLineNumber());
            }
        }

        return positional(mutant, "no-target");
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

    /** The stream stage named by a stream-removal description, or null. */
    private static @Nullable String streamStage(String description) {
        String text = description;
        String strictSuffix = " and its argument";
        if (text.endsWith(strictSuffix)) {
            text = text.substring(0, text.length() - strictSuffix.length());
        }
        String prefix = "removed the Stream.";
        String suffix = " stage";
        if (!text.startsWith(prefix) || !text.endsWith(suffix)) {
            return null;
        }
        String stage = text.substring(prefix.length(), text.length() - suffix.length());
        return STREAM_STAGES.contains(stage) ? stage : null;
    }

    private static String anchored(String effectAndTarget, MutationDetails mutant, int line) {
        if (line < 1) {
            return positional(mutant, "no-source-line");
        }
        return "sem:" + effectAndTarget + "@L" + line;
    }

    private static String positional(MutationDetails mutant, String reason) {
        List<Integer> indexes = mutant.getId().getIndexes();
        String rendered = indexes.isEmpty()
                ? "<none>"
                : indexes.stream().map(String::valueOf).collect(Collectors.joining(","));
        return "pos:" + rendered + "#" + reason;
    }
}
