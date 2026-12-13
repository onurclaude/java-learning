package com.learning.order.controller;

import com.learning.order.service.OrderService;
import jakarta.validation.Valid;
import com.learning.order.dto.CreateOrderRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;
import org.springframework.web.server.ResponseStatusException;
import org.slf4j.*;

import java.util.*;

@RestController
@RequestMapping("/api/orders")
public class OrderController {
    private final OrderService service;
    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, UUID>> create(@RequestHeader("Idempotency-Key") String key,
                                                    @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
                                                    @Valid @RequestBody CreateOrderRequest body) {
        if (key.isBlank() || key.length() > 128)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        String id = correlation == null || correlation.isBlank() || correlation.length() > 128 ?
                UUID.randomUUID().toString() :
                correlation;
        try (var scope = MDC.putCloseable("correlationId", id)) {
            var orderId = service.create(key, body.productId(), body.quantity(), body.simulateDecline(), id);
            log.info("Accepted orderId={}", orderId);
            return ResponseEntity.accepted().header("X-Correlation-ID", id).body(Map.of("orderId", orderId));
        }
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id) {
        return service.get(id);
    }
}
