package com.learning.order.repository;

import com.learning.order.model.Order;
import com.learning.order.model.OrderStatus;
import java.util.List;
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
        db.update("update orders set status=?,status_updated_at=now(),recovery_attempts=0 where id=?",
                status.name(), id);
        db.update("update order_view set status=?,updated_at=now() where id=?", status.name(), id);
    }

    public List<Order> lockStalled(int timeoutSeconds) {
        return db.query("""
                select * from orders o
                where status in ('PENDING','AWAITING_PAYMENT','CANCELLING')
                  and status_updated_at < now() - ? * interval '1 second'
                  and (last_recovery_at is null or last_recovery_at < now() - ? * interval '1 second')
                  and recovery_attempts < 5
                  and not exists (select 1 from outbox x where x.aggregate_id=o.id and x.published_at is null)
                order by status_updated_at limit 20 for update skip locked
                """, mapper, timeoutSeconds, timeoutSeconds);
    }

    public void recordRecovery(UUID id) {
        db.update("update orders set last_recovery_at=now(),recovery_attempts=recovery_attempts+1 where id=?", id);
    }

    public long exhaustedCount() {
        return db.queryForObject("""
                select count(*) from orders where status in ('PENDING','AWAITING_PAYMENT','CANCELLING')
                and recovery_attempts >= 5
                """, Long.class);
    }

    public Optional<Map<String, Object>> view(UUID id, UUID userId) {
        return db.queryForList("select * from order_view where id=? and user_id=?", id, userId)
                .stream().findFirst();
    }
}
