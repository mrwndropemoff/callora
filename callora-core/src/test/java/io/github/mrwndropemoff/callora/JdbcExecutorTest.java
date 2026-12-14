package io.github.mrwndropemoff.callora;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class JdbcExecutorTest {
    private final DataSource dataSource = mock(DataSource.class);
    private final Connection connection = mock(Connection.class);
    private final CallableStatement statement = mock(CallableStatement.class);
    private final JdbcExecutor executor = new JdbcExecutor(dataSource, CalloraConfig.defaults());

    @Test
    void usesBoundInputAndClosesStatementBeforeConnection() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        String sql = "BEGIN HR.UPDATE_STOCK(P_QTY => ?); END;";
        when(connection.prepareCall(sql)).thenReturn(statement);
        when(statement.getString(1)).thenReturn("updated");

        var client = new JdbcExecutor(dataSource, CalloraConfig.from("HR", "oracle", false));
        String input = "'); END; --";
        String result = client.execute("UPDATE_STOCK", List.of("P_QTY"), call -> {
            JdbcTypes.STRING.bind(call, 1, input);
            JdbcTypes.STRING.register(call, 1);
            call.execute();
            return JdbcTypes.STRING.read(call, 1);
        });
        assertEquals("updated", result);

        var order = inOrder(connection, statement);
        order.verify(connection).prepareCall(sql);
        order.verify(statement).setString(1, input);
        order.verify(statement).registerOutParameter(1, java.sql.Types.VARCHAR);
        order.verify(statement).execute();
        order.verify(statement).getString(1);
        order.verify(statement).close();
        order.verify(connection).close();
        verifyNoMoreInteractions(connection, statement);
    }

    @Test
    void refusesInvalidSettingsAndNamesBeforeOpeningConnection() {
        assertThrows(ConfigurationException.class, () -> new JdbcExecutor(null, CalloraConfig.defaults()));
        assertThrows(ConfigurationException.class, () -> new JdbcExecutor(dataSource, null));
        assertThrows(ParameterMappingException.class,
                () -> executor.execute("PING;", List.of(), CallableStatement::execute));
        verifyNoInteractions(dataSource);
    }

    @Test
    void preservesDriverDetailsAndSuppressedCleanupFailures() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareCall("BEGIN API.PING(); END;")).thenReturn(statement);
        SQLException failure = new SQLException("sensitive data", "08006", 17002);
        SQLException cleanup = new SQLException("close failed");
        when(statement.execute()).thenThrow(failure);
        doThrow(cleanup).when(statement).close();

        var error = assertThrows(ProcedureExecutionException.class,
                () -> executor.execute("API.PING", List.of(), CallableStatement::execute));
        assertSame(failure, error.getCause());
        assertArrayEquals(new Throwable[] {cleanup}, error.getCause().getSuppressed());
        assertEquals("08006", error.getSQLState());
        assertEquals(17002, error.getErrorCode());
        assertEquals("API.PING", error.getProcedure());
        assertFalse(error.getMessage().contains("sensitive data"));
        verify(connection).close();
    }

    @Test
    void closesConnectionWhenPreparationFails() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareCall(anyString())).thenThrow(new SQLException());
        assertThrows(ProcedureExecutionException.class,
                () -> executor.execute("PING", List.of(), CallableStatement::execute));
        verify(connection).close();
    }

    @Test
    void translatesConnectionAcquisitionFailure() throws SQLException {
        var cause = new SQLException("connection unavailable");
        when(dataSource.getConnection()).thenThrow(cause);
        var error = assertThrows(ProcedureExecutionException.class,
                () -> executor.execute("PING", List.of(), CallableStatement::execute));
        assertSame(cause, error.getCause());
    }

    @Test
    void closesBothResourcesAndPreservesMappingFailures() throws SQLException {
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareCall(anyString())).thenReturn(statement);
        var cause = new ParameterMappingException("Invalid count");
        var error = assertThrows(ParameterMappingException.class,
                () -> executor.execute("PING", List.of(), call -> { throw cause; }));
        assertSame(cause, error);
        verify(statement).close();
        verify(connection).close();
    }

    @Test
    void concurrentCallsUseIndependentResources() throws Exception {
        int workers = 6;
        var pool = Executors.newFixedThreadPool(workers);
        var barrier = new CountDownLatch(workers);
        var next = new AtomicInteger();
        var connections = new ArrayList<Connection>();
        var statements = new ArrayList<CallableStatement>();
        for (int i = 0; i < workers; i++) {
            var resource = mock(Connection.class);
            var call = mock(CallableStatement.class);
            when(resource.prepareCall("BEGIN PING(); END;")).thenReturn(call);
            connections.add(resource);
            statements.add(call);
        }
        when(dataSource.getConnection()).thenAnswer(ignored -> connections.get(next.getAndIncrement()));
        try {
            List<Future<CallableStatement>> results = new ArrayList<>();
            for (int i = 0; i < workers; i++) {
                results.add(pool.submit(() -> executor.execute("PING", List.of(), call -> {
                    barrier.countDown();
                    try {
                        assertTrue(barrier.await(10, TimeUnit.SECONDS));
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(e);
                    }
                    call.execute();
                    return call;
                })));
            }
            for (var future : results) {
                var call = future.get(15, TimeUnit.SECONDS);
                assertTrue(statements.remove(call));
                verify(call).execute();
                verify(call).close();
            }
            for (var resource : connections) {
                verify(resource).close();
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
