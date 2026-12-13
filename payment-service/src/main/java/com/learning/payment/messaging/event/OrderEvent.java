package com.learning.payment.messaging.event;

import java.util.UUID;

/**
 * Explicit wire contract; no shared Java model library between services. Amount is in minor currency units.
 */
public record OrderEvent(UUID eventId, UUID orderId, long productId, int quantity, long amountCents,
                         boolean simulateDecline, String type, String correlationId) {
}
