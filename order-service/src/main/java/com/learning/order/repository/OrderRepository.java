package com.learning.order.repository;

import com.learning.order.model.Order;
import com.learning.order.model.OrderStatus;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class OrderRepository {

    private final JdbcTemplate db;

    public OrderRepository(JdbcTemplate db) {
        this.db = db;
    }

    private final RowMapper<Order> mapper = (rs, n) -> new Order(
            rs.getObject("id", UUID.class),
            rs.getLong("product_id"),
            rs.getInt("quantity"),
            rs.getLong("amount_cents"),
            rs.getBoolean("simulate_decline"),
            OrderStatus.valueOf(rs.getString("status")),
            rs.getString("correlation_id"),
            rs.getObject("user_id", UUID.class)
    );

    public Optional<Order> byKey(UUID userId, String key) {
        return db.query("select * from orders where user_id=? and request_key=?", mapper, userId, key)
                .stream().findFirst();
    }

    public Optional<Order> lock(UUID id) {
        return db.query("select * from orders where id=? for update", mapper, id).stream().findFirst();
    }

    public boolean insert(Order o, String key) {
        int n = db.update("""
                insert into orders(id,request_key,product_id,quantity,amount_cents,simulate_decline,
                                   status,correlation_id,user_id)
                values(?,?,?,?,?,?,?,?,?) on conflict(user_id,request_key) do nothing
                """,
                o.id(), key, o.productId(), o.quantity(), o.amountCents(), o.simulateDecline(),
                o.status().name(), o.correlationId(), o.userId()
        );
        if (n == 1) {
            db.update("""
                    insert into order_view(id,product_id,quantity,amount_cents,status,user_id)
                    values(?,?,?,?,?,?)
                    """, o.id(), o.productId(), o.quantity(), o.amountCents(), o.status().name(), o.userId());
        }
        return n == 1;
    }

    public void transition(UUID id, OrderStatus status) {
        db.update("update orders set status=? where id=?", status.name(), id);
        db.update("update order_view set status=?,updated_at=now() where id=?", status.name(), id);
    }

    public Optional<Map<String, Object>> view(UUID id, UUID userId) {
        return db.queryForList("select * from order_view where id=? and user_id=?", id, userId)
                .stream().findFirst();
    }
}
