package io.github.mrwndropemoff.callora;

/** Base exception for Callora configuration, mapping and JDBC failures. */
public abstract class CalloraException extends RuntimeException {
    @java.io.Serial
    private static final long serialVersionUID = 1L;

    CalloraException(String message, Throwable cause) {
        super(message, cause);
    }
}
