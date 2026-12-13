package com.learning.order.client;

import com.learning.order.dto.ProductResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;

@FeignClient(name = "product", url = "${PRODUCT_URL:http://localhost:8082}")
public interface ProductClient {

    @GetMapping("/internal/products/{id}")
    ProductResponse get(@PathVariable("id") long id, @RequestHeader("Authorization") String authorization);
}
