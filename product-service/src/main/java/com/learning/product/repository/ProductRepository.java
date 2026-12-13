package com.learning.product.repository;

import com.learning.product.dto.ProductResponse;
import com.learning.product.model.Reservation;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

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

    public boolean startReservation(UUID order, long product, int quantity) {
        return db.update(
                "insert into reservations(order_id,product_id,quantity,status) values(?,?,?,'PENDING') on conflict do nothing",
                order, product, quantity) == 1;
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

    public boolean updateCatalog(long id, String name, long cents) {
        return db.update("update products set name=?,price_cents=? where id=?", name, cents, id) == 1;
    }
}
