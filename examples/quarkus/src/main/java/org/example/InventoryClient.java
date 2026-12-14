package org.example;

import io.github.mrwndropemoff.callora.Call;
import io.github.mrwndropemoff.callora.DbClient;
import io.github.mrwndropemoff.callora.Param;

@DbClient
public interface InventoryClient {
    @Call("ADD_PRODUCT")
    void addProduct(@Param("P_ID") Long id);
}
