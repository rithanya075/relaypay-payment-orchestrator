package com.relaypay.routing;

import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;

public record ProviderScore(
        String providerCode,
        String displayName,
        boolean eligible,
        String exclusionReason,
        double totalScore,
        double successRateScore,
        double latencyScore,
        double healthScore,
        double costScore,
        double affinityScore,
        double rollingSuccessRate,
        double ewmaLatencyMs,
        long estimatedFeeCents,
        CircuitState circuitState,
        HealthStatus healthStatus,
        String reason
) {}
