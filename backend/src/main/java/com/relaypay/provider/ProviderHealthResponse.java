package com.relaypay.provider;

import com.relaypay.domain.enums.HealthStatus;

public record ProviderHealthResponse(
        String providerCode,
        HealthStatus status,
        long latencyMs,
        String message
) {}
