package com.relaypay.idempotency;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.Duration;

@Component
@ConditionalOnProperty(name = "relaypay.redis.enabled", havingValue = "true")
public class RedisIdempotencyLockStore implements IdempotencyLockStore {
    private final StringRedisTemplate redis;

    public RedisIdempotencyLockStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public boolean tryAcquire(String key, long ttlSeconds) {
        Boolean acquired = redis.opsForValue().setIfAbsent("idem:lock:" + key, "1", Duration.ofSeconds(ttlSeconds));
        return Boolean.TRUE.equals(acquired);
    }

    @Override
    public void release(String key) {
        redis.delete("idem:lock:" + key);
    }

    @Override
    public String getCachedResponse(String key) {
        return redis.opsForValue().get("idem:res:" + key);
    }

    @Override
    public void cacheResponse(String key, String value, long ttlSeconds) {
        redis.opsForValue().set("idem:res:" + key, value, Duration.ofSeconds(ttlSeconds));
    }
}
