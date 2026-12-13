package com.learning.product.controller;

import com.learning.product.service.ProductService;
import com.learning.product.dto.ProductResponse;
import com.learning.product.dto.UpdateProductRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;

import java.util.Map;

@RestController
public class ProductController {
    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping("/api/products/{id}")
    public ProductResponse catalog(@PathVariable long id) {
        return service.catalog(id);
    }

    @GetMapping("/internal/products/{id}")
    public ProductResponse authoritativeCatalog(@PathVariable long id) {
        return service.authoritativeCatalog(id);
    }

    @GetMapping("/api/products/{id}/stock")
    public Map<String, Integer> stock(@PathVariable long id) {
        return Map.of("stock", service.stock(id));
    }

    @PutMapping("/api/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable long id, @Valid @RequestBody UpdateProductRequest body) {
        service.update(id, body.name(), body.priceCents());
    }
}
