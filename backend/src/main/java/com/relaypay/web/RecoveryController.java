package com.relaypay.web;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.RecoveryJob;
import com.relaypay.domain.enums.RecoveryStatus;
import com.relaypay.repository.PaymentTransactionRepository;
import com.relaypay.repository.RecoveryJobRepository;
import com.relaypay.service.RecoveryService;
import com.relaypay.util.CurrencyUtils;
import com.relaypay.web.dto.PaymentDtos.PaymentResponse;
import com.relaypay.web.dto.PaymentDtos.RecoverRequest;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/recovery")
public class RecoveryController {
    public record RecoveryJobView(
            UUID id,
            UUID transactionId,
            String orderReference,
            long amountCents,
            String currency,
            RecoveryStatus status,
            int retryCount,
            int maxRetries,
            String lastProviderCode,
            String lastErrorCode,
            Instant nextRetryAt,
            String resolutionNote,
            Instant createdAt,
            Instant updatedAt
    ) {}

    private final RecoveryJobRepository recoveryRepo;
    private final PaymentTransactionRepository txRepo;
    private final RecoveryService recoveryService;

    public RecoveryController(
            RecoveryJobRepository recoveryRepo,
            PaymentTransactionRepository txRepo,
            RecoveryService recoveryService) {
        this.recoveryRepo = recoveryRepo;
        this.txRepo = txRepo;
        this.recoveryService = recoveryService;
    }

    @GetMapping("/jobs")
    public List<RecoveryJobView> listJobs(@RequestParam(required = false) RecoveryStatus status) {
        List<RecoveryJob> jobs = status != null
                ? recoveryRepo.findByStatusOrderByCreatedAtDesc(status)
                : recoveryRepo.findAllByOrderByCreatedAtDesc();
        return jobs.stream().map(j -> {
            PaymentTransaction tx = txRepo.findById(j.getTransactionId()).orElse(null);
            return new RecoveryJobView(
                    j.getId(), j.getTransactionId(),
                    tx != null ? tx.getOrderReference() : "UNKNOWN",
                    tx != null ? tx.getAmountCents() : 0,
                    tx != null ? tx.getCurrency() : CurrencyUtils.DEFAULT_CURRENCY,
                    j.getStatus(), j.getRetryCount(), j.getMaxRetries(),
                    j.getLastProviderCode(), j.getLastErrorCode(),
                    j.getNextRetryAt(), j.getResolutionNote(),
                    j.getCreatedAt(), j.getUpdatedAt()
            );
        }).toList();
    }

    @PostMapping("/jobs/{id}/retry")
    public PaymentResponse retryJob(@PathVariable UUID id, @RequestBody(required = false) RecoverRequest req) {
        String preferred = req != null ? req.preferredProvider() : null;
        return recoveryService.retryJobById(id, preferred);
    }

    @PostMapping("/process-due")
    public Map<String, Object> processDue() {
        int processed = recoveryService.processDueJobs();
        return Map.of("processedCount", processed, "timestamp", Instant.now().toString());
    }
}
