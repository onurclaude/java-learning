package com.learning.payment.application;

import com.learning.payment.domain.OrderEvent;

public interface EventPublisher {
    void enqueue(OrderEvent event);
}
