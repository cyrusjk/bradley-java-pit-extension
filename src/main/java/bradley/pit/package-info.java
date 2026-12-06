/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The PIT-facing package family.

 * <p>Nothing outside {@code bradley.pit.*} may reference a PIT type, and every class here compiles
 * against {@code org.pitest.reloc.asm}. The families are: {@code frame} (the C2 operand-stack model
 * and the call-rewrite bases), {@code stream} (the {@code Stream} stage removals), {@code chain}
 * (the builder-chain removal), {@code swap} (argument and predicate permutation), {@code screening}
 * (whole-body constant replacement).
 */
@org.jspecify.annotations.NullMarked
package bradley.pit;
