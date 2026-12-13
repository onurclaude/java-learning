package com.learning.payment.service;

import com.learning.payment.messaging.producer.OutboxPublisher;
import com.learning.payment.repository.PaymentRepository;

import com.learning.payment.messaging.event.OrderEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final OutboxPublisher outbox;

    public PaymentService(PaymentRepository payments, OutboxPublisher outbox) {
        this.payments = payments;
        this.outbox = outbox;
    }

    @Transactional
    public void onEvent(OrderEvent e) {
        if (!e.type().equals("STOCK_RESERVED")) {
            return;
        }
        String status = e.simulateDecline() ? "DECLINED" : "APPROVED";
        if (!payments.insert(e.orderId(), e.amountCents(), status, e.userId())) {
            var existing = payments.findForEvent(e.orderId()).orElseThrow();
            if (!Objects.equals(existing.get("user_id"), e.userId())
                    || ((Number) existing.get("amount_cents")).longValue() != e.amountCents()
                    || !status.equals(existing.get("status"))) {
                throw new IllegalArgumentException("Payment replay does not match stored payment");
            }
        }
        // Re-emit the durable outcome on duplicate delivery; do not charge a second time.
        outbox.enqueue(nextEvent(e, "DECLINED".equals(status) ? "PAYMENT_DECLINED" : "PAYMENT_APPROVED"));
    }

    public Map<String, Object> get(UUID id, UUID userId) {
        return payments.find(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
    }

    private OrderEvent nextEvent(OrderEvent event, String type) {
        return new OrderEvent(java.util.UUID.randomUUID(), event.orderId(), event.productId(), event.quantity(),
                event.amountCents(), event.simulateDecline(), type, event.correlationId(), event.userId());
    }
}
