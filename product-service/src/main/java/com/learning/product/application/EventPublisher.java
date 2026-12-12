package com.learning.product.application;

import com.learning.product.domain.OrderEvent;

public interface EventPublisher {
    void enqueue(OrderEvent event);
}
