class BadTest {
    @Test
    void acceptsZeroLine() {
        assertEquals(0, site.sourceLine());
    }
}
