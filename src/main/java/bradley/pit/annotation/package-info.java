/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The annotation discovery and interpretation seam: one shared bytecode scanner collects the
 * registered annotations' raw members, each annotation package supplies an {@code
 * AnnotationReader} (bytecode to typed declaration) and a {@code TestAnnotationHandler}
 * (declarations to per-result effects), and the {@code AnnotationCoordinator} composes them
 * without annotation-specific knowledge. Adding a result-affecting annotation adds a reader, a
 * handler and an effect type; this package stays unchanged.
 */
package bradley.pit.annotation;
