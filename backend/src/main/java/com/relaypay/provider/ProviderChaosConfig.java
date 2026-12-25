package com.relaypay.provider;

public class ProviderChaosConfig {
    private volatile boolean forceOutage = false;
    private volatile double failureRate = 0.0;      // 0.0 to 1.0 injected HTTP 5xx / transient errors
    private volatile double timeoutRate = 0.0;      // 0.0 to 1.0 injected timeouts
    private volatile int extraLatencyMs = 0;        // additional artificial delay in ms
    private volatile boolean simulateSlowProbe = false;

    public ProviderChaosConfig() {}

    public ProviderChaosConfig(boolean forceOutage, double failureRate, double timeoutRate, int extraLatencyMs, boolean simulateSlowProbe) {
        this.forceOutage = forceOutage;
        this.failureRate = clamp(failureRate);
        this.timeoutRate = clamp(timeoutRate);
        this.extraLatencyMs = Math.max(0, Math.min(extraLatencyMs, 5000));
        this.simulateSlowProbe = simulateSlowProbe;
    }

    private static double clamp(double v) {
        return Math.max(0.0, Math.min(1.0, v));
    }

    public boolean isForceOutage() { return forceOutage; }
    public void setForceOutage(boolean forceOutage) { this.forceOutage = forceOutage; }
    public double getFailureRate() { return failureRate; }
    public void setFailureRate(double failureRate) { this.failureRate = clamp(failureRate); }
    public double getTimeoutRate() { return timeoutRate; }
    public void setTimeoutRate(double timeoutRate) { this.timeoutRate = clamp(timeoutRate); }
    public int getExtraLatencyMs() { return extraLatencyMs; }
    public void setExtraLatencyMs(int extraLatencyMs) { this.extraLatencyMs = Math.max(0, Math.min(extraLatencyMs, 5000)); }
    public boolean isSimulateSlowProbe() { return simulateSlowProbe; }
    public void setSimulateSlowProbe(boolean simulateSlowProbe) { this.simulateSlowProbe = simulateSlowProbe; }

    public ProviderChaosConfig copy() {
        return new ProviderChaosConfig(forceOutage, failureRate, timeoutRate, extraLatencyMs, simulateSlowProbe);
    }
}
