package com.relaypay.domain;

import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_providers")
public class PaymentProvider {
    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 40)
    private String code;

    @Column(name = "display_name", nullable = false, length = 100)
    private String displayName;

    @Column(name = "adapter_type", nullable = false, length = 60)
    private String adapterType;

    @Column(nullable = false, length = 60)
    private String region;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "priority_order", nullable = false)
    private int priorityOrder = 1;

    @Column(name = "fee_percentage", nullable = false, precision = 6, scale = 4)
    private BigDecimal feePercentage = new BigDecimal("0.0290");

    // Minor currency unit fee (paise for INR; column kept as fixed_fee_cents for schema compatibility)
    @Column(name = "fixed_fee_cents", nullable = false)
    private int fixedFeeCents = 250;

    @Column(name = "supported_currencies", nullable = false, length = 120)
    private String supportedCurrencies = "INR";

    @Enumerated(EnumType.STRING)
    @Column(name = "circuit_state", nullable = false, length = 20)
    private CircuitState circuitState = CircuitState.CLOSED;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_status", nullable = false, length = 20)
    private HealthStatus healthStatus = HealthStatus.HEALTHY;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures = 0;

    @Column(name = "consecutive_successes", nullable = false)
    private int consecutiveSuccesses = 0;

    @Column(name = "total_requests", nullable = false)
    private long totalRequests = 0;

    @Column(name = "total_successes", nullable = false)
    private long totalSuccesses = 0;

    @Column(name = "total_failures", nullable = false)
    private long totalFailures = 0;

    @Column(name = "ewma_latency_ms", nullable = false)
    private double ewmaLatencyMs = 120.0;

    @Column(name = "rolling_success_rate", nullable = false)
    private double rollingSuccessRate = 0.99;

    @Column(name = "circuit_opened_at")
    private Instant circuitOpenedAt;

    @Column(name = "last_health_check_at")
    private Instant lastHealthCheckAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public PaymentProvider() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getAdapterType() { return adapterType; }
    public void setAdapterType(String adapterType) { this.adapterType = adapterType; }
    public String getRegion() { return region; }
    public void setRegion(String region) { this.region = region; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public int getPriorityOrder() { return priorityOrder; }
    public void setPriorityOrder(int priorityOrder) { this.priorityOrder = priorityOrder; }
    public BigDecimal getFeePercentage() { return feePercentage; }
    public void setFeePercentage(BigDecimal feePercentage) { this.feePercentage = feePercentage; }
    public int getFixedFeeCents() { return fixedFeeCents; }
    public void setFixedFeeCents(int fixedFeeCents) { this.fixedFeeCents = fixedFeeCents; }
    public String getSupportedCurrencies() { return supportedCurrencies; }
    public void setSupportedCurrencies(String supportedCurrencies) { this.supportedCurrencies = supportedCurrencies; }
    public CircuitState getCircuitState() { return circuitState; }
    public void setCircuitState(CircuitState circuitState) { this.circuitState = circuitState; }
    public HealthStatus getHealthStatus() { return healthStatus; }
    public void setHealthStatus(HealthStatus healthStatus) { this.healthStatus = healthStatus; }
    public int getConsecutiveFailures() { return consecutiveFailures; }
    public void setConsecutiveFailures(int consecutiveFailures) { this.consecutiveFailures = consecutiveFailures; }
    public int getConsecutiveSuccesses() { return consecutiveSuccesses; }
    public void setConsecutiveSuccesses(int consecutiveSuccesses) { this.consecutiveSuccesses = consecutiveSuccesses; }
    public long getTotalRequests() { return totalRequests; }
    public void setTotalRequests(long totalRequests) { this.totalRequests = totalRequests; }
    public long getTotalSuccesses() { return totalSuccesses; }
    public void setTotalSuccesses(long totalSuccesses) { this.totalSuccesses = totalSuccesses; }
    public long getTotalFailures() { return totalFailures; }
    public void setTotalFailures(long totalFailures) { this.totalFailures = totalFailures; }
    public double getEwmaLatencyMs() { return ewmaLatencyMs; }
    public void setEwmaLatencyMs(double ewmaLatencyMs) { this.ewmaLatencyMs = ewmaLatencyMs; }
    public double getRollingSuccessRate() { return rollingSuccessRate; }
    public void setRollingSuccessRate(double rollingSuccessRate) { this.rollingSuccessRate = rollingSuccessRate; }
    public Instant getCircuitOpenedAt() { return circuitOpenedAt; }
    public void setCircuitOpenedAt(Instant circuitOpenedAt) { this.circuitOpenedAt = circuitOpenedAt; }
    public Instant getLastHealthCheckAt() { return lastHealthCheckAt; }
    public void setLastHealthCheckAt(Instant lastHealthCheckAt) { this.lastHealthCheckAt = lastHealthCheckAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }

    public boolean supportsCurrency(String currency) {
        if (currency == null) return false;
        String upper = currency.toUpperCase();
        for (String c : supportedCurrencies.split(",")) {
            if (c.trim().equalsIgnoreCase(upper)) return true;
        }
        return false;
    }
}
