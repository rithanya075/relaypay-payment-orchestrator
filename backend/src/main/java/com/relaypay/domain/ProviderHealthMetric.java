package com.relaypay.domain;

import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "provider_health_metrics")
public class ProviderHealthMetric {
    @Id
    private UUID id;

    @Column(name = "provider_code", nullable = false, length = 40)
    private String providerCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, length = 20)
    private HealthStatus healthStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "circuit_state", nullable = false, length = 20)
    private CircuitState circuitState;

    @Column(name = "success_rate", nullable = false)
    private double successRate;

    @Column(name = "avg_latency_ms", nullable = false)
    private double avgLatencyMs;

    @Column(name = "p95_latency_ms", nullable = false)
    private double p95LatencyMs;

    @Column(name = "sample_count", nullable = false)
    private int sampleCount;

    @Column(name = "error_count", nullable = false)
    private int errorCount;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt = Instant.now();

    public ProviderHealthMetric() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getProviderCode() { return providerCode; }
    public void setProviderCode(String providerCode) { this.providerCode = providerCode; }
    public HealthStatus getHealthStatus() { return healthStatus; }
    public void setHealthStatus(HealthStatus healthStatus) { this.healthStatus = healthStatus; }
    public CircuitState getCircuitState() { return circuitState; }
    public void setCircuitState(CircuitState circuitState) { this.circuitState = circuitState; }
    public double getSuccessRate() { return successRate; }
    public void setSuccessRate(double successRate) { this.successRate = successRate; }
    public double getAvgLatencyMs() { return avgLatencyMs; }
    public void setAvgLatencyMs(double avgLatencyMs) { this.avgLatencyMs = avgLatencyMs; }
    public double getP95LatencyMs() { return p95LatencyMs; }
    public void setP95LatencyMs(double p95LatencyMs) { this.p95LatencyMs = p95LatencyMs; }
    public int getSampleCount() { return sampleCount; }
    public void setSampleCount(int sampleCount) { this.sampleCount = sampleCount; }
    public int getErrorCount() { return errorCount; }
    public void setErrorCount(int errorCount) { this.errorCount = errorCount; }
    public Instant getRecordedAt() { return recordedAt; }
    public void setRecordedAt(Instant recordedAt) { this.recordedAt = recordedAt; }
}
