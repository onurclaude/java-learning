package com.learning.order.client;

import com.learning.order.dto.ProductResponse;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import feign.FeignException;

@Component
public class ProductClientService {
    private final ProductClient client;
    private final CircuitBreakerRegistry breakers;

    public ProductClientService(ProductClient client, CircuitBreakerRegistry breakers) {
        this.client = client;
        this.breakers = breakers;
    }

    public ProductResponse get(long id, String token) {
        try {
            return breakers.circuitBreaker("product").executeSupplier(() -> client.get(id, "Bearer " + token));
        } catch (FeignException.NotFound ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Product service unavailable", ex);
        }
    }
}
