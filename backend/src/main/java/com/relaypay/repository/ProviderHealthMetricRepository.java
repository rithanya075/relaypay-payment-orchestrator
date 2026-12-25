package com.relaypay.repository;

import com.relaypay.domain.ProviderHealthMetric;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ProviderHealthMetricRepository extends JpaRepository<ProviderHealthMetric, UUID> {
    List<ProviderHealthMetric> findByProviderCodeOrderByRecordedAtDesc(String providerCode, Pageable pageable);
}
