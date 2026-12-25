package com.relaypay.idempotency;

public interface IdempotencyLockStore {
    boolean tryAcquire(String key, long ttlSeconds);
    void release(String key);
    String getCachedResponse(String key);
    void cacheResponse(String key, String value, long ttlSeconds);
}
