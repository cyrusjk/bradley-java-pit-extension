/*
 * SPDX-License-Identifier: Apache-2.0
 * Copyright 2026 the Bradley authors.
 */
/**
 * The only package allowed to see PIT types.
 *
 * <p>Everything here is an adapter: it maps PIT's visitor callbacks onto {@code bradley.api}
 * values, and it compiles against {@code org.pitest.reloc.asm}, never {@code org.pitest.reloc.asm}.
 */
@org.jspecify.annotations.NullMarked
package bradley.pit;
