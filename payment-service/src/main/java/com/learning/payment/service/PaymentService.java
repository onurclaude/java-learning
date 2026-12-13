package com.learning.payment.service;

import com.learning.payment.messaging.producer.OutboxPublisher;
import com.learning.payment.repository.PaymentRepository;

import com.learning.payment.messaging.event.OrderEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.*;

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
        boolean declined = e.simulateDecline();
        if (payments.insert(e.orderId(), e.amountCents(), declined ? "DECLINED" : "APPROVED", e.userId())) {
            outbox.enqueue(nextEvent(e, declined ? "PAYMENT_DECLINED" : "PAYMENT_APPROVED"));
        }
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
