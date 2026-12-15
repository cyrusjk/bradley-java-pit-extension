package accesspath;

/** P8.6 fixture: no role markers and no direct field read — unclassifiable, mutates by default; nothing reads the field, so a survivor is DEAD. */
public final class Opaque {

    private int hidden;

    public void setHidden(int value) {
        this.hidden = value;
    }
}
