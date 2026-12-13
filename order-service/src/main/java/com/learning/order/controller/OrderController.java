package com.learning.order.controller;

import com.learning.order.dto.CreateOrderRequest;
import com.learning.order.service.OrderService;
import jakarta.validation.Valid;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);
    private final OrderService service;

    public OrderController(OrderService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<Map<String, UUID>> create(
            @RequestHeader("Idempotency-Key") String key,
            @RequestHeader(value = "X-Correlation-ID", required = false) String correlation,
            @Valid @RequestBody CreateOrderRequest body,
            @AuthenticationPrincipal Jwt jwt
    ) {
        if (key.isBlank() || key.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid Idempotency-Key");
        }
        String id = correlation != null && correlation.matches("[A-Za-z0-9._-]{1,128}")
                ? correlation
                : UUID.randomUUID().toString();
        try (var scope = MDC.putCloseable("correlationId", id)) {
            UUID orderId = service.create(
                    subject(jwt), key, body.productId(), body.quantity(), body.simulateDecline(), id,
                    jwt.getTokenValue()
            );
            log.info("Accepted orderId={}", orderId);
            return ResponseEntity.accepted().header("X-Correlation-ID", id).body(Map.of("orderId", orderId));
        }
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return service.get(id, subject(jwt));
    }

    private UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid user identity");
        }
    }
}
