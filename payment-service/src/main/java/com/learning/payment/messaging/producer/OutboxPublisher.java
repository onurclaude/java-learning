package com.learning.payment.messaging.producer;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.learning.payment.messaging.event.OrderEvent;
import com.learning.payment.repository.OutboxRepository;
import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
public class OutboxPublisher {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private final OutboxRepository repository;
    private final ObjectMapper json;
    private final KafkaTemplate<String, String> kafka;
    private final MeterRegistry metrics;

    public OutboxPublisher(
            OutboxRepository repository, ObjectMapper json, KafkaTemplate<String, String> kafka,
            MeterRegistry metrics
    ) {
        this.repository = repository;
        this.json = json;
        this.kafka = kafka;
        this.metrics = metrics;
        metrics.gauge("outbox.pending", repository, OutboxRepository::pendingCount);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void enqueue(OrderEvent e) {
        try {
            Map<String, String> carrier = new HashMap<>();
            GlobalOpenTelemetry.getPropagators().getTextMapPropagator().inject(Context.current(), carrier, Map::put);
            repository.insert(e.eventId(), e.orderId(), json.writeValueAsString(e), json.writeValueAsString(carrier));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot persist outbox", ex);
        }
    }

    private static final TextMapGetter<Map<String, String>> GETTER = new TextMapGetter<>() {
        public Iterable<String> keys(Map<String, String> m) {
            return m.keySet();
        }

        public String get(Map<String, String> m, String key) {
            return m == null ? null : m.get(key);
        }
    };

    @Scheduled(fixedDelay = 500)
    public void relay() {
        for (int i = 0; i < 20; i++) {
            var claimed = repository.claim();
            if (claimed.isEmpty()) {
                return;
            }
            var p = claimed.get();
            try {
                publish(p);
                repository.markPublished(p);
                metrics.counter("outbox.publish", "result", "success").increment();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                repository.retry(p);
                metrics.counter("outbox.publish", "result", "failure").increment();
                log.warn("Outbox event {} will retry: {}", p.id(), ex.getClass().getSimpleName());
                // A Kafka outage must not keep claiming and blocking every pending row in this cycle.
                return;
            }
        }
    }

    private void publish(OutboxRepository.Pending p) throws Exception {
        Map<String, String> carrier = json.readValue(p.trace(), new TypeReference<Map<String, String>>() {
        });
        Context parent = GlobalOpenTelemetry.getPropagators().getTextMapPropagator()
                .extract(Context.root(), carrier, GETTER);
        Span span = GlobalOpenTelemetry.getTracer("learning.outbox")
                .spanBuilder("outbox.publish").setParent(parent).startSpan();
        try (Scope scope = span.makeCurrent()) {
            kafka.send("order-events", p.aggregateId().toString(), p.payload()).get(15, TimeUnit.SECONDS);
        } catch (Exception ex) {
            span.recordException(ex);
            throw ex;
        } finally {
            span.end();
        }
    }
}
