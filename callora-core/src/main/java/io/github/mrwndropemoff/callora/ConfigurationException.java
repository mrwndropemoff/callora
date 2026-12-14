package io.github.mrwndropemoff.callora;

/** The configured schema or dialect is invalid. */
public final class ConfigurationException extends CalloraException {
    @java.io.Serial
    private static final long serialVersionUID = 1L;

    /**
     * Describes a failure without exposing parameter values.
     * @param message failure description
     */
    public ConfigurationException(String message) {
        this(message, null);
    }

    /**
     * Preserves the underlying failure.
     * @param message failure description
     * @param cause original exception
     */
    public ConfigurationException(String message, Throwable cause) {
        super(message, cause);
    }
}
