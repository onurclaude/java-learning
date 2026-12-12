package com.learning.product.application;

import java.util.*;

public interface Inventory {
    record Product(long id, String name, long priceCents) {
    }

    Optional<Product> catalog(long id);

    Optional<Integer> stock(long id);

    boolean startReservation(UUID order, long product, int quantity);

    boolean reserve(long product, int quantity);

    void finishReservation(UUID order, boolean reserved);

    Optional<Reservation> release(UUID order);

    record Reservation(long product, int quantity) {
    }

    void restore(Reservation r);

    boolean updateCatalog(long id, String name, long cents);
}
