package com.learning.order.application;

import java.util.*;

import com.learning.order.domain.OrderStatus;

public interface OrderRepository {
    record Order(UUID id, long productId, int quantity, long amountCents, boolean simulateDecline, OrderStatus status,
                 String correlationId) {
    }

    Optional<Order> byKey(String key);

    Optional<Order> lock(UUID id);

    boolean insert(Order order, String key);

    void transition(UUID id, OrderStatus status);

    Optional<Map<String, Object>> view(UUID id);
}
