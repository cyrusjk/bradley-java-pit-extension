package accesspath;

/** P8.6 fixture: test wiring; field writes and screening mutants are suppressed. */
@TestConfiguration
public final class WiringSupport {

    private int retries;

    public void setRetries(int retries) {
        this.retries = retries;
    }

    public int timeout() {
        return 8;
    }
}
