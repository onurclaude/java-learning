package com.learning.product.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.learning.product.dto.ProductResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
public class RedisCatalogCache {

    private static final Logger log = LoggerFactory.getLogger(RedisCatalogCache.class);
    // Same hash tag keeps both keys in a single slot if Redis Cluster is introduced.
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            redis.call('SET', KEYS[2], ARGV[2], 'PX', ARGV[3])
            redis.call('DEL', KEYS[1])
            return 1
            """, Long.class);
    private static final DefaultRedisScript<Long> RELEASE = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) end
            return 0
            """, Long.class);
    private static final DefaultRedisScript<Long> INVALIDATE = new DefaultRedisScript<>("""
            redis.call('DEL', KEYS[1], KEYS[2])
            return 1
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final MeterRegistry metrics;

    public RedisCatalogCache(StringRedisTemplate redis, ObjectMapper json, MeterRegistry metrics) {
        this.redis = redis;
        this.json = json;
        this.metrics = metrics;
    }

    private String key(long id) {
        return "catalog:v2:{" + id + "}:value";
    }

    private String lock(long id) {
        return "catalog:v2:{" + id + "}:lock";
    }

    public Optional<ProductResponse> get(long id) {
        try {
            String value = redis.opsForValue().get(key(id));
            metrics.counter("catalog.cache.requests", "result", value == null ? "miss" : "hit").increment();
            return value == null ? Optional.empty() : Optional.of(json.readValue(value, ProductResponse.class));
        } catch (Exception ex) {
            failure("read", ex);
            return Optional.empty();
        }
    }

    public static class CacheUnavailableException extends RuntimeException {
        public CacheUnavailableException(Throwable cause) {
            super(cause);
        }
    }

    public Optional<String> acquire(long id) {
        try {
            String token = UUID.randomUUID().toString();
            boolean won = Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(lock(id), token, Duration.ofSeconds(5)));
            metrics.counter("catalog.cache.lock", "result", won ? "acquired" : "contended").increment();
            return won ? Optional.of(token) : Optional.empty();
        } catch (Exception ex) {
            failure("lock", ex);
            throw new CacheUnavailableException(ex);
        }
    }

    public boolean put(ProductResponse p, String token) {
        try {
            String ttl = Long.toString(Duration.ofSeconds(60 + ThreadLocalRandom.current().nextInt(15)).toMillis());
            return Long.valueOf(1).equals(redis.execute(FILL, List.of(lock(p.id()), key(p.id())),
                    token, json.writeValueAsString(p), ttl));
        } catch (Exception ex) {
            failure("write", ex);
            return false;
        }
    }

    public void release(long id, String token) {
        try {
            redis.execute(RELEASE, List.of(lock(id)), token);
        } catch (Exception ex) {
            failure("unlock", ex);
        }
    }

    public boolean invalidate(long id) {
        try {
            return Long.valueOf(1).equals(redis.execute(INVALIDATE, List.of(lock(id), key(id))));
        } catch (Exception ex) {
            failure("evict", ex);
            return false;
        }
    }

    private void failure(String action, Exception ex) {
        metrics.counter("catalog.cache.errors", "action", action).increment();
        log.warn("Cache {} failed: {}", action, ex.getClass().getSimpleName());
    }
}
