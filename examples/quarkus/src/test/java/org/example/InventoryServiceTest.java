package org.example;

import io.github.mrwndropemoff.callora.CalloraConfig;
import io.github.mrwndropemoff.callora.ProcedureExecutionException;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import jakarta.transaction.UserTransaction;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@QuarkusTest
class InventoryServiceTest {
    @Inject
    InventoryService service;

    @Inject
    DataSource dataSource;

    @Inject
    UserTransaction transaction;

    @Test
    void generatedBeanUsesConfiguredSchemaAndManagedDataSource() {
        // H2 rejects Oracle syntax and includes the submitted statement in its diagnostic.
        var error = assertThrows(ProcedureExecutionException.class, () -> service.addProduct(7));
        assertEquals("ADD_PRODUCT", error.getProcedure());
        assertTrue(error.getCause().getMessage().contains("WAREHOUSE.ADD_PRODUCT(P_ID => ?)"));
    }

    @Test
    void generatedClientParticipatesInCallerTransaction() throws Exception {
        try (var connection = dataSource.getConnection(); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE products (id BIGINT PRIMARY KEY)");
        }
        // Stand in for ADD_PRODUCT with one H2 statement so we can observe transaction boundaries.
        var config = new CalloraConfig("", (schema, name, params) -> "INSERT INTO products VALUES (?)", false);
        InventoryClient client = new InventoryClientImpl(dataSource, config);
        transaction.begin();
        try {
            client.addProduct(7L);
            assertEquals(1, productCount());
        } finally {
            transaction.rollback();
        }
        assertEquals(0, productCount());
    }

    private int productCount() throws SQLException {
        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement();
             var rows = statement.executeQuery("SELECT COUNT(*) FROM products")) {
            rows.next();
            return rows.getInt(1);
        }
    }
}
