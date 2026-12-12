package com.learning.payment.application;

import java.util.*;

public interface PaymentRepository {
    boolean insert(UUID orderId, long amount, String status);

    Optional<Map<String, Object>> find(UUID orderId);
}
