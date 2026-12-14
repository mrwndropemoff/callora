package org.example;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.DbClient;
import io.github.mrwndropemoff.callora.Param;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;

@DbClient
public interface ItemClient {
    @Call("COPY_ITEM")
    Item copy(Item item);

    record Item(
            @Param("P_LABEL") String label,
            @Param("P_PRICE") BigDecimal price,
            @Param("P_COUNT") Integer count,
            @Param("P_ID") Long id,
            @Param("P_WEIGHT") Double weight,
            @Param("P_RECEIVED") LocalDate received,
            @Param("P_PACKED") LocalDateTime packed,
            @Param("P_SCANNED") Timestamp scanned,
            @Param("P_TAG") byte[] tag) {}
}
