package com.relaypay.service;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.RecoveryJob;
import com.relaypay.domain.RoutingRule;
import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.domain.enums.RecoveryStatus;
import com.relaypay.repository.PaymentTransactionRepository;
import com.relaypay.repository.RecoveryJobRepository;
import com.relaypay.web.dto.PaymentDtos.PaymentResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class RecoveryService {
    private final RecoveryJobRepository recoveryRepo;
    private final PaymentTransactionRepository txRepo;
    private final PaymentOrchestrationService orchestrationService;
    private final RoutingRuleService routingRuleService;
    private final AuditService auditService;
    private final boolean schedulerEnabled;

    public RecoveryService(
            RecoveryJobRepository recoveryRepo,
            PaymentTransactionRepository txRepo,
            PaymentOrchestrationService orchestrationService,
            RoutingRuleService routingRuleService,
            AuditService auditService,
            @Value("${relaypay.recovery.enabled:true}") boolean schedulerEnabled) {
        this.recoveryRepo = recoveryRepo;
        this.txRepo = txRepo;
        this.orchestrationService = orchestrationService;
        this.routingRuleService = routingRuleService;
        this.auditService = auditService;
        this.schedulerEnabled = schedulerEnabled;
    }

    @Scheduled(fixedDelayString = "${relaypay.recovery.interval-ms:10000}", initialDelay = 20000)
    public void scheduledRecoveryTick() {
        if (!schedulerEnabled) return;
        processDueJobs();
    }

    public int processDueJobs() {
        List<RecoveryJob> due = recoveryRepo.findByStatusAndNextRetryAtLessThanEqualOrderByNextRetryAtAsc(
                RecoveryStatus.PENDING, Instant.now());
        int processed = 0;
        for (RecoveryJob job : due) {
            try {
                executeJob(job, null, "AUTO_SCHEDULER");
                processed++;
            } catch (Exception ignored) {
                // Continue processing remaining recovery queue
            }
        }
        return processed;
    }

    public PaymentResponse retryJobById(UUID jobId, String preferredProvider) {
        RecoveryJob job = recoveryRepo.findById(jobId)
                .orElseThrow(() -> new NoSuchElementException("Recovery job not found: " + jobId));
        return executeJob(job, preferredProvider, "OPERATOR");
    }

    public PaymentResponse recoverByTransactionId(UUID transactionId, String preferredProvider) {
        PaymentTransaction tx = txRepo.findById(transactionId)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found: " + transactionId));
        if (tx.getStatus() == PaymentStatus.SUCCEEDED || tx.getStatus() == PaymentStatus.RECOVERED) {
            return orchestrationService.toResponse(tx);
        }

        RecoveryJob job = recoveryRepo.findFirstByTransactionIdOrderByCreatedAtDesc(transactionId)
                .orElseGet(() -> {
                    RecoveryJob created = new RecoveryJob();
                    created.setId(UUID.randomUUID());
                    created.setTransactionId(tx.getId());
                    created.setStatus(RecoveryStatus.PENDING);
                    created.setRetryCount(0);
                    created.setMaxRetries(3);
                    created.setLastProviderCode(tx.getSelectedProviderCode());
                    created.setLastErrorCode(tx.getFailureCode());
                    created.setNextRetryAt(Instant.now());
                    created.setCreatedAt(Instant.now());
                    created.setUpdatedAt(Instant.now());
                    return recoveryRepo.save(created);
                });

        return executeJob(job, preferredProvider, "OPERATOR");
    }

    private PaymentResponse executeJob(RecoveryJob job, String preferredProvider, String actor) {
        PaymentTransaction tx = txRepo.findById(job.getTransactionId())
                .orElseThrow(() -> new NoSuchElementException("Transaction not found: " + job.getTransactionId()));

        if (tx.getStatus() == PaymentStatus.SUCCEEDED || tx.getStatus() == PaymentStatus.RECOVERED) {
            job.setStatus(RecoveryStatus.SUCCEEDED);
            job.setResolutionNote("Already completed via " + tx.getSelectedProviderCode());
            job.setUpdatedAt(Instant.now());
            recoveryRepo.save(job);
            return orchestrationService.toResponse(tx);
        }

        RoutingRule rule = routingRuleService.getActiveRule();
        job.setStatus(RecoveryStatus.PROCESSING);
        job.setRetryCount(job.getRetryCount() + 1);
        job.setUpdatedAt(Instant.now());
        recoveryRepo.save(job);

        if (preferredProvider != null && !preferredProvider.isBlank()) {
            tx.setPreferredProviderCode(preferredProvider.toUpperCase());
        }
        tx.setStatus(PaymentStatus.RECOVERING);
        txRepo.save(tx);

        orchestrationService.executeWithFailover(tx, rule, false, tx.getCorrelationId(), true);

        if (tx.getStatus() == PaymentStatus.RECOVERED || tx.getStatus() == PaymentStatus.SUCCEEDED) {
            job.setStatus(RecoveryStatus.SUCCEEDED);
            job.setLastProviderCode(tx.getSelectedProviderCode());
            job.setLastErrorCode(null);
            job.setResolutionNote("Recovered successfully via " + tx.getSelectedProviderCode() + " by " + actor);
        } else if (job.getRetryCount() >= job.getMaxRetries() || "INSUFFICIENT_FUNDS".equals(tx.getFailureCode())) {
            job.setStatus(RecoveryStatus.DEAD_LETTER);
            job.setLastProviderCode(tx.getSelectedProviderCode());
            job.setLastErrorCode(tx.getFailureCode());
            job.setResolutionNote("Moved to dead-letter queue after " + job.getRetryCount() + " attempts (" + tx.getFailureCode() + ")");
            tx.setStatus(PaymentStatus.FAILED);
            txRepo.save(tx);
            auditService.log("RECOVERY_JOB", job.getId().toString(), "RECOVERY_DEAD_LETTER", actor,
                    "Job exhausted retries for " + tx.getOrderReference(), tx.getCorrelationId());
        } else {
            long delaySec = Math.min(300, (long) (15 * Math.pow(2, job.getRetryCount() - 1)));
            job.setStatus(RecoveryStatus.PENDING);
            job.setLastProviderCode(tx.getSelectedProviderCode());
            job.setLastErrorCode(tx.getFailureCode());
            job.setNextRetryAt(Instant.now().plus(Duration.ofSeconds(delaySec)));
            job.setResolutionNote("Retry #" + job.getRetryCount() + " failed; next scheduled in " + delaySec + "s");
        }
        job.setUpdatedAt(Instant.now());
        recoveryRepo.save(job);
        return orchestrationService.toResponse(tx);
    }
}
