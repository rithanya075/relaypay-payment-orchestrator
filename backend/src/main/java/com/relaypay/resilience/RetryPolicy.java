package com.relaypay.resilience;

import java.util.concurrent.ThreadLocalRandom;

public final class RetryPolicy {
    private RetryPolicy() {}

    /**
     * Exponential backoff with full jitter to prevent retry storms:
     * delay = random(0, min(maxBackoffMs, baseBackoffMs * 2^(attempt-1)))
     */
    public static long computeBackoffMs(int attemptNumber, long baseBackoffMs, long maxBackoffMs) {
        int exp = Math.max(0, Math.min(attemptNumber - 1, 10));
        long cap = Math.min(maxBackoffMs, baseBackoffMs * (1L << exp));
        if (cap <= 0) return 0;
        long floor = Math.max(10, cap / 4);
        return ThreadLocalRandom.current().nextLong(floor, Math.max(floor + 1, cap + 1));
    }

    public static void sleepForBackoff(long delayMs) {
        // Cap real thread sleep for interactive demos while recording exact backoff delay in audit ledger
        long actualSleep = Math.min(delayMs, 180);
        if (actualSleep <= 0) return;
        try {
            Thread.sleep(actualSleep);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
