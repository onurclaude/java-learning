package com.learning.order.adapter.out;

import com.learning.order.application.OrderRepository;
import com.learning.order.domain.OrderStatus;
import org.springframework.jdbc.core.*;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
public class JdbcOrders implements OrderRepository {
    private final JdbcTemplate db;

    public JdbcOrders(JdbcTemplate db) {
        this.db = db;
    }

    private final RowMapper<Order> mapper = (rs, n) -> new Order(rs.getObject("id", UUID.class),
            rs.getLong("product_id"), rs.getInt("quantity"), rs.getLong("amount_cents"),
            rs.getBoolean("simulate_decline"), OrderStatus.valueOf(rs.getString("status")),
            rs.getString("correlation_id"));

    public Optional<Order> byKey(String key) {
        return db.query("select * from orders where request_key=?", mapper, key).stream().findFirst();
    }

    public Optional<Order> lock(UUID id) {
        return db.query("select * from orders where id=? for update", mapper, id).stream().findFirst();
    }

    public boolean insert(Order o, String key) {
        int n = db.update(
                "insert into orders(id,request_key,product_id,quantity,amount_cents,simulate_decline,status,correlation_id) values(?,?,?,?,?,?,?,?) on conflict(request_key) do nothing",
                o.id(), key, o.productId(), o.quantity(), o.amountCents(), o.simulateDecline(), o.status().name(),
                o.correlationId());
        if (n == 1)
            db.update("insert into order_view(id,product_id,quantity,amount_cents,status) values(?,?,?,?,?)", o.id(),
                    o.productId(), o.quantity(), o.amountCents(), o.status().name());
        return n == 1;
    }

    public void transition(UUID id, OrderStatus s) {
        db.update("update orders set status=? where id=?", s.name(), id);
        db.update("update order_view set status=?,updated_at=now() where id=?", s.name(), id);
    }

    public Optional<Map<String, Object>> view(UUID id) {
        return db.queryForList("select * from order_view where id=?", id).stream().findFirst();
    }
}
