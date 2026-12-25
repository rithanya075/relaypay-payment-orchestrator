package com.relaypay.idempotency;

import com.relaypay.domain.IdempotencyRecord;
import com.relaypay.repository.IdempotencyRecordRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class IdempotencyService {
    private final IdempotencyRecordRepository repo;
    private final IdempotencyLockStore lockStore;
    private final long ttlHours;
    private final long lockTimeoutSeconds;

    public record CheckResult(boolean replay, boolean conflict, boolean inProgress, IdempotencyRecord existing) {
        public static CheckResult proceed() { return new CheckResult(false, false, false, null); }
        public static CheckResult replay(IdempotencyRecord r) { return new CheckResult(true, false, false, r); }
        public static CheckResult conflict(IdempotencyRecord r) { return new CheckResult(false, true, false, r); }
        public static CheckResult currentlyProcessing() { return new CheckResult(false, false, true, null); }
    }

    public IdempotencyService(
            IdempotencyRecordRepository repo,
            IdempotencyLockStore lockStore,
            @Value("${relaypay.idempotency.ttl-hours:24}") long ttlHours,
            @Value("${relaypay.idempotency.lock-timeout-seconds:30}") long lockTimeoutSeconds) {
        this.repo = repo;
        this.lockStore = lockStore;
        this.ttlHours = ttlHours;
        this.lockTimeoutSeconds = lockTimeoutSeconds;
    }

    public CheckResult checkAndLock(UUID merchantId, String idempotencyKey, String requestHash) {
        Optional<IdempotencyRecord> existing = repo.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey);
        if (existing.isPresent()) {
            IdempotencyRecord rec = existing.get();
            if (rec.getExpiresAt().isAfter(Instant.now())) {
                if (!rec.getRequestHash().equals(requestHash)) {
                    return CheckResult.conflict(rec);
                }
                return CheckResult.replay(rec);
            }
        }

        String lockKey = merchantId + ":" + idempotencyKey;
        boolean acquired = lockStore.tryAcquire(lockKey, lockTimeoutSeconds);
        if (!acquired) {
            // Re-check durable store once in case the concurrent request just completed
            Optional<IdempotencyRecord> retry = repo.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey);
            if (retry.isPresent()) {
                IdempotencyRecord rec = retry.get();
                return rec.getRequestHash().equals(requestHash) ? CheckResult.replay(rec) : CheckResult.conflict(rec);
            }
            return CheckResult.currentlyProcessing();
        }
        return CheckResult.proceed();
    }

    @Transactional
    public void store(UUID merchantId, String idempotencyKey, String requestHash, UUID transactionId, int status, String responseJson) {
        IdempotencyRecord rec = repo.findByMerchantIdAndIdempotencyKey(merchantId, idempotencyKey)
                .orElseGet(IdempotencyRecord::new);
        if (rec.getId() == null) rec.setId(UUID.randomUUID());
        rec.setMerchantId(merchantId);
        rec.setIdempotencyKey(idempotencyKey);
        rec.setRequestHash(requestHash);
        rec.setTransactionId(transactionId);
        rec.setResponseStatus(status);
        rec.setResponseBody(responseJson);
        rec.setCreatedAt(Instant.now());
        rec.setExpiresAt(Instant.now().plus(Duration.ofHours(ttlHours)));
        repo.save(rec);
        lockStore.cacheResponse(merchantId + ":" + idempotencyKey, responseJson, ttlHours * 3600);
    }

    public void releaseLock(UUID merchantId, String idempotencyKey) {
        lockStore.release(merchantId + ":" + idempotencyKey);
    }
}
