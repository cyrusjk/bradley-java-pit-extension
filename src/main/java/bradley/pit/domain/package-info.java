/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * {@code @Domain} declaration resolution (contract P7.3): reads domain labels from test
 * packages, classes and methods and attributes them to mutant results as grouping facts. The
 * handler contributes labels only; it never scopes discovery, narrows operators or excludes
 * mutants.
 */
package bradley.pit.domain;
