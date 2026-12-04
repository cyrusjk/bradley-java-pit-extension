/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The C2 frame model, shared by every operator that rewrites the operand stack.

 * <p>Not a family: this package holds the machinery the families build on — the buffered
 * operand-stack simulation and the two call-rewrite bases — so an operator family contains only
 * its own predicates and ids.
 */
@org.jspecify.annotations.NullMarked
package bradley.pit.frame;
