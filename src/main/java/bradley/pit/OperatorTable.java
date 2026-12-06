/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.pitest.mutationtest.engine.gregor.MethodMutatorFactory;

/**
 * Build-time tool: renders {@code docs/operators.md} from the registered mutator factories, so the
 * operator table is generated from code and cannot drift. Run via the {@code generateOperatorTable}
 * and {@code checkOperatorTable} Gradle tasks; not part of the plugin's mutation behaviour.
 */
public final class OperatorTable {

    private OperatorTable() {
    }

    public static void main(final String[] args) throws Exception {
        Files.writeString(Path.of(args[0]), render());
    }

    private static String render() throws Exception {
        final StringBuilder sb = new StringBuilder();
        sb.append("# Operator table\n\n");
        sb.append("Generated from the registered {@code MethodMutatorFactory} entries; do not edit by\n");
        sb.append("hand — run {@code ./gradlew generateOperatorTable}. `Operator` is the key for\n");
        sb.append("{@code mutators=}.\n\n");
        sb.append("| Operator | Family | Intent | Description |\n");
        sb.append("|---|---|---|---|\n");
        for (final MethodMutatorFactory f : load()) {
            sb.append("| `").append(f.getName()).append("` | ").append(familyOf(f)).append(" | ")
                    .append(intentOf(f)).append(" | ").append(f.description()).append(" |\n");
        }
        return sb.toString();
    }

    private static List<MethodMutatorFactory> load() throws Exception {
        final String text;
        try (InputStream in = OperatorTable.class.getResourceAsStream(
                "/META-INF/services/" + MethodMutatorFactory.class.getName())) {
            if (in == null) {
                throw new IllegalStateException("services file not on the classpath");
            }
            text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        final List<MethodMutatorFactory> factories = new ArrayList<>();
        for (final String line : text.lines().toArray(String[]::new)) {
            final String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            final Class<?> c = Class.forName(trimmed);
            factories.add((MethodMutatorFactory) c.getDeclaredConstructor().newInstance());
        }
        factories.sort(Comparator.comparing(MethodMutatorFactory::getName));
        return factories;
    }

    private static String familyOf(final MethodMutatorFactory f) {
        final String pkg = f.getClass().getPackageName();
        return pkg.substring(pkg.lastIndexOf('.') + 1);
    }

    private static String intentOf(final MethodMutatorFactory f) {
        return f instanceof IntentAware
                ? ((IntentAware) f).intent().label()
                : MutatorIntent.DEFECT_FINDING.label();
    }
}
