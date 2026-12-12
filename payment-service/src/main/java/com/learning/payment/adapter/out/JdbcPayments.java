package com.learning.payment.adapter.out;

import com.learning.payment.application.PaymentRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class JdbcPayments implements PaymentRepository {
    private final JdbcTemplate db;

    public JdbcPayments(JdbcTemplate db) {
        this.db = db;
    }

    public boolean insert(UUID id, long amount, String status) {
        return db.update("insert into payments(order_id,amount_cents,status) values(?,?,?) on conflict do nothing", id,
                amount, status) == 1;
    }

    public Optional<Map<String, Object>> find(UUID id) {
        return db.queryForList("select * from payments where order_id=?", id).stream().findFirst();
    }
}
