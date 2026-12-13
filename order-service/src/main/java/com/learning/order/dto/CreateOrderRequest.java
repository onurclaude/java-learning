package com.learning.order.dto;

import jakarta.validation.constraints.*;

public record CreateOrderRequest(@Positive long productId, @Min(1) @Max(1000) int quantity, boolean simulateDecline) {
}
