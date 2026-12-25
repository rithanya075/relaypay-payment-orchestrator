package com.relaypay.routing;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.domain.enums.RoutingStrategy;
import com.relaypay.util.CurrencyUtils;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class AdaptiveRoutingEngine {
    private final AtomicInteger roundRobinIndex = new AtomicInteger(0);

    public List<ProviderScore> scoreAndRank(
            List<PaymentProvider> providers,
            RoutingRule rule,
            long amountCents,
            String currency,
            RoutingStrategy strategyOverride,
            String preferredProviderCode) {

        RoutingStrategy strategy = strategyOverride != null ? strategyOverride : rule.getStrategy();
        String normCurrency = CurrencyUtils.validateAndNormalizeCurrency(currency);

        // Precompute min/max fee for normalization
        long maxFee = providers.stream().mapToLong(p -> estimateFee(p, amountCents)).max().orElse(1);
        long minFee = providers.stream().mapToLong(p -> estimateFee(p, amountCents)).min().orElse(0);
        long feeSpread = Math.max(1, maxFee - minFee);

        List<ProviderScore> scores = new ArrayList<>();
        for (PaymentProvider p : providers) {
            boolean circuitAllows = isCircuitEligible(p, rule);
            boolean eligible = p.isEnabled() && circuitAllows;
            String exclusionReason = null;
            if (!p.isEnabled()) {
                exclusionReason = "Provider disabled by operator";
            } else if (!circuitAllows) {
                exclusionReason = "Circuit breaker is OPEN (cooldown active)";
            }

            double srScore = clamp01(p.getRollingSuccessRate());
            // Latency normalized: 50ms -> ~0.97, 200ms -> ~0.82, 800ms -> ~0.35, 1500ms+ -> ~0.05
            double latScore = clamp01(1.0 / (1.0 + Math.pow(p.getEwmaLatencyMs() / 420.0, 1.55)));
            double healthScore = switch (p.getHealthStatus()) {
                case HEALTHY -> p.getCircuitState() == CircuitState.HALF_OPEN ? 0.55 : 1.0;
                case DEGRADED -> 0.50;
                case DOWN -> 0.0;
            };
            long estFee = estimateFee(p, amountCents);
            double costScore = providers.size() <= 1 ? 1.0 : clamp01(1.0 - ((double) (estFee - minFee) / feeSpread));
            double affinityScore = computeAffinity(p, normCurrency);

            double total;
            String reason;
            switch (strategy) {
                case PRIORITY -> {
                    total = Math.max(0.1, 1.0 - (p.getPriorityOrder() - 1) * 0.25);
                    reason = "Priority order #" + p.getPriorityOrder();
                }
                case LOWEST_LATENCY -> {
                    total = 0.80 * latScore + 0.15 * srScore + 0.05 * healthScore;
                    reason = "EWMA latency " + Math.round(p.getEwmaLatencyMs()) + "ms";
                }
                case LOWEST_COST -> {
                    total = 0.75 * costScore + 0.15 * srScore + 0.10 * healthScore;
                    reason = "Estimated fee " + CurrencyUtils.formatMinorUnits(estFee, normCurrency)
                            + " (" + p.getFeePercentage().movePointRight(2).stripTrailingZeros().toPlainString()
                            + "% + " + CurrencyUtils.formatMinorUnits(p.getFixedFeeCents(), normCurrency) + ")";
                }
                case ROUND_ROBIN -> {
                    total = 0.50 + 0.01 * (10 - p.getPriorityOrder());
                    reason = "Balanced round-robin rotation";
                }
                default -> { // ADAPTIVE multi-factor weighted score
                    double wSum = rule.getWeightSuccessRate() + rule.getWeightLatency()
                            + rule.getWeightHealth() + rule.getWeightCost() + rule.getWeightAffinity();
                    if (wSum <= 0) wSum = 1.0;
                    total = (rule.getWeightSuccessRate() * srScore
                            + rule.getWeightLatency() * latScore
                            + rule.getWeightHealth() * healthScore
                            + rule.getWeightCost() * costScore
                            + rule.getWeightAffinity() * affinityScore) / wSum;
                    reason = String.format("Adaptive %.1f%% SR, %.0fms EWMA, %s",
                            srScore * 100.0, p.getEwmaLatencyMs(), p.getHealthStatus());
                }
            }

            if (preferredProviderCode != null && !preferredProviderCode.isBlank()
                    && preferredProviderCode.equalsIgnoreCase(p.getCode()) && eligible) {
                total = Math.min(1.0, total + 1.0); // pin eligible preferred provider to rank #1
                reason = "Preferred provider override (" + reason + ")";
            }

            if (!eligible) {
                total = 0.0;
                reason = exclusionReason;
            }

            scores.add(new ProviderScore(
                    p.getCode(),
                    p.getDisplayName(),
                    eligible,
                    exclusionReason,
                    round4(total),
                    round4(srScore),
                    round4(latScore),
                    round4(healthScore),
                    round4(costScore),
                    round4(affinityScore),
                    round4(p.getRollingSuccessRate()),
                    round2(p.getEwmaLatencyMs()),
                    estFee,
                    p.getCircuitState(),
                    p.getHealthStatus(),
                    reason
            ));
        }

        if (strategy == RoutingStrategy.ROUND_ROBIN) {
            List<ProviderScore> eligibleList = scores.stream().filter(ProviderScore::eligible).toList();
            List<ProviderScore> ineligibleList = scores.stream().filter(s -> !s.eligible()).toList();
            if (!eligibleList.isEmpty()) {
                int start = Math.floorMod(roundRobinIndex.getAndIncrement(), eligibleList.size());
                List<ProviderScore> rotated = new ArrayList<>();
                for (int i = 0; i < eligibleList.size(); i++) {
                    rotated.add(eligibleList.get((start + i) % eligibleList.size()));
                }
                rotated.addAll(ineligibleList);
                return rotated;
            }
        }

        scores.sort(Comparator.comparing(ProviderScore::eligible).reversed()
                .thenComparing(Comparator.comparingDouble(ProviderScore::totalScore).reversed()));
        return scores;
    }

    private boolean isCircuitEligible(PaymentProvider p, RoutingRule rule) {
        if (p.getCircuitState() != CircuitState.OPEN) return true;
        if (p.getCircuitOpenedAt() == null) return true;
        long elapsed = Duration.between(p.getCircuitOpenedAt(), Instant.now()).getSeconds();
        return elapsed >= rule.getCbOpenDurationSec();
    }

    private double computeAffinity(PaymentProvider p, String currency) {
        if (!p.supportsCurrency(currency)) return 0.10;
        String[] list = p.getSupportedCurrencies().split(",");
        if (list.length > 0 && list[0].trim().equalsIgnoreCase(currency)) return 1.0;
        if (list.length > 1 && list[1].trim().equalsIgnoreCase(currency)) return 0.85;
        return 0.65;
    }

    public long estimateFee(PaymentProvider p, long amountCents) {
        double pctFee = amountCents * p.getFeePercentage().doubleValue();
        return Math.round(pctFee) + p.getFixedFeeCents();
    }

    private double clamp01(double v) { return Math.max(0.0, Math.min(1.0, v)); }
    private double round2(double v) { return Math.round(v * 100.0) / 100.0; }
    private double round4(double v) { return Math.round(v * 10000.0) / 10000.0; }
}
