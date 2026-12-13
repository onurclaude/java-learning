package com.learning.product.repository;

import com.learning.product.dto.ProductResponse;
import com.learning.product.model.Reservation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class ProductRepository {
    private final JdbcTemplate db;

    public ProductRepository(JdbcTemplate db) {
        this.db = db;
    }

    public Optional<ProductResponse> catalog(long id) {
        return db.query("select id,name,price_cents from products where id=?",
                (rs, n) -> new ProductResponse(rs.getLong(1), rs.getString(2), rs.getLong(3)), id).stream().findFirst();
    }

    public Optional<Integer> stock(long id) {
        return db.query("select stock from products where id=?", (rs, n) -> rs.getInt(1), id).stream().findFirst();
    }

    public boolean startReservation(
            UUID order, long product, int quantity, UUID userId, long amount, boolean decline
    ) {
        return db.update(
                """
                insert into reservations(order_id,product_id,quantity,status,user_id,amount_cents,simulate_decline)
                values(?,?,?,'PENDING',?,?,?) on conflict do nothing
                """, order, product, quantity, userId, amount, decline) == 1;
    }

    public record StoredReservation(
            long productId, int quantity, String status, UUID userId, Long amountCents, Boolean simulateDecline
    ) {
    }

    public Optional<StoredReservation> findReservation(UUID order) {
        return db.query("select * from reservations where order_id=? for update", (rs, n) ->
                new StoredReservation(rs.getLong("product_id"), rs.getInt("quantity"), rs.getString("status"),
                        rs.getObject("user_id", UUID.class), rs.getObject("amount_cents", Long.class),
                        rs.getObject("simulate_decline", Boolean.class)), order).stream().findFirst();
    }

    public boolean reserve(long product, int quantity) {
        return db.update("update products set stock=stock-? where id=? and stock>=?", quantity, product, quantity) == 1;
    }

    public void finishReservation(UUID order, boolean reserved) {
        db.update("update reservations set status=? where order_id=?", reserved ? "RESERVED" : "REJECTED", order);
    }

    public Optional<Reservation> release(UUID order) {
        return db.query(
                "update reservations set status='RELEASED' where order_id=? and status='RESERVED' returning product_id,quantity",
                (rs, n) -> new Reservation(rs.getLong(1), rs.getInt(2)), order).stream().findFirst();
    }

    public void restore(Reservation r) {
        db.update("update products set stock=stock+? where id=?", r.quantity(), r.product());
    }

    public record Invalidation(long productId, UUID generation) {
    }

    public void queueInvalidation(long id, UUID generation) {
        db.update("""
                insert into catalog_invalidation(product_id,generation) values(?,?)
                on conflict(product_id) do update set generation=excluded.generation,updated_at=now()
                """, id, generation);
    }

    public List<Invalidation> pendingInvalidations() {
        return db.query("""
                select product_id,generation from catalog_invalidation order by updated_at limit 20
                """, (rs, n) -> new Invalidation(rs.getLong(1), rs.getObject(2, UUID.class)));
    }

    public void completeInvalidation(long id, UUID generation) {
        db.update("delete from catalog_invalidation where product_id=? and generation=?", id, generation);
    }

    public boolean updateCatalog(long id, String name, long cents) {
        return db.update("update products set name=?,price_cents=? where id=?", name, cents, id) == 1;
    }
}
