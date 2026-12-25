package com.relaypay;

import com.relaypay.domain.PaymentProvider;
import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.CircuitState;
import com.relaypay.domain.enums.HealthStatus;
import com.relaypay.repository.PaymentProviderRepository;
import com.relaypay.resilience.CircuitBreakerService;
import com.relaypay.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CircuitBreakerServiceTest {
    private PaymentProviderRepository providerRepo;
    private CircuitBreakerService circuitBreaker;
    private PaymentProvider provider;
    private RoutingRule rule;

    @BeforeEach
    void setUp() {
        providerRepo = mock(PaymentProviderRepository.class);
        AuditService auditService = mock(AuditService.class);
        circuitBreaker = new CircuitBreakerService(providerRepo, auditService);

        provider = new PaymentProvider();
        provider.setId(UUID.randomUUID());
        provider.setCode("NOVA_PAY");
        provider.setEnabled(true);
        provider.setCircuitState(CircuitState.CLOSED);
        provider.setHealthStatus(HealthStatus.HEALTHY);
        provider.setEwmaLatencyMs(120.0);
        provider.setRollingSuccessRate(0.98);

        rule = new RoutingRule();
        rule.setCbFailureThreshold(3);
        rule.setCbOpenDurationSec(30);
        rule.setCbHalfOpenProbes(2);

        when(providerRepo.findByCode("NOVA_PAY")).thenReturn(Optional.of(provider));
        when(providerRepo.save(any(PaymentProvider.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void transitionsClosedToOpenToHalfOpenToClosed() {
        assertThat(circuitBreaker.allowRequest(provider, rule)).isTrue();

        circuitBreaker.recordTransientFailure("NOVA_PAY", 450, "PROVIDER_502", rule, "c1");
        circuitBreaker.recordTransientFailure("NOVA_PAY", 500, "PROVIDER_502", rule, "c2");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.CLOSED);
        assertThat(provider.getHealthStatus()).isEqualTo(HealthStatus.DEGRADED);

        circuitBreaker.recordTransientFailure("NOVA_PAY", 1200, "GATEWAY_TIMEOUT", rule, "c3");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.OPEN);
        assertThat(provider.getHealthStatus()).isEqualTo(HealthStatus.DOWN);
        assertThat(circuitBreaker.allowRequest(provider, rule)).isFalse();

        // Simulate cooldown elapsing -> transitions to HALF_OPEN on next request
        provider.setCircuitOpenedAt(Instant.now().minusSeconds(60));
        assertThat(circuitBreaker.allowRequest(provider, rule)).isTrue();
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.HALF_OPEN);

        // Second probe allowed, third blocked while in-flight
        assertThat(circuitBreaker.allowRequest(provider, rule)).isTrue();
        assertThat(circuitBreaker.allowRequest(provider, rule)).isFalse();

        // 2 consecutive probe successes restore CLOSED
        circuitBreaker.recordSuccess("NOVA_PAY", 130, rule, "c4");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.HALF_OPEN);
        circuitBreaker.recordSuccess("NOVA_PAY", 125, rule, "c5");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.CLOSED);
        assertThat(provider.getConsecutiveFailures()).isZero();
    }

    @Test
    void halfOpenProbeFailureReopensCircuit() {
        provider.setCircuitState(CircuitState.HALF_OPEN);
        provider.setHealthStatus(HealthStatus.DEGRADED);

        circuitBreaker.recordTransientFailure("NOVA_PAY", 900, "PROVIDER_UNAVAILABLE", rule, "probe-fail");

        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.OPEN);
        assertThat(provider.getHealthStatus()).isEqualTo(HealthStatus.DOWN);
        assertThat(provider.getCircuitOpenedAt()).isNotNull();
    }

    @Test
    void manualControlsSupportOpenHalfOpenCloseResetAndRejectUnknownAction() {
        circuitBreaker.manualControl("NOVA_PAY", "OPEN", "OPS");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.OPEN);

        circuitBreaker.manualControl("NOVA_PAY", "HALF_OPEN", "OPS");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.HALF_OPEN);

        circuitBreaker.manualControl("NOVA_PAY", "RESET", "OPS");
        assertThat(provider.getCircuitState()).isEqualTo(CircuitState.CLOSED);
        assertThat(provider.getHealthStatus()).isEqualTo(HealthStatus.HEALTHY);
        assertThat(provider.getConsecutiveFailures()).isZero();

        assertThatThrownBy(() -> circuitBreaker.manualControl("NOVA_PAY", "INVALID", "OPS"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
