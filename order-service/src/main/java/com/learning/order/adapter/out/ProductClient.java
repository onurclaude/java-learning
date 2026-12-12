package com.learning.order.adapter.out;

import com.learning.order.application.ProductCatalog;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.*;

@FeignClient(name = "product", url = "${PRODUCT_URL:http://localhost:8082}")
public interface ProductClient {
    @GetMapping("/internal/products/{id}")
    ProductCatalog.Product get(@PathVariable("id") long id);
}
