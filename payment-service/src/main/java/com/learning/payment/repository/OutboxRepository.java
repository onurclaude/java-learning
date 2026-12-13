package com.learning.payment.repository;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public class OutboxRepository {
    private final JdbcTemplate db;

    public OutboxRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insert(UUID id, UUID aggregateId, String payload, String trace) {
        db.update("insert into outbox(id,aggregate_id,payload,trace_context) values (?,?,?,?)", id, aggregateId,
                payload, trace);
    }

    public record Pending(UUID id, UUID aggregateId, String payload, String trace) {
    }

    public List<Pending> lockPending() {
        return db.query(
                "select id,aggregate_id,payload,trace_context from outbox where published_at is null order by created_at limit 20 for update skip locked",
                (rs, n) -> new Pending(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                        rs.getString(4)));
    }

    public void markPublished(UUID id) {
        db.update("update outbox set published_at=now() where id=?", id);
    }
}
