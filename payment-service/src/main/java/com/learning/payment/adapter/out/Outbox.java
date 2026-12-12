package com.learning.payment.adapter.out;

import com.learning.payment.application.EventPublisher;
import com.learning.payment.domain.OrderEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import io.opentelemetry.api.GlobalOpenTelemetry;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.Scope;
import io.opentelemetry.context.propagation.TextMapGetter;
import io.opentelemetry.api.trace.Span;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.concurrent.TimeUnit;

@Component
public class Outbox implements EventPublisher {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    private final KafkaTemplate<String, String> kafka;

    public Outbox(JdbcTemplate db, ObjectMapper json, KafkaTemplate<String, String> kafka) {
        this.db = db;
        this.json = json;
        this.kafka = kafka;
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void enqueue(OrderEvent e) {
        try {
            Map<String, String> carrier = new HashMap<>();
            GlobalOpenTelemetry.getPropagators().getTextMapPropagator().inject(Context.current(), carrier, Map::put);
            db.update("insert into outbox(id,aggregate_id,payload,trace_context) values (?,?,?,?)", e.eventId(),
                    e.orderId(), json.writeValueAsString(e), json.writeValueAsString(carrier));
        } catch (Exception ex) {
            throw new IllegalStateException("Cannot persist outbox", ex);
        }
    }

    private record Pending(UUID id, UUID aggregateId, String payload, String trace) {
    }

    private static final TextMapGetter<Map<String, String>> GETTER = new TextMapGetter<>() {
        public Iterable<String> keys(Map<String, String> m) {
            return m.keySet();
        }

        public String get(Map<String, String> m, String key) {
            return m == null ? null : m.get(key);
        }
    };

    @Scheduled(fixedDelay = 1000)
    @Transactional
    public void relay() {
        var pending = db.query(
                "select id,aggregate_id,payload,trace_context from outbox where published_at is null order by created_at limit 20 for update skip locked",
                (rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4)));
        for (var p : pending) {
            try {
                Map<String, String> carrier = json.readValue(p.trace(), new TypeReference<Map<String, String>>() {
                });
                Context parent = GlobalOpenTelemetry.getPropagators()
                        .getTextMapPropagator()
                        .extract(Context.root(), carrier, GETTER);
                Span span = GlobalOpenTelemetry.getTracer("learning.outbox")
                        .spanBuilder("outbox.publish")
                        .setParent(parent)
                        .startSpan();
                try (Scope scope = span.makeCurrent()) {
                    kafka.send("order-events", p.aggregateId().toString(), p.payload()).get(10, TimeUnit.SECONDS);
                    db.update("update outbox set published_at=now() where id=?", p.id());
                } catch (Exception ex) {
                    span.recordException(ex);
                    throw ex;
                } finally {
                    span.end();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(ex);
            } catch (Exception ex) {
                throw new IllegalStateException("Outbox relay will retry", ex);
            }
        }
    }
}
