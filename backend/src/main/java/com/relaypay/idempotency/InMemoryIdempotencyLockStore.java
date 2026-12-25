package com.relaypay.idempotency;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "relaypay.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryIdempotencyLockStore implements IdempotencyLockStore {
    private record Entry(String value, Instant expiresAt) {}

    private final Map<String, Instant> locks = new ConcurrentHashMap<>();
    private final Map<String, Entry> cache = new ConcurrentHashMap<>();

    @Override
    public boolean tryAcquire(String key, long ttlSeconds) {
        Instant now = Instant.now();
        Instant existing = locks.get(key);
        if (existing != null && existing.isBefore(now)) {
            locks.remove(key, existing);
        }
        return locks.putIfAbsent(key, now.plusSeconds(ttlSeconds)) == null;
    }

    @Override
    public void release(String key) {
        locks.remove(key);
    }

    @Override
    public String getCachedResponse(String key) {
        Entry entry = cache.get(key);
        if (entry == null) return null;
        if (entry.expiresAt().isBefore(Instant.now())) {
            cache.remove(key);
            return null;
        }
        return entry.value();
    }

    @Override
    public void cacheResponse(String key, String value, long ttlSeconds) {
        cache.put(key, new Entry(value, Instant.now().plusSeconds(ttlSeconds)));
    }
}
