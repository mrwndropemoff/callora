package org.example;

import io.github.mrwndropemoff.callora.CalloraConfig;
import io.github.mrwndropemoff.callora.ProcedureExecutionException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import oracle.jdbc.pool.OracleDataSource;
import org.example.ItemClient.Item;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OracleFreeIT {
    private static InventoryClient inventory;
    private static ItemClient items;

    @BeforeAll
    static void installFixtures() throws Exception {
        String port = System.getenv("CALLORA_TEST_PORT");
        String schema = System.getenv("APP_USER");
        assertTrue(port != null && port.matches("[0-9]{1,5}"), "Start with test-oracle.sh");
        assertTrue(schema != null && schema.matches("CALLORA_[0-9A-F]{12}"), "Expected a disposable user");

        var dataSource = new OracleDataSource();
        dataSource.setURL("jdbc:oracle:thin:@//127.0.0.1:" + port + "/FREEPDB1");
        dataSource.setUser(schema);
        dataSource.setPassword(System.getenv("APP_USER_PASSWORD"));

        try (var resource = OracleFreeIT.class.getResourceAsStream("/inventory.sql");
             var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            String fixtures = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
            for (String ddl : fixtures.split("(?m)^/\\s*$")) {
                if (!ddl.isBlank()) {
                    statement.execute(ddl.strip());
                }
            }
        }
        inventory = new InventoryClientImpl(dataSource, CalloraConfig.from(schema, "oracle", false));
        items = new ItemClientImpl(dataSource);
    }

    @Test
    void executesNoArgumentStandaloneProcedure() {
        inventory.checkInventory();
    }

    @Test
    void bindsByNameEvenWhenPackageSignatureOrderDiffers() {
        assertEquals(new InventoryClient.StockResult("ADJUSTED", BigDecimal.TEN),
                inventory.adjust(9L, BigDecimal.ONE));
        assertEquals(new InventoryClient.StockResult("INITIALIZED", BigDecimal.valueOf(9)),
                inventory.adjust(9L, null));
    }

    @Test
    void preservesOracleErrorCode() {
        var error = assertThrows(ProcedureExecutionException.class, () -> inventory.adjust(null, null));
        assertEquals(20001, error.getErrorCode());
    }

    @Test
    void preservesNullsForEveryType() {
        var empty = new Item(null, null, null, null, null, null, null, null, null);
        assertEquals(empty, items.copy(empty));
    }

    @Test
    void roundTripsAllSupportedTypes() {
        var received = LocalDate.of(2024, 2, 29);
        var packed = LocalDateTime.of(2024, 3, 1, 10, 5, 30, 123456000);
        var scanned = Timestamp.valueOf(packed.plusHours(1));
        var input = new Item("Tape", new BigDecimal("8.25"), 10, 4_000_000_000L, 1.25,
                received, packed, scanned, new byte[]{0, 1, -1});
        var output = items.copy(input);
        assertEquals(input.label(), output.label());
        assertEquals(0, input.price().compareTo(output.price()));
        assertEquals(input.count(), output.count());
        assertEquals(input.id(), output.id());
        assertEquals(input.weight(), output.weight());
        assertEquals(input.received(), output.received());
        assertEquals(input.packed(), output.packed());
        assertEquals(input.scanned(), output.scanned());
        assertArrayEquals(input.tag(), output.tag());
    }
}
