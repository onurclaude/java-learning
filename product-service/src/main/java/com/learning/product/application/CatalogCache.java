package com.learning.product.application;

import java.util.Optional;

public interface CatalogCache {
    Optional<Inventory.Product> get(long id);

    void put(Inventory.Product product);

    void evict(long id);
}
