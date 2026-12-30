package ai.automatio;

/** A refused or failed call. The message says what to do about it. */
public class AutomatioException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    private final int status;

    AutomatioException(String message, int status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    /** The HTTP status, or 0 when no answer came. */
    public int status() {
        return status;
    }
}
