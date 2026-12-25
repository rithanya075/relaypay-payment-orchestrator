package com.relaypay.domain;

import com.relaypay.domain.enums.RoutingStrategy;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "routing_rules")
public class RoutingRule {
    @Id
    private UUID id;

    @Column(nullable = false, length = 120)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RoutingStrategy strategy = RoutingStrategy.ADAPTIVE;

    @Column(name = "weight_success_rate", nullable = false)
    private double weightSuccessRate = 0.45;

    @Column(name = "weight_latency", nullable = false)
    private double weightLatency = 0.25;

    @Column(name = "weight_health", nullable = false)
    private double weightHealth = 0.15;

    @Column(name = "weight_cost", nullable = false)
    private double weightCost = 0.10;

    @Column(name = "weight_affinity", nullable = false)
    private double weightAffinity = 0.05;

    @Column(name = "max_retries", nullable = false)
    private int maxRetries = 3;

    @Column(name = "base_backoff_ms", nullable = false)
    private long baseBackoffMs = 150;

    @Column(name = "max_backoff_ms", nullable = false)
    private long maxBackoffMs = 2500;

    @Column(name = "cb_failure_threshold", nullable = false)
    private int cbFailureThreshold = 5;

    @Column(name = "cb_open_duration_sec", nullable = false)
    private int cbOpenDurationSec = 30;

    @Column(name = "cb_half_open_probes", nullable = false)
    private int cbHalfOpenProbes = 2;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public RoutingRule() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public RoutingStrategy getStrategy() { return strategy; }
    public void setStrategy(RoutingStrategy strategy) { this.strategy = strategy; }
    public double getWeightSuccessRate() { return weightSuccessRate; }
    public void setWeightSuccessRate(double weightSuccessRate) { this.weightSuccessRate = weightSuccessRate; }
    public double getWeightLatency() { return weightLatency; }
    public void setWeightLatency(double weightLatency) { this.weightLatency = weightLatency; }
    public double getWeightHealth() { return weightHealth; }
    public void setWeightHealth(double weightHealth) { this.weightHealth = weightHealth; }
    public double getWeightCost() { return weightCost; }
    public void setWeightCost(double weightCost) { this.weightCost = weightCost; }
    public double getWeightAffinity() { return weightAffinity; }
    public void setWeightAffinity(double weightAffinity) { this.weightAffinity = weightAffinity; }
    public int getMaxRetries() { return maxRetries; }
    public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
    public long getBaseBackoffMs() { return baseBackoffMs; }
    public void setBaseBackoffMs(long baseBackoffMs) { this.baseBackoffMs = baseBackoffMs; }
    public long getMaxBackoffMs() { return maxBackoffMs; }
    public void setMaxBackoffMs(long maxBackoffMs) { this.maxBackoffMs = maxBackoffMs; }
    public int getCbFailureThreshold() { return cbFailureThreshold; }
    public void setCbFailureThreshold(int cbFailureThreshold) { this.cbFailureThreshold = cbFailureThreshold; }
    public int getCbOpenDurationSec() { return cbOpenDurationSec; }
    public void setCbOpenDurationSec(int cbOpenDurationSec) { this.cbOpenDurationSec = cbOpenDurationSec; }
    public int getCbHalfOpenProbes() { return cbHalfOpenProbes; }
    public void setCbHalfOpenProbes(int cbHalfOpenProbes) { this.cbHalfOpenProbes = cbHalfOpenProbes; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
