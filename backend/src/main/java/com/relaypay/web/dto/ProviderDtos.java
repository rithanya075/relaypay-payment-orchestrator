package com.relaypay.web.dto;

import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.domain.enums.RoutingStrategy;
import com.relaypay.provider.ProviderChaosConfig;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public final class ProviderDtos {
    private ProviderDtos() {}

    public record ProviderView(
            UUID id,
            String code,
            String displayName,
            String adapterType,
            String region,
            boolean enabled,
            int priorityOrder,
            BigDecimal feePercentage,
            int fixedFeeCents,
            String supportedCurrencies,
            CircuitState circuitState,
            HealthStatus healthStatus,
            int consecutiveFailures,
            int consecutiveSuccesses,
            long totalRequests,
            long totalSuccesses,
            long totalFailures,
            double ewmaLatencyMs,
            double rollingSuccessRate,
            Instant circuitOpenedAt,
            Instant lastHealthCheckAt,
            ProviderChaosConfig chaos
    ) {}

    public record UpdateProviderRequest(
            Boolean enabled,
            Integer priorityOrder,
            BigDecimal feePercentage,
            Integer fixedFeeCents
    ) {}

    public record CircuitControlRequest(String action) {}

    public record SimulateRoutingRequest(
            long amountCents,
            String currency,
            RoutingStrategy strategy,
            String preferredProviderCode
    ) {}

    public record BurstRequest(
            int count,
            String currency,
            long minAmountCents,
            long maxAmountCents
    ) {}
}
