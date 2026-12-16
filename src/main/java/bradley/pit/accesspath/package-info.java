/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The access-path model (DESIGN.md §5, contract P8.6): infers a mutated type's role, maps its
 * operator to a matrix column, and derives the mutate / suppress / relocate policy with a
 * recorded reason. Findings carry the facts; the report's {@code Taxonomy} derives the reviewer
 * classification (SURVIVED, UNFALSIFIABLE, INEFFECTIVE, DEAD) downstream. Unclassified types and
 * unknown operators mutate by default.
 */
package bradley.pit.accesspath;
