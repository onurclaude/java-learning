package com.learning.payment.repository;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class PaymentRepository {

    private final JdbcTemplate db;

    public PaymentRepository(JdbcTemplate db) {
        this.db = db;
    }

    public boolean insert(UUID id, long amount, String status, UUID userId) {
        return db.update("""
                insert into payments(order_id,amount_cents,status,user_id)
                values(?,?,?,?) on conflict do nothing
                """, id, amount, status, userId) == 1;
    }

    public Optional<Map<String, Object>> findForEvent(UUID id) {
        return db.queryForList("select * from payments where order_id=?", id).stream().findFirst();
    }

    public Optional<Map<String, Object>> find(UUID id, UUID userId) {
        return db.queryForList("select * from payments where order_id=? and user_id=?", id, userId)
                .stream().findFirst();
    }
}
