package com.learning.order.service;

import com.learning.order.messaging.event.OrderEvent;
import com.learning.order.messaging.producer.OutboxPublisher;
import com.learning.order.repository.OrderRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SagaRecovery {

    private static final Logger log = LoggerFactory.getLogger(SagaRecovery.class);
    private final OrderRepository orders;
    private final OutboxPublisher outbox;
    private final MeterRegistry metrics;
    private final int timeoutSeconds;

    public SagaRecovery(
            OrderRepository orders, OutboxPublisher outbox, MeterRegistry metrics,
            @Value("${saga.recovery.timeout-seconds:120}") int timeoutSeconds
    ) {
        this.orders = orders;
        this.outbox = outbox;
        this.metrics = metrics;
        this.timeoutSeconds = Math.max(5, timeoutSeconds);
        metrics.gauge("saga.recovery.exhausted", orders, OrderRepository::exhaustedCount);
    }

    @Scheduled(fixedDelayString = "${saga.recovery.interval-ms:30000}")
    @Transactional
    public void recover() {
        for (var o : orders.lockStalled(timeoutSeconds)) {
            // Re-drive the original immutable command, never invent a payment result or cancel on timeout.
            outbox.enqueue(new OrderEvent(UUID.randomUUID(), o.id(), o.productId(), o.quantity(),
                    o.amountCents(), o.simulateDecline(), "ORDER_CREATED", o.correlationId(), o.userId()));
            orders.recordRecovery(o.id());
            metrics.counter("saga.recovery.attempts").increment();
            log.warn("Re-driving stalled saga orderId={} status={}", o.id(), o.status());
        }
    }
}
