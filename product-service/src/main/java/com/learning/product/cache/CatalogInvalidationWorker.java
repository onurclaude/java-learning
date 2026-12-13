package com.learning.product.cache;

import com.learning.product.repository.ProductRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class CatalogInvalidationWorker {

    private final ProductRepository products;
    private final RedisCatalogCache cache;

    public CatalogInvalidationWorker(ProductRepository products, RedisCatalogCache cache) {
        this.products = products;
        this.cache = cache;
    }

    @Scheduled(fixedDelay = 2000)
    public void retry() {
        for (var pending : products.pendingInvalidations()) {
            if (!cache.invalidate(pending.productId())) {
                return;
            }
            products.completeInvalidation(pending.productId(), pending.generation());
        }
    }
}
