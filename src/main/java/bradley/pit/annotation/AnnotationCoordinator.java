/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
package bradley.pit.annotation;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * The composition seam: holds the annotation handlers, one shared scanner and a per-run scan cache,
 * and resolves a result's owning tests' declarations into a {@link Disposition}. It carries no
 * annotation knowledge — every interpretation lives in a handler, so adding a result-affecting
 * annotation adds a handler here, not a branch in this class.
 */
public final class AnnotationCoordinator {

    private final List<TestAnnotationHandler<?>> handlers;
    private final AnnotationScanner scanner;
    private final Function<String, byte[]> classBytes;
    private final Map<String, ScannedClass> scanCache = new ConcurrentHashMap<>();

    /**
     * Composes the handlers over one shared scanner.
     *
     * @param handlers the annotation handlers to dispatch to
     * @param classBytes supplies a test class's bytes by name, or {@code null} when absent
     */
    public AnnotationCoordinator(
            List<TestAnnotationHandler<?>> handlers, Function<String, byte[]> classBytes) {
        this.handlers = List.copyOf(handlers);
        this.classBytes = classBytes;
        List<AnnotationReader<?>> readers = new ArrayList<>();
        for (TestAnnotationHandler<?> handler : handlers) {
            readers.add(handler.reader());
            readers.addAll(handler.additionalReaders());
        }
        this.scanner = AnnotationScanner.of(readers.toArray(new AnnotationReader<?>[0]));
    }

    /**
     * A coordinator with no handlers: every result resolves to the defaults (no effects).
     *
     * @return an empty coordinator
     */
    public static AnnotationCoordinator empty() {
        return new AnnotationCoordinator(List.of(), className -> null);
    }

    /**
     * Resolves the owning tests' declarations for one mutant result and dispatches every handler.
     *
     * @param owningTests the owning test identifiers
     * @param operator the mutant's operator id
     * @return the combined disposition
     */
    public Disposition resolve(List<String> owningTests, String operator) {
        Disposition disposition = new Disposition();
        for (TestAnnotationHandler<?> handler : handlers) {
            resolveHandler(handler, owningTests, operator, disposition);
        }
        return disposition;
    }

    private <D> void resolveHandler(
            TestAnnotationHandler<D> handler,
            List<String> owningTests,
            String operator,
            Disposition disposition) {
        List<D> effective = new ArrayList<>();
        for (String identifier : owningTests) {
            String className = IdentifierParser.classNameOf(identifier);
            ScannedClass scanned = scanCache.computeIfAbsent(
                    className, name -> scanner.scan(classBytes.apply(name)));
            D declaration = handler.effective(
                    scanned,
                    className,
                    IdentifierParser.methodNameOf(identifier),
                    IdentifierParser.paramDescriptorOf(identifier));
            if (null != declaration) {
                effective.add(declaration);
            }
        }
        handler.decide(effective, operator, disposition);
    }
}
