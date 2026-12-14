package org.example;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.DbClient;
import io.github.mrwndropemoff.callora.Param;
import java.math.BigDecimal;

@DbClient
public interface InventoryClient {
    @Call("STOCK.ADJUST")
    StockResult adjust(@Param("P_PRODUCT_ID") Long id, @Param("P_QUANTITY") BigDecimal quantity);

    record StockResult(@Param("P_STATUS") String status, @Param("p_quantity") BigDecimal updatedQuantity) {}

    @Call("CHECK_INVENTORY")
    void checkInventory();
}
