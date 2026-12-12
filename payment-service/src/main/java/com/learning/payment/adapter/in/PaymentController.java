package com.learning.payment.adapter.in;

import com.learning.payment.application.PaymentService;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/payments")
public class PaymentController {
    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @GetMapping("/{orderId}")
    public Map<String, Object> get(@PathVariable UUID orderId) {
        return service.get(orderId);
    }
}
