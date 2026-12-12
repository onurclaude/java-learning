package com.learning.product.application;

import com.learning.product.domain.OrderEvent;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class ProductService {
    private final Inventory inventory;
    private final CatalogCache cache;
    private final EventPublisher outbox;
    // Bounded striped locks coalesce misses in this JVM; not a distributed lock.
    private final Object[] stripes = new Object[64];

    public ProductService(Inventory inventory, CatalogCache cache, EventPublisher outbox) {
        this.inventory = inventory;
        this.cache = cache;
        this.outbox = outbox;
        java.util.Arrays.setAll(stripes, i -> new Object());
    }

    public Inventory.Product catalog(long id) {
        var hit = cache.get(id);
        if (hit.isPresent()) return hit.get();
        synchronized (stripes[Math.floorMod(id, stripes.length)]) {
            return cache.get(id).orElseGet(() -> {
                var p = inventory.catalog(id).orElseThrow(() -> missing());
                cache.put(p);
                return p;
            });
        }
    }

    public int stock(long id) {
        return inventory.stock(id).orElseThrow(() -> missing());
    }

    public void update(long id, String name, long cents) {
        synchronized (stripes[Math.floorMod(id, stripes.length)]) {
            if (!inventory.updateCatalog(id, name, cents)) throw missing();
            cache.evict(id);
        }
    }

    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
    }

    @Transactional
    public void onEvent(OrderEvent e) {
        switch (e.type()) {
            case "ORDER_CREATED" -> {
                if (!inventory.startReservation(e.orderId(), e.productId(), e.quantity())) return;
                boolean success = inventory.reserve(e.productId(), e.quantity());
                inventory.finishReservation(e.orderId(), success);
                outbox.enqueue(e.next(success ? "STOCK_RESERVED" : "STOCK_REJECTED"));
            }
            case "PAYMENT_DECLINED" -> inventory.release(e.orderId()).ifPresent(r -> {
                inventory.restore(r);
                outbox.enqueue(e.next("STOCK_RELEASED"));
            });
            default -> {
            }
        }
    }
}
