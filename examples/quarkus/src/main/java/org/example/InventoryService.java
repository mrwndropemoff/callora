package org.example;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.transaction.Transactional;

@ApplicationScoped
public class InventoryService {
    @Inject
    InventoryClient client;

    @Transactional
    public void addProduct(long id) {
        client.addProduct(id);
    }
}
