package com.learning.order.service;

import com.learning.order.model.OrderStatus;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static com.learning.order.service.OrderService.nextStatus;

class OrderServiceTest {
    @Test
    void successfulSaga() {
        assertEquals(OrderStatus.CONFIRMED,
                nextStatus(nextStatus(OrderStatus.PENDING, "STOCK_RESERVED"), "PAYMENT_APPROVED"));
    }

    @Test
    void compensation() {
        assertEquals(OrderStatus.CANCELLED,
                nextStatus(nextStatus(nextStatus(OrderStatus.PENDING, "STOCK_RESERVED"), "PAYMENT_DECLINED"),
                        "STOCK_RELEASED"));
    }

    @Test
    void duplicateAndRejected() {
        assertEquals(OrderStatus.REJECTED,
                nextStatus(nextStatus(OrderStatus.PENDING, "STOCK_REJECTED"), "STOCK_RESERVED"));
        assertEquals(OrderStatus.AWAITING_PAYMENT, nextStatus(OrderStatus.AWAITING_PAYMENT, "STOCK_RESERVED"));
    }
}
