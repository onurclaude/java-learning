package com.learning.order.model;

import java.util.UUID;

public record Order(
        UUID id,
        long productId,
        int quantity,
        long amountCents,
        boolean simulateDecline,
        OrderStatus status,
        String correlationId,
        UUID userId
) {
}
