/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.identity;

import java.util.List;
import java.util.Map;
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
 * the same stage under two operators, share one signature. Amendment 2 recognises PIT's arithmetic
 * ({@code Replaced <from> with <to>}) and return-value descriptions as their own effects, resolving
 * the target from the mutant's location or the description through the same canonical lambda
 * target. Where the description names no recognised target, or the source line is missing, the
 * signature falls back to the positional instruction indexes with a recorded reason slug:
 * {@code pos:<indexes>#<reason>}. The semantic signature is {@code sem:<effect>:<target>@L<line>}.
 */
public final class DeltaSignature {

    private static final Set<String> STREAM_STAGES =
            Set.of("filter", "sorted", "distinct", "limit", "skip");
    private static final String RETURN_TARGET_DIVIDER = " for ";
    private static final String RETURN_ZERO = "return-zero";
    // PIT's return-value mutators name the target and the replacement value; canonicalise the
    // wording (primitive/boxed zero, collection synonyms) to one effect per observable value.
    private static final Map<String, String> RETURN_EFFECTS = Map.ofEntries(
            Map.entry("replaced boolean return with true", "boolean-return-true"),
            Map.entry("replaced Boolean return with True", "boolean-return-true"),
            Map.entry("replaced boolean return with false", "boolean-return-false"),
            Map.entry("replaced Boolean return with False", "boolean-return-false"),
            Map.entry("replaced int return with 0", RETURN_ZERO),
            Map.entry("replaced byte return with 0", RETURN_ZERO),
            Map.entry("replaced char return with 0", RETURN_ZERO),
            Map.entry("replaced short return with 0", RETURN_ZERO),
            Map.entry("replaced long return with 0", RETURN_ZERO),
            Map.entry("replaced float return with 0.0f", RETURN_ZERO),
            Map.entry("replaced double return with 0.0d", RETURN_ZERO),
            Map.entry("replaced Integer return value with 0", RETURN_ZERO),
            Map.entry("replaced Short return value with 0", RETURN_ZERO),
            Map.entry("replaced Character return value with 0", RETURN_ZERO),
            Map.entry("replaced Long return value with 0L", RETURN_ZERO),
            Map.entry("replaced Double return value with 0", RETURN_ZERO),
            Map.entry("replaced Float return value with 0", RETURN_ZERO),
            Map.entry("replaced return value with \"\"", "return-empty-string"),
            Map.entry("replaced return value with null", "return-null"),
            Map.entry("replaced return value with Collections.emptyList", "return-empty-list"),
            Map.entry("replaced return value with Collections.emptyMap", "return-empty-map"),
            Map.entry("replaced return value with Collections.emptySet", "return-empty-set"),
            Map.entry("replaced return value with Optional.empty", "return-empty-optional"),
            Map.entry("replaced return value with Stream.empty", "return-empty-stream"));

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

        String returnDelta = returnDelta(trimmed, mutant, lambdaTargets);
        if (null != returnDelta) {
            return returnDelta;
        }

        String arithmetic = arithmeticEffect(trimmed);
        if (null != arithmetic) {
            Location location = mutant.getId().getLocation();
            String target = canonicalTarget(
                    location.getClassName().asJavaName(), location.getMethodName(),
                    lambdaTargets);
            return anchored(arithmetic + ":" + target, mutant, mutant.getLineNumber());
        }

        return positional(mutant, "no-target");
    }

    /** A target-bearing return-value description, with the stage collapse for boolean-true. */
    private static @Nullable String returnDelta(
            String description, MutationDetails mutant,
            @Nullable LambdaTargetIndex lambdaTargets) {
        int divider = description.lastIndexOf(RETURN_TARGET_DIVIDER);
        if (divider < 0) {
            return null;
        }
        String effect = RETURN_EFFECTS.get(description.substring(0, divider));
        if (null == effect) {
            return null;
        }
        String raw = description.substring(divider + RETURN_TARGET_DIVIDER.length());
        int split = raw.lastIndexOf("::");
        if (split <= 0 || split + 2 >= raw.length()) {
            return null;
        }
        String owner = raw.substring(0, split).trim();
        String name = raw.substring(split + 2).trim();
        String target = canonicalTarget(owner, name, lambdaTargets);
        if ("boolean-return-true".equals(effect)) {
            LambdaTargetIndex.StreamSite site =
                    null == lambdaTargets ? null : lambdaTargets.siteOf(target);
            if (null != site) {
                return anchored("stream-" + site.getStage() + "-removed:" + target, mutant,
                        site.getLine());
            }
        }
        return anchored(effect + ":" + target, mutant, mutant.getLineNumber());
    }

    /** A MathMutator {@code Replaced <from> with <to>} description as a canonical effect slug. */
    private static @Nullable String arithmeticEffect(String description) {
        String prefix = "Replaced ";
        int divider = description.indexOf(" with ");
        if (!description.startsWith(prefix) || divider <= prefix.length()
                || divider + 6 >= description.length()) {
            return null;
        }
        String from = slug(description.substring(prefix.length(), divider));
        String to = slug(description.substring(divider + 6));
        if (null == from || null == to) {
            return null;
        }
        return "arithmetic-replaced-" + from + "-to-" + to;
    }

    /** Lower-cased letter/digit words joined by hyphens, or null if any other character appears. */
    private static @Nullable String slug(String text) {
        StringBuilder sb = new StringBuilder();
        boolean pendingDash = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isWhitespace(c)) {
                pendingDash = sb.length() > 0;
                continue;
            }
            if (!Character.isLetterOrDigit(c)) {
                return null;
            }
            if (pendingDash) {
                sb.append('-');
                pendingDash = false;
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static String canonicalTarget(
            String owner, String name, @Nullable LambdaTargetIndex lambdaTargets) {
        String dotted = owner.replace('/', '.');
        return null == lambdaTargets ? dotted + "." + name : lambdaTargets.canonicalTarget(dotted, name);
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
