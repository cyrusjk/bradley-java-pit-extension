/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.report;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.jspecify.annotations.Nullable;

/**
 * One class's line coverage as the run resolved it (contract R5, the Coverage tab): the shipped
 * coverage facts — the class's code lines and which of them the tests covered — plus the class's
 * source lines when the run's source locator could find them. A value object: the renderer marks
 * every line covered, uncovered or non-code, and annotates the lines that carry mutants; nothing
 * here decides how.
 *
 * <p>{@code sourceLines} is null when the source could not be located — the tree then renders
 * line numbers only, never a guess.
 */
public final class ClassCoverage {

    private final String className;
    private final @Nullable List<String> sourceLines;
    private final List<Integer> codeLines;
    private final Set<Integer> coveredLines;

    private ClassCoverage(
            String className, @Nullable List<String> sourceLines,
            List<Integer> codeLines, Set<Integer> coveredLines) {
        this.className = className;
        this.sourceLines = null == sourceLines ? null : List.copyOf(sourceLines);
        this.codeLines = List.copyOf(codeLines);
        this.coveredLines = Set.copyOf(coveredLines);
    }

    public static ClassCoverage of(
            String className, @Nullable List<String> sourceLines,
            Collection<Integer> codeLines, Collection<Integer> coveredLines) {
        return new ClassCoverage(className, sourceLines,
                List.copyOf(new TreeSet<>(codeLines)), new TreeSet<>(coveredLines));
    }

    public String getClassName() {
        return className;
    }

    /** The class's simple name — the tree labels classes by it, packages by the dotted prefix. */
    public String getSimpleName() {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }

    /** The dotted package prefix, or the empty string for a default-package class. */
    public String getPackageName() {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? "" : className.substring(0, dot);
    }

    public @Nullable List<String> getSourceLines() {
        return sourceLines;
    }

    public List<Integer> getCodeLines() {
        return codeLines;
    }

    public Set<Integer> getCoveredLines() {
        return coveredLines;
    }

    /** The covered code-line count — covered lines that are code lines, never a phantom. */
    public int getCoveredCount() {
        int covered = 0;
        for (Integer line : codeLines) {
            if (coveredLines.contains(line)) {
                covered++;
            }
        }
        return covered;
    }

    public int getCodeCount() {
        return codeLines.size();
    }
}