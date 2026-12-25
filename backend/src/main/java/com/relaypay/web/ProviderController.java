package com.relaypay.web;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.ProviderHealthMetric;
import com.relaypay.provider.PaymentProviderAdapter;
import com.relaypay.provider.ProviderAdapterRegistry;
import com.relaypay.provider.ProviderChaosConfig;
import com.relaypay.provider.ProviderHealthResponse;
import com.relaypay.repository.PaymentProviderRepository;
import com.relaypay.repository.ProviderHealthMetricRepository;
import com.relaypay.resilience.CircuitBreakerService;
import com.relaypay.service.AuditService;
import com.relaypay.service.ProviderHealthMonitor;
import com.relaypay.web.dto.ProviderDtos.*;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/providers")
public class ProviderController {
    private final PaymentProviderRepository providerRepo;
    private final ProviderHealthMetricRepository metricRepo;
    private final ProviderAdapterRegistry adapterRegistry;
    private final CircuitBreakerService circuitBreaker;
    private final ProviderHealthMonitor healthMonitor;
    private final AuditService auditService;

    public ProviderController(
            PaymentProviderRepository providerRepo,
            ProviderHealthMetricRepository metricRepo,
            ProviderAdapterRegistry adapterRegistry,
            CircuitBreakerService circuitBreaker,
            ProviderHealthMonitor healthMonitor,
            AuditService auditService) {
        this.providerRepo = providerRepo;
        this.metricRepo = metricRepo;
        this.adapterRegistry = adapterRegistry;
        this.circuitBreaker = circuitBreaker;
        this.healthMonitor = healthMonitor;
        this.auditService = auditService;
    }

    @GetMapping
    public List<ProviderView> listProviders() {
        return providerRepo.findAllByOrderByPriorityOrderAsc().stream()
                .map(this::toView)
                .toList();
    }

    @GetMapping("/{code}/metrics")
    public List<ProviderHealthMetric> getMetrics(
            @PathVariable String code,
            @RequestParam(defaultValue = "20") int limit) {
        List<ProviderHealthMetric> list = new ArrayList<>(
                metricRepo.findByProviderCodeOrderByRecordedAtDesc(code.toUpperCase(),
                        PageRequest.of(0, Math.min(100, Math.max(1, limit))))
        );
        Collections.reverse(list);
        return list;
    }

    @PostMapping("/{code}/health-check")
    public ProviderHealthResponse checkHealth(@PathVariable String code) {
        return healthMonitor.runHealthCheck(code.toUpperCase());
    }

    @PatchMapping("/{code}")
    public ProviderView updateProvider(@PathVariable String code, @RequestBody UpdateProviderRequest req) {
        PaymentProvider p = providerRepo.findByCode(code.toUpperCase())
                .orElseThrow(() -> new NoSuchElementException("Unknown provider: " + code));
        if (req.enabled() != null) p.setEnabled(req.enabled());
        if (req.priorityOrder() != null) p.setPriorityOrder(Math.max(1, req.priorityOrder()));
        if (req.feePercentage() != null) p.setFeePercentage(req.feePercentage());
        if (req.fixedFeeCents() != null) p.setFixedFeeCents(Math.max(0, req.fixedFeeCents()));
        p.setUpdatedAt(Instant.now());
        PaymentProvider saved = providerRepo.save(p);
        auditService.log("PROVIDER", saved.getCode(), "PROVIDER_UPDATED", "OPERATOR",
                "enabled=" + saved.isEnabled() + ", priority=" + saved.getPriorityOrder(), null);
        return toView(saved);
    }

    @PostMapping("/{code}/circuit")
    public ProviderView controlCircuit(@PathVariable String code, @RequestBody CircuitControlRequest req) {
        PaymentProvider updated = circuitBreaker.manualControl(code.toUpperCase(), req.action(), "OPERATOR");
        return toView(updated);
    }

    @PutMapping("/{code}/chaos")
    public ProviderView updateChaos(@PathVariable String code, @RequestBody ProviderChaosConfig config) {
        String norm = code.toUpperCase();
        PaymentProviderAdapter adapter = adapterRegistry.getAdapter(norm)
                .orElseThrow(() -> new NoSuchElementException("No adapter found for: " + norm));
        adapter.updateChaosConfig(config);
        auditService.log("PROVIDER", norm, "CHAOS_UPDATED", "OPERATOR",
                String.format("outage=%s, failRate=%.2f, timeoutRate=%.2f, extraLat=%dms",
                        config.isForceOutage(), config.getFailureRate(), config.getTimeoutRate(), config.getExtraLatencyMs()),
                null);
        // Run an immediate health check so the UI sees the impact instantaneously
        healthMonitor.runHealthCheck(norm);
        PaymentProvider p = providerRepo.findByCode(norm)
                .orElseThrow(() -> new NoSuchElementException("Unknown provider: " + norm));
        return toView(p);
    }

    private ProviderView toView(PaymentProvider p) {
        ProviderChaosConfig chaos = adapterRegistry.getAdapter(p.getCode())
                .map(PaymentProviderAdapter::getChaosConfig)
                .orElseGet(ProviderChaosConfig::new);
        return new ProviderView(
                p.getId(), p.getCode(), p.getDisplayName(), p.getAdapterType(), p.getRegion(),
                p.isEnabled(), p.getPriorityOrder(), p.getFeePercentage(), p.getFixedFeeCents(),
                p.getSupportedCurrencies(), p.getCircuitState(), p.getHealthStatus(),
                p.getConsecutiveFailures(), p.getConsecutiveSuccesses(),
                p.getTotalRequests(), p.getTotalSuccesses(), p.getTotalFailures(),
                p.getEwmaLatencyMs(), p.getRollingSuccessRate(),
                p.getCircuitOpenedAt(), p.getLastHealthCheckAt(), chaos
        );
    }
}
