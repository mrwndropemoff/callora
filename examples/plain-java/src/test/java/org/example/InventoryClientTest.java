package org.example;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.Types;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InventoryClientTest {
    @Test
    void usesOnePlaceholderForQuantityAndReturnsResultsInRecordOrder() throws Exception {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        CallableStatement statement = mock(CallableStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.prepareCall("BEGIN STOCK.ADJUST(P_PRODUCT_ID => ?, P_QUANTITY => ?, P_STATUS => ?); END;"))
                .thenReturn(statement);
        when(statement.getString(3)).thenReturn("ADJUSTED");
        when(statement.getBigDecimal(2)).thenReturn(BigDecimal.TEN);

        InventoryClient client = new InventoryClientImpl(dataSource);
        InventoryClient.StockResult result = client.adjust(9L, BigDecimal.ONE);

        assertEquals(new InventoryClient.StockResult("ADJUSTED", BigDecimal.TEN), result);
        verify(statement).setLong(1, 9L);
        verify(statement).setBigDecimal(2, BigDecimal.ONE);
        verify(statement).registerOutParameter(2, Types.NUMERIC);
        verify(statement).registerOutParameter(3, Types.VARCHAR);
        verify(statement).execute();
        verify(statement).close();
        verify(connection).close();
    }
}
