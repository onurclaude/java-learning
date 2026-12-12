package com.learning.order.domain;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OrderStatusTest {
    @Test
    void successfulSaga() {
        assertEquals(OrderStatus.CONFIRMED, OrderStatus.PENDING.on("STOCK_RESERVED").on("PAYMENT_APPROVED"));
    }

    @Test
    void compensation() {
        assertEquals(OrderStatus.CANCELLED,
                OrderStatus.PENDING.on("STOCK_RESERVED").on("PAYMENT_DECLINED").on("STOCK_RELEASED"));
    }

    @Test
    void duplicateAndRejected() {
        assertEquals(OrderStatus.REJECTED, OrderStatus.PENDING.on("STOCK_REJECTED").on("STOCK_RESERVED"));
        assertEquals(OrderStatus.AWAITING_PAYMENT, OrderStatus.AWAITING_PAYMENT.on("STOCK_RESERVED"));
    }
}
