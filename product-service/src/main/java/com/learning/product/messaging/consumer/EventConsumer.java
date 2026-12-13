package com.learning.product.messaging.consumer;

import com.learning.product.service.ProductService;
import com.learning.product.messaging.event.OrderEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.*;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class EventConsumer {
    private final ProductService service;
    private final ObjectMapper json;
    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);

    public EventConsumer(ProductService service, ObjectMapper json) {
        this.service = service;
        this.json = json;
    }

    @KafkaListener(topics = "order-events")
    public void consume(String payload) throws Exception {
        var e = json.readValue(payload, OrderEvent.class);
        try (var scope = MDC.putCloseable("correlationId", e.correlationId())) {
            log.info("Received event type={} orderId={} eventId={}", e.type(), e.orderId(), e.eventId());
            service.onEvent(e);
        }
    }
}
