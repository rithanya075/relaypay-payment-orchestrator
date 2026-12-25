package com.relaypay.repository;

import com.relaypay.domain.RoutingRule;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface RoutingRuleRepository extends JpaRepository<RoutingRule, UUID> {
    Optional<RoutingRule> findFirstByActiveTrueOrderByUpdatedAtDesc();
}
