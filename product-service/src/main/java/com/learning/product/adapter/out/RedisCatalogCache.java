package com.learning.product.adapter.out;

import com.learning.product.application.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.slf4j.*;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;

@Component
public class RedisCatalogCache implements CatalogCache {
    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final MeterRegistry metrics;
    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCache.class);

    public RedisCatalogCache(StringRedisTemplate redis, ObjectMapper json, MeterRegistry metrics) {
        this.redis = redis;
        this.json = json;
        this.metrics = metrics;
    }

    private String key(long id) {
        return "catalog:v1:" + id;
    }

    public Optional<Inventory.Product> get(long id) {
        try {
            String value = redis.opsForValue().get(key(id));
            metrics.counter("catalog.cache.requests", "result", value == null ? "miss" : "hit").increment();
            return value == null ? Optional.empty() : Optional.of(json.readValue(value, Inventory.Product.class));
        } catch (Exception ex) {
            failure("read", ex);
            return Optional.empty();
        }
    }

    public void put(Inventory.Product p) {
        try {
            redis.opsForValue()
                    .set(key(p.id()), json.writeValueAsString(p),
                            Duration.ofSeconds(60 + ThreadLocalRandom.current().nextInt(15)));
        } catch (Exception ex) {
            failure("write", ex);
        }
    }

    public void evict(long id) {
        try {
            redis.delete(key(id));
        } catch (Exception ex) {
            failure("evict", ex);
        }
    }

    private void failure(String action, Exception ex) {
        metrics.counter("catalog.cache.errors", "action", action).increment();
        log.warn("Cache {} failed: {}", action, ex.getClass().getSimpleName());
    }
}
