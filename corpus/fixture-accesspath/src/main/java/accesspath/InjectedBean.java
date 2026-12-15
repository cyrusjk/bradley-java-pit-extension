package accesspath;

/** P8.6 fixture: an injected framework bean; its field is never read directly — reflective. */
@Component
public final class InjectedBean {

    private String label;

    public void setLabel(String label) {
        this.label = label;
    }

    public int size() {
        return 2;
    }
}
