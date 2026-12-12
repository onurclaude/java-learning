package com.learning.order.adapter.out;

import com.learning.order.application.ProductCatalog;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import feign.FeignException;

@Component
public class RemoteCatalog implements ProductCatalog {
    private final ProductClient client;
    private final CircuitBreakerRegistry breakers;

    public RemoteCatalog(ProductClient client, CircuitBreakerRegistry breakers) {
        this.client = client;
        this.breakers = breakers;
    }

    public Product get(long id) {
        try {
            return breakers.circuitBreaker("product").executeSupplier(() -> client.get(id));
        } catch (FeignException.NotFound ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product service unavailable", ex);
        }
    }
}
