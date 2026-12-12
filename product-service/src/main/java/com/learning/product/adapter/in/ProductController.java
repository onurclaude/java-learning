package com.learning.product.adapter.in;

import com.learning.product.application.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.HttpStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.Map;

@RestController
public class ProductController {
    private final ProductService service;

    public ProductController(ProductService service) {
        this.service = service;
    }

    @GetMapping({"/api/products/{id}", "/internal/products/{id}"})
    public Inventory.Product catalog(@PathVariable long id) {
        return service.catalog(id);
    }

    @GetMapping("/api/products/{id}/stock")
    public Map<String, Integer> stock(@PathVariable long id) {
        return Map.of("stock", service.stock(id));
    }

    public record Update(@NotBlank @Size(max = 120) String name, @PositiveOrZero long priceCents) {
    }

    @PutMapping("/api/products/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable long id, @Valid @RequestBody Update body) {
        service.update(id, body.name(), body.priceCents());
    }
}
