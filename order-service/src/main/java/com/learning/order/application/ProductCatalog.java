package com.learning.order.application;

public interface ProductCatalog {
    record Product(long id, String name, long priceCents) {
    }

    Product get(long id);
}
