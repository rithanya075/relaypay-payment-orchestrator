package com.relaypay.service;

import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.RoutingStrategy;
import com.relaypay.repository.RoutingRuleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Instant;
import java.util.UUID;

@Service
public class RoutingRuleService {
    private final RoutingRuleRepository repo;
    private final AuditService auditService;

    public RoutingRuleService(RoutingRuleRepository repo, AuditService auditService) {
        this.repo = repo;
        this.auditService = auditService;
    }

    public RoutingRule getActiveRule() {
        return repo.findFirstByActiveTrueOrderByUpdatedAtDesc()
                .orElseGet(() -> {
                    RoutingRule rule = new RoutingRule();
                    rule.setId(UUID.fromString("22222222-2222-2222-2222-222222222201"));
                    rule.setName("Default Adaptive Multi-Factor Policy");
                    rule.setStrategy(RoutingStrategy.ADAPTIVE);
                    rule.setActive(true);
                    rule.setUpdatedAt(Instant.now());
                    return repo.save(rule);
                });
    }

    @Transactional
    public RoutingRule updateActiveRule(RoutingRule updated) {
        RoutingRule rule = getActiveRule();
        if (updated.getName() != null && !updated.getName().isBlank()) rule.setName(updated.getName());
        if (updated.getStrategy() != null) rule.setStrategy(updated.getStrategy());
        rule.setWeightSuccessRate(clamp(updated.getWeightSuccessRate(), 0, 1));
        rule.setWeightLatency(clamp(updated.getWeightLatency(), 0, 1));
        rule.setWeightHealth(clamp(updated.getWeightHealth(), 0, 1));
        rule.setWeightCost(clamp(updated.getWeightCost(), 0, 1));
        rule.setWeightAffinity(clamp(updated.getWeightAffinity(), 0, 1));
        rule.setMaxRetries(Math.max(0, Math.min(updated.getMaxRetries(), 6)));
        rule.setBaseBackoffMs(Math.max(25, Math.min(updated.getBaseBackoffMs(), 5000)));
        rule.setMaxBackoffMs(Math.max(rule.getBaseBackoffMs(), Math.min(updated.getMaxBackoffMs(), 30000)));
        rule.setCbFailureThreshold(Math.max(1, Math.min(updated.getCbFailureThreshold(), 25)));
        rule.setCbOpenDurationSec(Math.max(5, Math.min(updated.getCbOpenDurationSec(), 600)));
        rule.setCbHalfOpenProbes(Math.max(1, Math.min(updated.getCbHalfOpenProbes(), 10)));
        rule.setUpdatedAt(Instant.now());
        RoutingRule saved = repo.save(rule);
        auditService.log("ROUTING_RULE", saved.getId().toString(), "ROUTING_UPDATED", "OPERATOR",
                String.format("Strategy=%s, Weights(SR=%.2f,LAT=%.2f,H=%.2f,COST=%.2f,AFF=%.2f), Retries=%d, CB=%d/%ds",
                        saved.getStrategy(), saved.getWeightSuccessRate(), saved.getWeightLatency(),
                        saved.getWeightHealth(), saved.getWeightCost(), saved.getWeightAffinity(),
                        saved.getMaxRetries(), saved.getCbFailureThreshold(), saved.getCbOpenDurationSec()),
                null);
        return saved;
    }

    private double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
