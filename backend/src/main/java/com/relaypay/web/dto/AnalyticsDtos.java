package com.relaypay.web.dto;

import java.util.List;

public final class AnalyticsDtos {
    private AnalyticsDtos() {}

    public record ProviderShare(
            String providerCode,
            String displayName,
            long transactionCount,
            double percentage,
            double ewmaLatencyMs,
            double successRatePct
    ) {}

    public record OverviewMetrics(
            long totalTransactions,
            long succeededCount,
            long failedCount,
            long recoveringCount,
            long failoverSaves,
            long totalVolumeCents,
            long recoveredVolumeCents,
            double successRatePct,
            double avgLatencyMs,
            double p50LatencyMs,
            double p95LatencyMs,
            double p99LatencyMs,
            int totalProviders,
            long healthyProviders,
            long openCircuits,
            int pendingRecoveryJobs,
            int deadLetterJobs,
            List<ProviderShare> providerDistribution
    ) {}

    public record TrendPoint(
            String label,
            long total,
            long succeeded,
            long failed,
            long failovers,
            long volumeCents,
            double successRatePct,
            double avgLatencyMs
    ) {}

    public record ErrorBreakdown(
            String errorCode,
            long count,
            boolean retryable,
            double avgLatencyMs
    ) {}
}
