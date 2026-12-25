package com.relaypay.service;

import com.relaypay.domain.*;
import com.relaypay.domain.enums.*;
import com.relaypay.repository.*;
import com.relaypay.web.dto.AnalyticsDtos.*;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class AnalyticsService {
    private static final DateTimeFormatter BUCKET_FMT = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    private final PaymentTransactionRepository txRepo;
    private final PaymentAttemptRepository attemptRepo;
    private final PaymentProviderRepository providerRepo;
    private final RecoveryJobRepository recoveryRepo;

    public AnalyticsService(
            PaymentTransactionRepository txRepo,
            PaymentAttemptRepository attemptRepo,
            PaymentProviderRepository providerRepo,
            RecoveryJobRepository recoveryRepo) {
        this.txRepo = txRepo;
        this.attemptRepo = attemptRepo;
        this.providerRepo = providerRepo;
        this.recoveryRepo = recoveryRepo;
    }

    public OverviewMetrics getOverview(int hours) {
        Instant since = Instant.now().minus(Duration.ofHours(Math.max(1, hours)));
        List<PaymentTransaction> txs = txRepo.findByCreatedAtAfterOrderByCreatedAtDesc(since);
        List<PaymentProvider> providers = providerRepo.findAllByOrderByPriorityOrderAsc();
        List<RecoveryJob> pendingRecovery = recoveryRepo.findByStatusOrderByCreatedAtDesc(RecoveryStatus.PENDING);
        List<RecoveryJob> deadLetter = recoveryRepo.findByStatusOrderByCreatedAtDesc(RecoveryStatus.DEAD_LETTER);

        long totalTx = txs.size();
        long succeeded = txs.stream().filter(t -> t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED).count();
        long failed = txs.stream().filter(t -> t.getStatus() == PaymentStatus.FAILED).count();
        long recovering = txs.stream().filter(t -> t.getStatus() == PaymentStatus.RECOVERING).count();
        long failoverSaves = txs.stream().filter(t -> t.isFailoverUsed() && (t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED)).count();

        long totalVolumeCents = txs.stream()
                .filter(t -> t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED)
                .mapToLong(PaymentTransaction::getAmountCents).sum();
        long recoveredVolumeCents = txs.stream()
                .filter(t -> t.isFailoverUsed() && (t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED))
                .mapToLong(PaymentTransaction::getAmountCents).sum();

        double successRate = totalTx == 0 ? 100.0 : round2((succeeded * 100.0) / totalTx);
        double avgLatencyMs = txs.isEmpty() ? 0.0 : round2(txs.stream().mapToLong(PaymentTransaction::getProcessingTimeMs).average().orElse(0));

        List<Long> sortedLat = txs.stream().map(PaymentTransaction::getProcessingTimeMs).sorted().toList();
        double p50 = percentile(sortedLat, 0.50);
        double p95 = percentile(sortedLat, 0.95);
        double p99 = percentile(sortedLat, 0.99);

        long healthyProviders = providers.stream().filter(p -> p.getHealthStatus() == HealthStatus.HEALTHY && p.getCircuitState() == CircuitState.CLOSED).count();
        long openCircuits = providers.stream().filter(p -> p.getCircuitState() == CircuitState.OPEN).count();

        Map<String, Long> volumeByProvider = txs.stream()
                .filter(t -> t.getSelectedProviderCode() != null)
                .collect(Collectors.groupingBy(PaymentTransaction::getSelectedProviderCode, Collectors.counting()));

        List<ProviderShare> distribution = providers.stream().map(p -> {
            long count = volumeByProvider.getOrDefault(p.getCode(), 0L);
            double pct = totalTx == 0 ? 0.0 : round2((count * 100.0) / totalTx);
            return new ProviderShare(p.getCode(), p.getDisplayName(), count, pct, p.getEwmaLatencyMs(), round2(p.getRollingSuccessRate() * 100));
        }).toList();

        return new OverviewMetrics(
                totalTx, succeeded, failed, recovering, failoverSaves,
                totalVolumeCents, recoveredVolumeCents,
                successRate, avgLatencyMs, p50, p95, p99,
                providers.size(), healthyProviders, openCircuits,
                pendingRecovery.size(), deadLetter.size(),
                distribution
        );
    }

    public List<TrendPoint> getTrends(int hours) {
        int clampedHours = Math.max(1, Math.min(hours, 48));
        Instant now = Instant.now();
        Instant since = now.minus(Duration.ofHours(clampedHours));
        List<PaymentTransaction> txs = txRepo.findByCreatedAtAfterOrderByCreatedAtDesc(since);

        int bucketCount = 12;
        long bucketSec = Math.max(60, (clampedHours * 3600L) / bucketCount);
        List<TrendPoint> points = new ArrayList<>();

        for (int i = 0; i < bucketCount; i++) {
            Instant bStart = since.plusSeconds(i * bucketSec);
            Instant bEnd = (i == bucketCount - 1) ? now.plusSeconds(5) : since.plusSeconds((i + 1) * bucketSec);

            List<PaymentTransaction> bucketTxs = txs.stream()
                    .filter(t -> !t.getCreatedAt().isBefore(bStart) && t.getCreatedAt().isBefore(bEnd))
                    .toList();

            long ok = bucketTxs.stream().filter(t -> t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED).count();
            long fail = bucketTxs.stream().filter(t -> t.getStatus() == PaymentStatus.FAILED).count();
            long failovers = bucketTxs.stream().filter(PaymentTransaction::isFailoverUsed).count();
            long vol = bucketTxs.stream()
                    .filter(t -> t.getStatus() == PaymentStatus.SUCCEEDED || t.getStatus() == PaymentStatus.RECOVERED)
                    .mapToLong(PaymentTransaction::getAmountCents).sum();
            double avgLat = bucketTxs.isEmpty() ? 0 : round2(bucketTxs.stream().mapToLong(PaymentTransaction::getProcessingTimeMs).average().orElse(0));
            double sr = bucketTxs.isEmpty() ? 100.0 : round2((ok * 100.0) / bucketTxs.size());

            points.add(new TrendPoint(BUCKET_FMT.format(bEnd), bucketTxs.size(), ok, fail, failovers, vol, sr, avgLat));
        }
        return points;
    }

    public List<ErrorBreakdown> getErrorBreakdown() {
        List<PaymentAttempt> attempts = attemptRepo.findTop200ByOrderByAttemptedAtDesc();
        Map<String, List<PaymentAttempt>> grouped = attempts.stream()
                .filter(a -> a.getErrorCode() != null && !a.getErrorCode().isBlank())
                .collect(Collectors.groupingBy(PaymentAttempt::getErrorCode));

        return grouped.entrySet().stream()
                .map(e -> {
                    boolean retryable = e.getValue().stream().anyMatch(PaymentAttempt::isRetryable);
                    double avgLat = round2(e.getValue().stream().mapToLong(PaymentAttempt::getLatencyMs).average().orElse(0));
                    return new ErrorBreakdown(e.getKey(), e.getValue().size(), retryable, avgLat);
                })
                .sorted(Comparator.comparingLong(ErrorBreakdown::count).reversed())
                .toList();
    }

    private double percentile(List<Long> sorted, double p) {
        if (sorted.isEmpty()) return 0.0;
        int idx = (int) Math.floor(p * (sorted.size() - 1));
        return round2(sorted.get(Math.max(0, Math.min(idx, sorted.size() - 1))));
    }

    private double round2(double v) { return Math.round(v * 100.0) / 100.0; }
}
