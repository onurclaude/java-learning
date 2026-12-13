package com.learning.product.service;

import com.learning.product.messaging.producer.OutboxPublisher;
import com.learning.product.repository.ProductRepository;
import com.learning.product.cache.RedisCatalogCache;
import com.learning.product.dto.ProductResponse;

import com.learning.product.messaging.event.OrderEvent;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

@Service
public class ProductService {
    private final ProductRepository inventory;
    private final RedisCatalogCache cache;
    private final OutboxPublisher outbox;
    private final TransactionTemplate tx;

    public ProductService(
            ProductRepository inventory, RedisCatalogCache cache, OutboxPublisher outbox,
            PlatformTransactionManager manager
    ) {
        this.inventory = inventory;
        this.cache = cache;
        this.outbox = outbox;
        this.tx = new TransactionTemplate(manager);
    }

    public ProductResponse catalog(long id) {
        var hit = cache.get(id);
        if (hit.isPresent()) {
            return hit.get();
        }
        // Bounded wait; fall back to DB without populating the cache when Redis is unavailable or busy.
        for (int attempt = 0; attempt < 5; attempt++) {
            Optional<String> lease;
            try {
                lease = cache.acquire(id);
            } catch (RedisCatalogCache.CacheUnavailableException ex) {
                return authoritativeCatalog(id);
            }
            if (lease.isPresent()) {
                String token = lease.get();
                try {
                    return cache.get(id).orElseGet(() -> {
                        var product = authoritativeCatalog(id);
                        cache.put(product, token);
                        return product;
                    });
                } finally {
                    cache.release(id, token);
                }
            }
            try {
                Thread.sleep(40L + java.util.concurrent.ThreadLocalRandom.current().nextInt(40));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                break;
            }
            hit = cache.get(id);
            if (hit.isPresent()) {
                return hit.get();
            }
        }
        return authoritativeCatalog(id);
    }

    public ProductResponse authoritativeCatalog(long id) {
        return inventory.catalog(id).orElseThrow(this::missing);
    }

    public int stock(long id) {
        return inventory.stock(id).orElseThrow(() -> missing());
    }

    public void update(long id, String name, long cents) {
        UUID generation = UUID.randomUUID();
        tx.executeWithoutResult(status -> {
            if (!inventory.updateCatalog(id, name, cents)) {
                throw missing();
            }
            inventory.queueInvalidation(id, generation);
        });
        if (cache.invalidate(id)) {
            inventory.completeInvalidation(id, generation);
        }
    }

    private ResponseStatusException missing() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
    }

    @Transactional
    public void onEvent(OrderEvent e) {
        switch (e.type()) {
            case "ORDER_CREATED" -> reserve(e);
            case "PAYMENT_DECLINED" -> release(e);
            default -> {
            }
        }
    }

    private void reserve(OrderEvent e) {
        if (inventory.startReservation(e.orderId(), e.productId(), e.quantity(),
                e.userId(), e.amountCents(), e.simulateDecline())) {
            boolean success = inventory.reserve(e.productId(), e.quantity());
            inventory.finishReservation(e.orderId(), success);
            outbox.enqueue(nextEvent(e, success ? "STOCK_RESERVED" : "STOCK_REJECTED"));
            return;
        }
        var existing = inventory.findReservation(e.orderId()).orElseThrow();
        validateReservation(existing, e);
        // RELEASED was previously reserved; payment replay reproduces the original decline.
        switch (existing.status()) {
            case "RESERVED", "RELEASED" -> outbox.enqueue(nextEvent(e, "STOCK_RESERVED"));
            case "REJECTED" -> outbox.enqueue(nextEvent(e, "STOCK_REJECTED"));
            default -> throw new IllegalStateException("Unexpected reservation status");
        }
    }

    private void release(OrderEvent e) {
        var existing = inventory.findReservation(e.orderId()).orElseThrow();
        validateReservation(existing, e);
        if (!e.simulateDecline()) {
            throw new IllegalArgumentException("Unexpected decline");
        }
        if ("RESERVED".equals(existing.status())) {
            var reservation = inventory.release(e.orderId()).orElseThrow();
            inventory.restore(reservation);
        } else if (!"RELEASED".equals(existing.status())) {
            throw new IllegalStateException("Cannot release reservation in " + existing.status());
        }
        outbox.enqueue(nextEvent(e, "STOCK_RELEASED"));
    }

    private void validateReservation(ProductRepository.StoredReservation r, OrderEvent e) {
        if (r.productId() != e.productId() || r.quantity() != e.quantity()
                || !Objects.equals(r.userId(), e.userId())
                || (r.amountCents() != null && r.amountCents() != e.amountCents())
                || (r.simulateDecline() != null && r.simulateDecline() != e.simulateDecline())) {
            throw new IllegalArgumentException("Reservation replay does not match stored reservation");
        }
    }

    private OrderEvent nextEvent(OrderEvent event, String type) {
        return new OrderEvent(java.util.UUID.randomUUID(), event.orderId(), event.productId(), event.quantity(),
                event.amountCents(), event.simulateDecline(), type, event.correlationId(), event.userId());
    }
}
