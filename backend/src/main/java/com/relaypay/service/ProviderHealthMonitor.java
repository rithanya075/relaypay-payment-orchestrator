package com.relaypay.service;

import com.relaypay.domain.PaymentAttempt;
import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.ProviderHealthMetric;
import com.relaypay.domain.enums.AttemptStatus;
import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.provider.PaymentProviderAdapter;
import com.relaypay.provider.ProviderAdapterRegistry;
import com.relaypay.provider.ProviderHealthResponse;
import com.relaypay.repository.PaymentAttemptRepository;
import com.relaypay.repository.PaymentProviderRepository;
import com.relaypay.repository.ProviderHealthMetricRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class ProviderHealthMonitor {
    private final PaymentProviderRepository providerRepo;
    private final ProviderHealthMetricRepository metricRepo;
    private final PaymentAttemptRepository attemptRepo;
    private final ProviderAdapterRegistry adapterRegistry;
    private final AuditService auditService;
    private final boolean enabled;

    public ProviderHealthMonitor(
            PaymentProviderRepository providerRepo,
            ProviderHealthMetricRepository metricRepo,
            PaymentAttemptRepository attemptRepo,
            ProviderAdapterRegistry adapterRegistry,
            AuditService auditService,
            @Value("${relaypay.health-monitor.enabled:true}") boolean enabled) {
        this.providerRepo = providerRepo;
        this.metricRepo = metricRepo;
        this.attemptRepo = attemptRepo;
        this.adapterRegistry = adapterRegistry;
        this.auditService = auditService;
        this.enabled = enabled;
    }

    @Scheduled(fixedDelayString = "${relaypay.health-monitor.interval-ms:15000}", initialDelay = 12000)
    public void probeAllScheduled() {
        if (!enabled) return;
        for (PaymentProvider p : providerRepo.findAllByOrderByPriorityOrderAsc()) {
            try {
                runHealthCheck(p.getCode());
            } catch (Exception ignored) {
                // Keep monitoring other providers
            }
        }
    }

    @Transactional
    public ProviderHealthResponse runHealthCheck(String providerCode) {
        PaymentProvider provider = providerRepo.findByCode(providerCode)
                .orElseThrow(() -> new NoSuchElementException("Unknown provider: " + providerCode));
        PaymentProviderAdapter adapter = adapterRegistry.getAdapter(providerCode)
                .orElseThrow(() -> new NoSuchElementException("No adapter registered for: " + providerCode));

        ProviderHealthResponse probe = adapter.checkHealth();
        HealthStatus previous = provider.getHealthStatus();

        // Keep OPEN circuit marked DOWN unless manually reset or half-open recovery succeeds
        HealthStatus effective = provider.getCircuitState() == CircuitState.OPEN ? HealthStatus.DOWN : probe.status();
        provider.setHealthStatus(effective);
        provider.setLastHealthCheckAt(Instant.now());
        provider.setUpdatedAt(Instant.now());
        providerRepo.save(provider);

        if (previous != effective) {
            auditService.log("PROVIDER", providerCode, "HEALTH_STATUS_CHANGED", "HEALTH_MONITOR",
                    "Transitioned " + previous + " -> " + effective + " (" + probe.message() + ")", null);
        }

        // Compute recent attempt stats for snapshot
        List<PaymentAttempt> recent = attemptRepo.findByProviderCodeAndAttemptedAtAfterOrderByAttemptedAtDesc(
                providerCode, Instant.now().minus(Duration.ofMinutes(15)));
        List<Long> latencies = recent.stream()
                .filter(a -> a.getStatus() != AttemptStatus.SKIPPED_CIRCUIT_OPEN)
                .map(PaymentAttempt::getLatencyMs)
                .sorted()
                .toList();

        double avgLat = latencies.isEmpty()
                ? (probe.latencyMs() * 0.4 + provider.getEwmaLatencyMs() * 0.6)
                : latencies.stream().mapToLong(Long::longValue).average().orElse(probe.latencyMs());
        double p95Lat = latencies.isEmpty()
                ? avgLat * 1.35
                : latencies.get(Math.min(latencies.size() - 1, (int) Math.floor(latencies.size() * 0.95)));
        int errors = (int) recent.stream()
                .filter(a -> a.getStatus() == AttemptStatus.FAILED || a.getStatus() == AttemptStatus.TIMEOUT)
                .count();

        ProviderHealthMetric metric = new ProviderHealthMetric();
        metric.setId(UUID.randomUUID());
        metric.setProviderCode(providerCode);
        metric.setHealthStatus(effective);
        metric.setCircuitState(provider.getCircuitState());
        metric.setSuccessRate(provider.getRollingSuccessRate());
        metric.setAvgLatencyMs(Math.round(avgLat * 100.0) / 100.0);
        metric.setP95LatencyMs(Math.round(p95Lat * 100.0) / 100.0);
        metric.setSampleCount(Math.max(1, latencies.size()));
        metric.setErrorCount(errors);
        metric.setRecordedAt(Instant.now());
        metricRepo.save(metric);

        return new ProviderHealthResponse(providerCode, effective, probe.latencyMs(), probe.message());
    }
}
