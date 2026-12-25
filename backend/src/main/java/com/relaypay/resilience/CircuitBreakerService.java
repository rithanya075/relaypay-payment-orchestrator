package com.relaypay.resilience;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.repository.PaymentProviderRepository;
import com.relaypay.service.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CircuitBreakerService {
    private static final double EWMA_ALPHA = 0.25;
    private static final double SUCCESS_ALPHA = 0.15;

    private final PaymentProviderRepository providerRepo;
    private final AuditService auditService;
    private final Map<String, AtomicInteger> halfOpenInFlight = new ConcurrentHashMap<>();

    public CircuitBreakerService(PaymentProviderRepository providerRepo, AuditService auditService) {
        this.providerRepo = providerRepo;
        this.auditService = auditService;
    }

    @Transactional
    public synchronized boolean allowRequest(PaymentProvider provider, RoutingRule rule) {
        if (!provider.isEnabled()) {
            return false;
        }
        if (provider.getCircuitState() == CircuitState.CLOSED) {
            return true;
        }
        if (provider.getCircuitState() == CircuitState.OPEN) {
            Instant openedAt = provider.getCircuitOpenedAt();
            long elapsedSec = openedAt == null ? rule.getCbOpenDurationSec() : Duration.between(openedAt, Instant.now()).getSeconds();
            if (elapsedSec >= rule.getCbOpenDurationSec()) {
                provider.setCircuitState(CircuitState.HALF_OPEN);
                provider.setConsecutiveSuccesses(0);
                provider.setUpdatedAt(Instant.now());
                providerRepo.save(provider);
                halfOpenInFlight.put(provider.getCode(), new AtomicInteger(1));
                auditService.log("PROVIDER", provider.getCode(), "CIRCUIT_HALF_OPEN", "SYSTEM",
                        "Cooldown elapsed (" + elapsedSec + "s); transitioning OPEN -> HALF_OPEN for probe traffic.", null);
                return true;
            }
            return false;
        }
        // HALF_OPEN: allow bounded probe requests
        AtomicInteger probes = halfOpenInFlight.computeIfAbsent(provider.getCode(), k -> new AtomicInteger(0));
        if (probes.get() < Math.max(1, rule.getCbHalfOpenProbes())) {
            probes.incrementAndGet();
            return true;
        }
        return false;
    }

    @Transactional
    public synchronized void recordSuccess(String providerCode, long latencyMs, RoutingRule rule, String correlationId) {
        PaymentProvider provider = providerRepo.findByCode(providerCode).orElse(null);
        if (provider == null) return;

        provider.setTotalRequests(provider.getTotalRequests() + 1);
        provider.setTotalSuccesses(provider.getTotalSuccesses() + 1);
        provider.setConsecutiveFailures(0);
        provider.setConsecutiveSuccesses(provider.getConsecutiveSuccesses() + 1);
        provider.setEwmaLatencyMs(round2(EWMA_ALPHA * latencyMs + (1 - EWMA_ALPHA) * provider.getEwmaLatencyMs()));
        provider.setRollingSuccessRate(round4(SUCCESS_ALPHA * 1.0 + (1 - SUCCESS_ALPHA) * provider.getRollingSuccessRate()));

        if (provider.getCircuitState() == CircuitState.HALF_OPEN) {
            if (provider.getConsecutiveSuccesses() >= Math.max(1, rule.getCbHalfOpenProbes())) {
                provider.setCircuitState(CircuitState.CLOSED);
                provider.setCircuitOpenedAt(null);
                provider.setHealthStatus(provider.getEwmaLatencyMs() > 600 ? HealthStatus.DEGRADED : HealthStatus.HEALTHY);
                halfOpenInFlight.remove(providerCode);
                auditService.log("PROVIDER", providerCode, "CIRCUIT_CLOSED", "SYSTEM",
                        "Half-open probes succeeded (" + provider.getConsecutiveSuccesses() + "); circuit restored CLOSED.", correlationId);
            }
        } else if (provider.getCircuitState() == CircuitState.CLOSED) {
            if (provider.getRollingSuccessRate() >= 0.90 && provider.getEwmaLatencyMs() < 550) {
                provider.setHealthStatus(HealthStatus.HEALTHY);
            } else if (provider.getRollingSuccessRate() < 0.85 || provider.getEwmaLatencyMs() >= 650) {
                provider.setHealthStatus(HealthStatus.DEGRADED);
            }
        }
        provider.setUpdatedAt(Instant.now());
        providerRepo.save(provider);
    }

    @Transactional
    public synchronized void recordTransientFailure(String providerCode, long latencyMs, String errorCode, RoutingRule rule, String correlationId) {
        PaymentProvider provider = providerRepo.findByCode(providerCode).orElse(null);
        if (provider == null) return;

        provider.setTotalRequests(provider.getTotalRequests() + 1);
        provider.setTotalFailures(provider.getTotalFailures() + 1);
        provider.setConsecutiveSuccesses(0);
        provider.setConsecutiveFailures(provider.getConsecutiveFailures() + 1);
        provider.setEwmaLatencyMs(round2(EWMA_ALPHA * latencyMs + (1 - EWMA_ALPHA) * provider.getEwmaLatencyMs()));
        provider.setRollingSuccessRate(round4(SUCCESS_ALPHA * 0.0 + (1 - SUCCESS_ALPHA) * provider.getRollingSuccessRate()));

        if (provider.getCircuitState() == CircuitState.HALF_OPEN) {
            provider.setCircuitState(CircuitState.OPEN);
            provider.setHealthStatus(HealthStatus.DOWN);
            provider.setCircuitOpenedAt(Instant.now());
            halfOpenInFlight.remove(providerCode);
            auditService.log("PROVIDER", providerCode, "CIRCUIT_REOPENED", "SYSTEM",
                    "Half-open probe failed (" + errorCode + "); circuit tripped back to OPEN.", correlationId);
        } else if (provider.getCircuitState() == CircuitState.CLOSED
                && provider.getConsecutiveFailures() >= Math.max(1, rule.getCbFailureThreshold())) {
            provider.setCircuitState(CircuitState.OPEN);
            provider.setHealthStatus(HealthStatus.DOWN);
            provider.setCircuitOpenedAt(Instant.now());
            auditService.log("PROVIDER", providerCode, "CIRCUIT_OPENED", "SYSTEM",
                    "Consecutive failure threshold reached (" + provider.getConsecutiveFailures() + "/"
                            + rule.getCbFailureThreshold() + ", last error=" + errorCode + "). Circuit tripped OPEN for "
                            + rule.getCbOpenDurationSec() + "s.", correlationId);
        } else if (provider.getRollingSuccessRate() < 0.85 || provider.getConsecutiveFailures() >= 2) {
            provider.setHealthStatus(HealthStatus.DEGRADED);
        }

        provider.setUpdatedAt(Instant.now());
        providerRepo.save(provider);
    }

    @Transactional
    public synchronized PaymentProvider manualControl(String providerCode, String action, String actor) {
        PaymentProvider provider = providerRepo.findByCode(providerCode)
                .orElseThrow(() -> new IllegalArgumentException("Unknown provider: " + providerCode));
        String normalized = action.toUpperCase();
        switch (normalized) {
            case "OPEN", "FORCE_OPEN" -> {
                provider.setCircuitState(CircuitState.OPEN);
                provider.setHealthStatus(HealthStatus.DOWN);
                provider.setCircuitOpenedAt(Instant.now());
                halfOpenInFlight.remove(providerCode);
            }
            case "HALF_OPEN" -> {
                provider.setCircuitState(CircuitState.HALF_OPEN);
                provider.setConsecutiveSuccesses(0);
                halfOpenInFlight.put(providerCode, new AtomicInteger(0));
            }
            case "CLOSE", "FORCE_CLOSE", "RESET" -> {
                provider.setCircuitState(CircuitState.CLOSED);
                provider.setHealthStatus(HealthStatus.HEALTHY);
                provider.setConsecutiveFailures(0);
                provider.setConsecutiveSuccesses(0);
                provider.setCircuitOpenedAt(null);
                if ("RESET".equals(normalized)) {
                    provider.setRollingSuccessRate(0.975);
                    provider.setEwmaLatencyMs(160.0);
                }
                halfOpenInFlight.remove(providerCode);
            }
            default -> throw new IllegalArgumentException("Unsupported circuit action: " + action);
        }
        provider.setUpdatedAt(Instant.now());
        PaymentProvider saved = providerRepo.save(provider);
        auditService.log("PROVIDER", providerCode, "CIRCUIT_MANUAL_" + normalized, actor,
                "Operator executed manual circuit control: " + normalized, null);
        return saved;
    }

    private double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private double round4(double v) { return Math.round(v * 10000.0) / 10000.0; }
}
