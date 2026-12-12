package com.learning.payment.domain;

import java.util.UUID;

/**
 * Explicit wire contract; no shared Java domain library between services. Amount is in minor currency units.
 */
public record OrderEvent(UUID eventId, UUID orderId, long productId, int quantity, long amountCents,
                         boolean simulateDecline, String type, String correlationId) {
    public OrderEvent next(String nextType) {
        return new OrderEvent(UUID.randomUUID(), orderId, productId, quantity, amountCents, simulateDecline, nextType,
                correlationId);
    }
}
