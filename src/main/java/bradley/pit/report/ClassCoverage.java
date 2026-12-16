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

    /**
     * A class's coverage value object.
     *
     * @param className the fully-qualified class name
     * @param sourceLines the class's source lines, or {@code null} when unavailable
     * @param codeLines the code line numbers
     * @param coveredLines the covered line numbers
     * @return the coverage record
     */
    public static ClassCoverage of(
            String className, @Nullable List<String> sourceLines,
            Collection<Integer> codeLines, Collection<Integer> coveredLines) {
        return new ClassCoverage(className, sourceLines,
                List.copyOf(new TreeSet<>(codeLines)), new TreeSet<>(coveredLines));
    }

    /**
     * The fully-qualified class name.
     *
     * @return the fully-qualified class name
     */
    public String getClassName() {
        return className;
    }

    /**
     * The class's simple name — the tree labels classes by it, packages by the dotted prefix.
     *
     * @return the simple class name
     */
    public String getSimpleName() {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? className : className.substring(dot + 1);
    }

    /**
     * The dotted package prefix, or the empty string for a default-package class.
     *
     * @return the package prefix
     */
    public String getPackageName() {
        int dot = className.lastIndexOf('.');
        return dot < 0 ? "" : className.substring(0, dot);
    }

    /**
     * The class's source lines, or {@code null} when the source locator could not find them.
     *
     * @return the source lines, or {@code null}
     */
    public @Nullable List<String> getSourceLines() {
        return sourceLines;
    }

    /**
     * The class's code line numbers, ascending.
     *
     * @return the code line numbers
     */
    public List<Integer> getCodeLines() {
        return codeLines;
    }

    /**
     * The covered line numbers.
     *
     * @return the covered line numbers
     */
    public Set<Integer> getCoveredLines() {
        return coveredLines;
    }

    /**
     * The covered code-line count — covered lines that are code lines, never a phantom.
     *
     * @return the covered code-line count
     */
    public int getCoveredCount() {
        int covered = 0;
        for (Integer line : codeLines) {
            if (coveredLines.contains(line)) {
                covered++;
            }
        }
        return covered;
    }

    /**
     * The total code-line count.
     *
     * @return the total code-line count
     */
    public int getCodeCount() {
        return codeLines.size();
    }
}