package accesspath;

/** P8.6 fixture: a config holder; binding is reflective, so its setter writes are suppressed. */
@ConfigurationProperties
public final class ServerConfig {

    private int timeout;

    public void setTimeout(int timeout) {
        this.timeout = timeout;
    }

    public int defaultTimeout() {
        return 30;
    }
}
