package com.learning.payment.application;

import com.learning.payment.domain.OrderEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.util.*;

@Service
public class PaymentService {
    private final PaymentRepository payments;
    private final EventPublisher outbox;

    public PaymentService(PaymentRepository payments, EventPublisher outbox) {
        this.payments = payments;
        this.outbox = outbox;
    }

    @Transactional
    public void onEvent(OrderEvent e) {
        if (!e.type().equals("STOCK_RESERVED")) return;
        boolean declined = e.simulateDecline();
        if (payments.insert(e.orderId(), e.amountCents(), declined ? "DECLINED" : "APPROVED"))
            outbox.enqueue(e.next(declined ? "PAYMENT_DECLINED" : "PAYMENT_APPROVED"));
    }

    public Map<String, Object> get(UUID id) {
        return payments.find(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment not found"));
    }
}
