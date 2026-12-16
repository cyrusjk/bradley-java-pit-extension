class GoodTest {
    // spec: docs/agent/DESIGN.md C3 — a zero line means "no line of its own"
    @Test
    void acceptsZeroLine() {
        assertEquals(0, site.sourceLine());
    }
}
