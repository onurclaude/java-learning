package com.learning.payment.messaging.event;

import java.util.UUID;

// Null userId is accepted only for historical events, whose records are not publicly readable.
public record OrderEvent(
        UUID eventId,
        UUID orderId,
        long productId,
        int quantity,
        long amountCents,
        boolean simulateDecline,
        String type,
        String correlationId,
        UUID userId
) {
}
