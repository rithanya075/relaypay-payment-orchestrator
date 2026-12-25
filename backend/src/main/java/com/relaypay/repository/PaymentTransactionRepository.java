package com.relaypay.repository;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentTransactionRepository extends JpaRepository<PaymentTransaction, UUID> {
    Optional<PaymentTransaction> findByMerchantIdAndIdempotencyKey(UUID merchantId, String idempotencyKey);

    List<PaymentTransaction> findByCreatedAtAfterOrderByCreatedAtDesc(Instant since);

    @Query("""
        SELECT t FROM PaymentTransaction t
        WHERE (:status IS NULL OR t.status = :status)
          AND (:provider IS NULL OR t.selectedProviderCode = :provider)
          AND (:currency IS NULL OR t.currency = :currency)
          AND (:failoverOnly = false OR t.failoverUsed = true)
          AND (:search IS NULL OR LOWER(t.orderReference) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.idempotencyKey) LIKE LOWER(CONCAT('%', :search, '%'))
               OR LOWER(t.customerEmailMasked) LIKE LOWER(CONCAT('%', :search, '%')))
        ORDER BY t.createdAt DESC
    """)
    Page<PaymentTransaction> searchTransactions(
            @Param("status") PaymentStatus status,
            @Param("provider") String provider,
            @Param("currency") String currency,
            @Param("failoverOnly") boolean failoverOnly,
            @Param("search") String search,
            Pageable pageable);
}
