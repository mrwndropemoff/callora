package io.github.mrwndropemoff.callora;

import java.sql.SQLException;

/** A JDBC failure during connection acquisition, execution, result extraction or cleanup. */
public final class ProcedureExecutionException extends CalloraException {
    @java.io.Serial
    private static final long serialVersionUID = 1L;

    /** Procedure name from the annotated method. */
    private final String procedure;

    ProcedureExecutionException(String procedure, SQLException cause) {
        super("JDBC call to " + procedure + " failed (SQL state " + cause.getSQLState()
                + ", vendor code " + cause.getErrorCode() + ")", cause);
        this.procedure = procedure;
    }

    /** @return procedure name declared on the method */
    public String getProcedure() {
        return procedure;
    }

    /** @return SQL state reported by the driver, possibly null */
    public String getSQLState() {
        return getCause().getSQLState();
    }

    /** @return vendor-specific error code */
    public int getErrorCode() {
        return getCause().getErrorCode();
    }

    /** @return original driver exception, which may contain sensitive details */
    @Override
    public synchronized SQLException getCause() {
        return (SQLException) super.getCause();
    }
}
