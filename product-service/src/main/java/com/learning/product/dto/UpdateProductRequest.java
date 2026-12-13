package com.learning.product.dto;

import jakarta.validation.constraints.*;

public record UpdateProductRequest(@NotBlank @Size(max = 120) String name, @PositiveOrZero long priceCents) {
}
