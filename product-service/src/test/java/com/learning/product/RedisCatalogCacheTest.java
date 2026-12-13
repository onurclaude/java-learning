package com.learning.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.learning.product.cache.RedisCatalogCache;
import com.learning.product.dto.ProductResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers(disabledWithoutDocker = true)
class RedisCatalogCacheTest {

    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    @Test
    void distributedLeaseAndInvalidationFenceStaleWriters() {
        var connection = new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        connection.afterPropertiesSet();
        try {
            var template = new StringRedisTemplate(connection);
            var first = new RedisCatalogCache(template, new ObjectMapper(), new SimpleMeterRegistry());
            var second = new RedisCatalogCache(template, new ObjectMapper(), new SimpleMeterRegistry());
            var old = new ProductResponse(1, "old", 100);
            var fresh = new ProductResponse(1, "fresh", 200);

            String firstLease = first.acquire(1).orElseThrow();
            assertTrue(second.acquire(1).isEmpty());
            assertTrue(second.invalidate(1));
            String secondLease = second.acquire(1).orElseThrow();
            assertFalse(first.put(old, firstLease));
            first.release(1, firstLease);
            assertTrue(second.put(fresh, secondLease));
            assertEquals(fresh, first.get(1).orElseThrow());
        } finally {
            connection.destroy();
        }
    }
}
