package com.relaypay.repository;

import com.relaypay.domain.RecoveryJob;
import com.relaypay.domain.enums.RecoveryStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RecoveryJobRepository extends JpaRepository<RecoveryJob, UUID> {
    List<RecoveryJob> findByStatusOrderByCreatedAtDesc(RecoveryStatus status);
    List<RecoveryJob> findAllByOrderByCreatedAtDesc();
    List<RecoveryJob> findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(RecoveryStatus status, Instant now);
    Optional<RecoveryJob> findFirstByTransactionIdOrderByCreatedAtDesc(UUID transactionId);
}
