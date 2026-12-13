package com.learning.order.service;

import com.learning.order.messaging.producer.OutboxPublisher;

import com.learning.order.model.OrderStatus;
import com.learning.order.messaging.event.OrderEvent;
import com.learning.order.repository.OrderRepository;
import com.learning.order.client.ProductClientService;
import com.learning.order.model.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

@Service
public class OrderService {
    private final OrderRepository orders;
    private final ProductClientService catalog;
    private final OutboxPublisher outbox;
    private final org.springframework.transaction.support.TransactionTemplate tx;

    public OrderService(OrderRepository orders, ProductClientService catalog, OutboxPublisher outbox,
                        org.springframework.transaction.PlatformTransactionManager manager) {
        this.orders = orders;
        this.catalog = catalog;
        this.outbox = outbox;
        this.tx = new org.springframework.transaction.support.TransactionTemplate(manager);
    }

    public UUID create(
            UUID userId, String key, long productId, int quantity, boolean decline, String correlation, String token
    ) {
        var existing = orders.byKey(userId, key);
        if (existing.isPresent()) {
            return check(existing.get(), productId, quantity, decline);
        }
        // Remote HTTP call outside DB transaction.
        long amount = Math.multiplyExact(catalog.get(productId, token).priceCents(), quantity);
        return tx.execute(status -> {
            var o = new Order(UUID.randomUUID(), productId, quantity, amount, decline, OrderStatus.PENDING,
                    correlation, userId);
            if (!orders.insert(o, key)) {
                return check(orders.byKey(userId, key).orElseThrow(), productId, quantity, decline);
            }
            outbox.enqueue(
                    new OrderEvent(UUID.randomUUID(), o.id(), productId, quantity, amount, decline, "ORDER_CREATED",
                            correlation, userId));
            return o.id();
        });
    }

    private UUID check(Order o, long productId, int quantity, boolean decline) {
        if (o.productId() != productId || o.quantity() != quantity || o.simulateDecline() != decline) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Idempotency-Key already used with different payload");
        }
        return o.id();
    }

    @Transactional
    public void onEvent(OrderEvent event) {
        orders.lock(event.orderId()).ifPresent(o -> {
            if (!Objects.equals(o.userId(), event.userId()) || o.productId() != event.productId()
                    || o.quantity() != event.quantity() || o.amountCents() != event.amountCents()
                    || o.simulateDecline() != event.simulateDecline()) {
                throw new IllegalArgumentException("Event does not match order");
            }
            var next = nextStatus(o.status(), event.type());
            if (next != o.status()) {
                orders.transition(o.id(), next);
            }
        });
    }

    public Map<String, Object> get(UUID id, UUID userId) {
        return orders.view(id, userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order not found"));
    }

    static OrderStatus nextStatus(OrderStatus current, String event) {
        return switch (current) {
            case PENDING -> switch (event) {
                case "STOCK_RESERVED" -> OrderStatus.AWAITING_PAYMENT;
                case "STOCK_REJECTED" -> OrderStatus.REJECTED;
                default -> current;
            };
            case AWAITING_PAYMENT -> switch (event) {
                case "PAYMENT_APPROVED" -> OrderStatus.CONFIRMED;
                case "PAYMENT_DECLINED" -> OrderStatus.CANCELLING;
                default -> current;
            };
            case CANCELLING -> "STOCK_RELEASED".equals(event) ? OrderStatus.CANCELLED : current;
            default -> current;
        };
    }
}
