package com.relaypay.provider;

import com.relaypay.domain.enums.HealthStatus;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public abstract class AbstractSimulatedProviderAdapter implements PaymentProviderAdapter {
    private final String providerCode;
    private final String displayName;
    private final String adapterType;
    private final String referencePrefix;
    private final int baseLatencyMs;
    private final int jitterMs;
    private final double baseTransientFailureRate;
    private volatile ProviderChaosConfig chaos = new ProviderChaosConfig();

    protected AbstractSimulatedProviderAdapter(
            String providerCode,
            String displayName,
            String adapterType,
            String referencePrefix,
            int baseLatencyMs,
            int jitterMs,
            double baseTransientFailureRate) {
        this.providerCode = providerCode;
        this.displayName = displayName;
        this.adapterType = adapterType;
        this.referencePrefix = referencePrefix;
        this.baseLatencyMs = baseLatencyMs;
        this.jitterMs = jitterMs;
        this.baseTransientFailureRate = baseTransientFailureRate;
    }

    @Override
    public String getProviderCode() { return providerCode; }

    @Override
    public String getDisplayName() { return displayName; }

    @Override
    public String getAdapterType() { return adapterType; }

    @Override
    public ProviderChaosConfig getChaosConfig() { return chaos.copy(); }

    @Override
    public void updateChaosConfig(ProviderChaosConfig config) {
        if (config != null) {
            this.chaos = config.copy();
        }
    }

    @Override
    public ProviderResponse charge(ProviderRequest request) {
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        ProviderChaosConfig cfg = this.chaos;

        // Calculate realistic simulated processing latency (capped for responsive UI/API demos)
        long simulatedLatency = Math.max(25, baseLatencyMs + rng.nextInt(-jitterMs / 2, jitterMs + 1) + cfg.getExtraLatencyMs());
        long sleepMs = Math.min(simulatedLatency / 4, 220); // keep live API snappy while recording full realistic latencyMs
        sleepQuietly(sleepMs);

        // 1. Check explicit business decline simulation (never poisons provider health!)
        if (request.simulateDecline() || (request.paymentMethod() != null && request.paymentMethod().contains("0002"))) {
            return ProviderResponse.terminalDecline(
                    "INSUFFICIENT_FUNDS",
                    "Simulated issuer decline: insufficient funds on tokenized payment instrument.",
                    simulatedLatency
            );
        }

        // 2. Check forced outage chaos switch
        if (cfg.isForceOutage()) {
            return ProviderResponse.transientFailure(
                    "PROVIDER_UNAVAILABLE",
                    displayName + " is currently unreachable (simulated outage / HTTP 503).",
                    false,
                    simulatedLatency + 180
            );
        }

        // 3. Check injected timeout rate
        if (cfg.getTimeoutRate() > 0 && rng.nextDouble() < cfg.getTimeoutRate()) {
            return ProviderResponse.transientFailure(
                    "GATEWAY_TIMEOUT",
                    displayName + " timed out waiting for upstream acquirer response.",
                    true,
                    Math.max(simulatedLatency, 1200 + rng.nextInt(400))
            );
        }

        // 4. Check injected + natural transient failure rate
        double effectiveFailureRate = Math.min(1.0, baseTransientFailureRate + cfg.getFailureRate());
        if (rng.nextDouble() < effectiveFailureRate) {
            boolean is502 = rng.nextBoolean();
            String code = is502 ? "PROVIDER_502" : "RATE_LIMITED";
            String msg = is502
                    ? displayName + " returned HTTP 502 Bad Gateway from simulated acquirer."
                    : displayName + " throttled request (HTTP 429 simulated rate limit).";
            return ProviderResponse.transientFailure(code, msg, false, simulatedLatency);
        }

        // 5. Occasional natural business decline (1% realism)
        if (rng.nextDouble() < 0.01) {
            return ProviderResponse.terminalDecline(
                    "CARD_DECLINED",
                    "Simulated issuer declined authorization (do not honor).",
                    simulatedLatency
            );
        }

        // 6. Success!
        String ref = referencePrefix + "_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14).toUpperCase();
        return ProviderResponse.succeeded(ref, simulatedLatency);
    }

    @Override
    public ProviderHealthResponse checkHealth() {
        ProviderChaosConfig cfg = this.chaos;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        long latency = Math.max(18, (baseLatencyMs / 2) + rng.nextInt(0, jitterMs / 2 + 1) + cfg.getExtraLatencyMs());

        if (cfg.isForceOutage()) {
            return new ProviderHealthResponse(providerCode, HealthStatus.DOWN, latency + 400, "Simulated outage active (HTTP 503)");
        }
        if (cfg.isSimulateSlowProbe() || cfg.getFailureRate() >= 0.45 || cfg.getTimeoutRate() >= 0.40 || cfg.getExtraLatencyMs() >= 450) {
            return new ProviderHealthResponse(providerCode, HealthStatus.DEGRADED, latency + 180,
                    "Elevated error/latency profile detected during active probe");
        }
        return new ProviderHealthResponse(providerCode, HealthStatus.HEALTHY, latency, "Active probe OK (200)");
    }

    private void sleepQuietly(long ms) {
        if (ms <= 0) return;
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
