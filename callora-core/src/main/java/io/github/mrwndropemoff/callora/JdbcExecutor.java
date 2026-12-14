package io.github.mrwndropemoff.callora;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;

/**
 * Borrows and closes one connection per invocation without changing transaction state.
 * Safe to share when the data source and dialect support concurrent access.
 */
public final class JdbcExecutor {
    private static final System.Logger LOGGER = System.getLogger(JdbcExecutor.class.getName());

    private final DataSource dataSource;
    private final CalloraConfig config;

    /**
     * Creates an executor for one generated client.
     * @param dataSource application-managed connection source
     * @param config validated client settings
     */
    public JdbcExecutor(DataSource dataSource, CalloraConfig config) {
        if (dataSource == null || config == null) {
            throw new ConfigurationException("A data source and Callora settings are required");
        }
        this.dataSource = dataSource;
        this.config = config;
    }

    /**
     * Performs all JDBC operations in the lifetime of one statement.
     * @param <T> result type
     */
    @FunctionalInterface
    public interface Invocation<T> {
        /**
         * Binds parameters, executes the call, and reads the output.
         * @param statement borrowed statement, closed by the executor
         * @return materialized result, or null for a void procedure
         * @throws SQLException on JDBC failure
         */
        T invoke(CallableStatement statement) throws SQLException;
    }

    /**
     * Runs a procedure and closes resources, including when mapping or execution fails.
     * @param procedure declared procedure name
     * @param names distinct parameter names in binding order
     * @param invocation statement operations
     * @param <T> result type
     * @return result of the invocation
     * @throws ProcedureExecutionException if a JDBC operation fails
     */
    public <T> T execute(String procedure, List<String> names, Invocation<T> invocation) {
        String sql = config.dialect().callSql(config.schema(), procedure, names);
        long start = config.loggingEnabled() ? System.nanoTime() : 0;
        try (Connection connection = dataSource.getConnection();
             CallableStatement statement = connection.prepareCall(sql)) {
            return invocation.invoke(statement);
        } catch (SQLException e) {
            throw new ProcedureExecutionException(procedure, e);
        } finally {
            if (config.loggingEnabled()) {
                LOGGER.log(System.Logger.Level.INFO, "Procedure {0} took {1} ms",
                        procedure, (System.nanoTime() - start) / 1_000_000L);
            }
        }
    }
}
