package io.github.mrwndropemoff.callora;

/** A parameter cannot be mapped to or from its declared type. */
public final class ParameterMappingException extends CalloraException {
    @java.io.Serial
    private static final long serialVersionUID = 1L;

    /**
     * Describes a failure without exposing parameter values.
     * @param message failure description
     */
    public ParameterMappingException(String message) {
        this(message, null);
    }

    /**
     * Preserves the underlying failure.
     * @param message failure description
     * @param cause original exception
     */
    public ParameterMappingException(String message, Throwable cause) {
        super(message, cause);
    }
}
