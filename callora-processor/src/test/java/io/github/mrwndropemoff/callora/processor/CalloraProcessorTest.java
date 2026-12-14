package io.github.mrwndropemoff.callora.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import io.github.mrwndropemoff.callora.ParameterMappingException;
import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Types;
import java.util.List;
import java.util.ServiceLoader;
import java.util.function.Function;
import java.util.stream.Stream;
import javax.annotation.processing.Processor;
import javax.sql.DataSource;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CalloraProcessorTest {
    private static final String HEADER = """
            package sample;
            import io.github.mrwndropemoff.callora.*;
            """;

    @TempDir Path directory;

    @Test
    void registeredAsService() {
        assertTrue(ServiceLoader.load(Processor.class).stream()
                .anyMatch(provider -> provider.type() == CalloraProcessor.class));
    }

    @Test
    void generatedClientReusesInputSlotAndConstructsResultInRecordOrder() throws Exception {
        Path request = source("Adjustment", """
                public record Adjustment(@Param("P_AMOUNT") java.math.BigDecimal delta) {}
                """);
        Path client = source("Stock", """
                @DbClient
                public interface Stock {
                    @Call("WAREHOUSE.ADJUST")
                    Receipt adjust(@Param("P_ID") Long statement, Adjustment executor);
                    record Receipt(@Param("P_STATUS") String status, @Param("p_amount") java.math.BigDecimal total) {}
                    default String label() { return "inventory"; }
                }
                """);
        Path consumer = source("Consumer", """
                import javax.sql.DataSource;
                public class Consumer implements java.util.function.Function<DataSource, String> {
                    public String apply(DataSource source) {
                        Stock client = new StockImpl(source);
                        Stock.Receipt receipt = client.adjust(41L, new Adjustment(null));
                        return client.label() + "/" + receipt.status() + "/" + receipt.total();
                    }
                }
                """);
        // Class retention allows applications to use records from another artifact.
        compile(true, request);
        compile(true, client, consumer);

        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        CallableStatement statement = mock(CallableStatement.class);
        String sql = "BEGIN WAREHOUSE.ADJUST(P_ID => ?, P_AMOUNT => ?, P_STATUS => ?); END;";
        when(source.getConnection()).thenReturn(connection);
        when(connection.prepareCall(sql)).thenReturn(statement);
        when(statement.getString(3)).thenReturn("accepted");
        when(statement.getBigDecimal(2)).thenReturn(new BigDecimal("25.50"));
        assertEquals("inventory/accepted/25.50", runConsumer(source));

        var order = inOrder(connection, statement);
        order.verify(connection).prepareCall(sql);
        order.verify(statement).setLong(1, 41L);
        order.verify(statement).setNull(2, Types.NUMERIC);
        order.verify(statement).registerOutParameter(3, Types.VARCHAR);
        order.verify(statement).registerOutParameter(2, Types.NUMERIC);
        order.verify(statement).execute();
        order.verify(statement).getString(3);
        order.verify(statement).getBigDecimal(2);
        order.verify(statement).close();
        order.verify(connection).close();
    }

    @Test
    void userTypeNamesDoNotShadowRuntimeTypes() throws IOException {
        compile(true, source("DataSource", """
                @DbClient public interface DataSource {
                    record List(@Param("P_ID") Long id) {}
                    record JdbcTypes(@Param("P_LABEL") String label) {}
                    @Call("LOOKUP") JdbcTypes find(List input);
                }
                """));
    }

    @Test
    void nullRecordFailsBeforeOpeningConnection() throws Exception {
        Path client = source("Directory", """
                @DbClient public interface Directory {
                    record Entry(@Param("P_NAME") String name) {}
                    @Call("ADD_ENTRY") void add(Entry entry);
                }
                """);
        Path consumer = source("Consumer", """
                import javax.sql.DataSource;
                public class Consumer implements java.util.function.Function<DataSource, Void> {
                    public Void apply(DataSource source) {
                        new DirectoryImpl(source).add(null);
                        return null;
                    }
                }
                """);
        compile(true, client, consumer);
        DataSource source = mock(DataSource.class);
        assertThrows(ParameterMappingException.class, () -> runConsumer(source));
        verifyNoInteractions(source);
    }

    @Test
    void compilesAllMappingsAndMultipleClientsAlongsideMapStruct() throws IOException {
        Path record = source("Values", """
                public record Values(
                    @Param("P_LABEL") String label,
                    @Param("P_AMOUNT") java.math.BigDecimal amount,
                    @Param("P_AGE") Integer age,
                    @Param("P_ID") Long id,
                    @Param("P_RATE") Double rate,
                    @Param("P_DATE") java.time.LocalDate date,
                    @Param("P_UPDATED") java.time.LocalDateTime updated,
                    @Param("P_CREATED") java.sql.Timestamp created,
                    @Param("P_BYTES") byte[] bytes
                ) {}
                """);
        Path first = source("Catalog", """
                @DbClient public interface Catalog {
                    @Call("ROUND_TRIP") Values update(Values input);
                    @Call("FETCH_VALUES") Values fetch();
                }
                """);
        Path second = source("Maintenance", """
                @DbClient public interface Maintenance {
                    @Call("REFRESH") void refresh();
                    @Call("REFRESH_ONE") void refresh(@Param("P_ID") Long id);
                }
                """);
        Path mapper = source("ViewMapper", """
                @org.mapstruct.Mapper
                public interface ViewMapper {
                    record View(String label, Long id) {}
                    View toView(Values source);
                }
                """);
        compile(true, record, first, second, mapper);
        for (String implementation : List.of("CatalogImpl", "MaintenanceImpl", "ViewMapperImpl")) {
            assertTrue(Files.exists(directory.resolve("sample/" + implementation + ".class")));
        }
        assertFalse(Files.readString(directory.resolve("sample/CatalogImpl.java")).contains("jakarta."));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("invalidClients")
    void rejectsInvalidDeclarations(String declaration, String expected) throws IOException {
        String diagnostics = compile(false, source("Bad", declaration));
        assertTrue(diagnostics.contains(expected), diagnostics);
        assertFalse(Files.exists(directory.resolve("sample/BadImpl.java")));
    }

    static Stream<Arguments> invalidClients() {
        return Stream.of(
                Arguments.of("@DbClient class Bad {}", "top-level interface"),
                Arguments.of("interface Bad { @Call(\"X\") void x(); }", "enclosing @DbClient"),
                Arguments.of("@DbClient interface Bad<T> {}", "non-generic"),
                Arguments.of("@DbClient interface Bad extends Runnable {}", "superinterfaces"),
                Arguments.of("@DbClient interface Bad {}", "at least one"),
                bad("void run();", "Add @Call"),
                bad("@Call(\"X\") default void run() {}", "only on abstract"),
                bad("@Call(\"A.B.C\") void run();", "Invalid @Call"),
                bad("@Call(\"X(); END;\") void run();", "Invalid @Call"),
                bad("@Call(\"X\") void run(Long id);", "Add @Param to id"),
                bad("@Call(\"X\") void run(@Param(\"P.ID\") Long id);", "Invalid @Param"),
                bad("@Call(\"X\") void run(@Param(\"P\") long id);", "Unsupported Java type long"),
                bad("@Call(\"X\") void run(@Param(\"P\") java.util.UUID id);", "Unsupported Java type java.util.UUID"),
                bad("@Call(\"X\") void run(@Param(\"P\") Long id, @Param(\"p\") Long other);", "Duplicate input"),
                bad("@Call(\"X\") void run(@Param(\"P\") Long id, R r); record R(@Param(\"p\") Long id) {}", "Duplicate input"),
                bad("@Call(\"X\") R run(); record R(@Param(\"P\") Long x, @Param(\"p\") Long y) {}", "Duplicate output"),
                bad("@Call(\"X\") R run(@Param(\"P\") Long id); record R(@Param(\"p\") String id) {}", "Incompatible IN OUT"),
                bad("@Call(\"X\") R run(); record R(String name) {}", "Add @Param to name"),
                bad("@Call(\"X\") void run(R r); record R(String name) {}", "Add @Param to name"),
                bad("@Call(\"X\") void run(@Param(\"P\") R r); record R(@Param(\"P\") String name) {}", "Move @Param"),
                bad("@Call(\"X\") R run(); record R() {}", "at least one @Param"),
                bad("@Call(\"X\") String run();", "Return void or a record"),
                bad("@Call(\"X\") void run(String... names);", "fixed arguments"),
                bad("@Call(\"X\") <T> void run(T value);", "non-generic method"));
    }

    private static Arguments bad(String members, String expected) {
        return Arguments.of("@DbClient interface Bad { " + members + " }", expected);
    }

    private Path source(String name, String code) throws IOException {
        return Files.writeString(directory.resolve(name + ".java"), HEADER + code);
    }

    private String compile(boolean expected, Path... files) throws IOException {
        var compiler = ToolProvider.getSystemJavaCompiler();
        var diagnostics = new StringWriter();
        String classpath = System.getProperty("surefire.test.class.path", System.getProperty("java.class.path"));
        var options = List.of("--release", "17", "-d", directory.toString(), "-classpath", classpath + File.pathSeparator + directory,
                "-processor", CalloraProcessor.class.getName() + ",org.mapstruct.ap.MappingProcessor");
        try (var manager = compiler.getStandardFileManager(null, null, null)) {
            var task = compiler.getTask(diagnostics, manager, null, options, null, manager.getJavaFileObjects(files));
            assertEquals(expected, task.call(), diagnostics::toString);
        }
        return diagnostics.toString();
    }

    @SuppressWarnings("unchecked")
    private Object runConsumer(DataSource source) throws Exception {
        URL[] classes = {directory.toUri().toURL()};
        try (var loader = new URLClassLoader(classes, getClass().getClassLoader())) {
            Object consumer = loader.loadClass("sample.Consumer").getConstructor().newInstance();
            assertInstanceOf(Function.class, consumer);
            return ((Function<DataSource, ?>) consumer).apply(source);
        }
    }
}
