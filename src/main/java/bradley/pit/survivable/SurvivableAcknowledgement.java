/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.survivable;

import java.util.Objects;
import java.util.Set;

/**
 * The {@code @Survivable} effect for one mutant result: the declaring test element whose in-scope
 * acknowledgement covered the mutant's operator, the author's {@code text}, and the {@code @Domain}
 * labels the declaring element carries (contract P8.1). Its presence in the
 * {@link bradley.pit.annotation.Disposition} is the fact; the conclusion it drives (excluded from
 * the totals) is derived by consumers, never stored (decisions.md, 2026-12-11).
 */
public final class SurvivableAcknowledgement {

    private final String element;
    private final String text;
    private final Set<String> domains;

    /**
     * @param element the declaring test element — {@code ClassName} for a class-level annotation,
     *     {@code ClassName#method} for a method-level one
     * @param text the author's contextual note (empty when absent)
     * @param domains the {@code @Domain} labels the declaring element carries
     */
    public SurvivableAcknowledgement(String element, String text, Set<String> domains) {
        this.element = Objects.requireNonNull(element, "element");
        this.text = Objects.requireNonNull(text, "text");
        this.domains = Set.copyOf(Objects.requireNonNull(domains, "domains"));
    }

    public String getElement() {
        return element;
    }

    public String getText() {
        return text;
    }

    public Set<String> getDomains() {
        return domains;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof SurvivableAcknowledgement)) {
            return false;
        }
        SurvivableAcknowledgement that = (SurvivableAcknowledgement) other;
        return element.equals(that.element) && text.equals(that.text)
                && domains.equals(that.domains);
    }

    @Override
    public int hashCode() {
        return Objects.hash(element, text, domains);
    }

    @Override
    public String toString() {
        return "SurvivableAcknowledgement{element='" + element + "', text='" + text
                + "', domains=" + domains + '}';
    }
}
