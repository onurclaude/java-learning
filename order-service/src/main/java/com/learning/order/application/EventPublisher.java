package com.learning.order.application;

import com.learning.order.domain.OrderEvent;

public interface EventPublisher {
    void enqueue(OrderEvent event);
}
