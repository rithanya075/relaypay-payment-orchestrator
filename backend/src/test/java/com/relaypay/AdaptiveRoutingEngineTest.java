package com.relaypay;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.domain.enums.RoutingStrategy;
import com.relaypay.routing.AdaptiveRoutingEngine;
import com.relaypay.routing.ProviderScore;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AdaptiveRoutingEngineTest {
    private final AdaptiveRoutingEngine engine = new AdaptiveRoutingEngine();

    private PaymentProvider makeProvider(String code, int priority, double sr, double latency, String feePct, int fixedFee,
                                         String currencies, CircuitState circuit, HealthStatus health) {
        PaymentProvider p = new PaymentProvider();
        p.setId(UUID.randomUUID());
        p.setCode(code);
        p.setDisplayName(code);
        p.setEnabled(true);
        p.setPriorityOrder(priority);
        p.setRollingSuccessRate(sr);
        p.setEwmaLatencyMs(latency);
        p.setFeePercentage(new BigDecimal(feePct));
        p.setFixedFeeCents(fixedFee);
        p.setSupportedCurrencies(currencies);
        p.setCircuitState(circuit);
        p.setHealthStatus(health);
        p.setCircuitOpenedAt(circuit == CircuitState.OPEN ? Instant.now() : null);
        return p;
    }

    @Test
    void adaptiveStrategyPrefersHighSuccessLowLatencyAndExcludesOpenCircuit() {
        PaymentProvider openFast = makeProvider("NOVA_PAY", 1, 0.99, 90, "0.0200", 300, "INR", CircuitState.OPEN, HealthStatus.DOWN);
        PaymentProvider healthyBalanced = makeProvider("VELTRIX", 2, 0.97, 150, "0.0185", 250, "INR", CircuitState.CLOSED, HealthStatus.HEALTHY);
        PaymentProvider degradedSlow = makeProvider("KINETIX", 3, 0.72, 950, "0.0150", 200, "INR", CircuitState.CLOSED, HealthStatus.DEGRADED);

        RoutingRule rule = new RoutingRule();
        rule.setStrategy(RoutingStrategy.ADAPTIVE);
        rule.setCbOpenDurationSec(60);

        List<ProviderScore> ranked = engine.scoreAndRank(List.of(openFast, healthyBalanced, degradedSlow), rule, 199900, "INR", null, null);

        assertThat(ranked.get(0).providerCode()).isEqualTo("VELTRIX");
        assertThat(ranked.get(0).eligible()).isTrue();
        assertThat(ranked.get(0).affinityScore()).isEqualTo(1.0);
        assertThat(ranked.get(2).providerCode()).isEqualTo("NOVA_PAY");
        assertThat(ranked.get(2).eligible()).isFalse();
        assertThat(ranked.get(2).totalScore()).isEqualTo(0.0);
    }

    @Test
    void lowestCostStrategyRanksCheapestProviderFirstWithInrReason() {
        PaymentProvider expensive = makeProvider("NOVA_PAY", 1, 0.98, 120, "0.0200", 300, "INR", CircuitState.CLOSED, HealthStatus.HEALTHY);
        PaymentProvider cheapest = makeProvider("KINETIX", 3, 0.94, 210, "0.0150", 200, "INR", CircuitState.CLOSED, HealthStatus.HEALTHY);

        RoutingRule rule = new RoutingRule();
        rule.setStrategy(RoutingStrategy.LOWEST_COST);

        List<ProviderScore> ranked = engine.scoreAndRank(List.of(expensive, cheapest), rule, 500000, "INR", null, null);

        assertThat(ranked.get(0).providerCode()).isEqualTo("KINETIX");
        assertThat(ranked.get(0).estimatedFeeCents()).isLessThan(ranked.get(1).estimatedFeeCents());
        assertThat(ranked.get(0).reason()).contains("₹").doesNotContain("¢");
    }

    @Test
    void defaultsToInrWhenCurrencyOmitted() {
        PaymentProvider p = makeProvider("KINETIX", 1, 0.96, 180, "0.0150", 200, "INR", CircuitState.CLOSED, HealthStatus.HEALTHY);
        RoutingRule rule = new RoutingRule();
        rule.setStrategy(RoutingStrategy.ADAPTIVE);

        List<ProviderScore> ranked = engine.scoreAndRank(List.of(p), rule, 149900, null, null, null);

        assertThat(ranked.get(0).affinityScore()).isEqualTo(1.0);
        assertThat(ranked.get(0).eligible()).isTrue();
    }
}
