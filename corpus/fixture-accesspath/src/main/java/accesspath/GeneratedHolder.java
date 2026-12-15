package accesspath;

/**
 * P8.6 fixture: a generated type — the synthetic accessor method marks it; field writes relocate
 * (dropped with the recorded reason, no generating annotation is identifiable), screening is
 * suppressed. PIT filters classes annotated {@code @Generated} out of mutation entirely, so the
 * fixture uses the {@code access$} marker the §5 generated role also names.
 */
public final class GeneratedHolder {

    private int id;

    public void setId(int id) {
        this.id = id;
    }

    public int stamp() {
        return 4;
    }

    static void access$000() {
    }
}
