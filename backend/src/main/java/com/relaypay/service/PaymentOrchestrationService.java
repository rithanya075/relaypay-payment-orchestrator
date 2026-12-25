package com.relaypay.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relaypay.domain.*;
import com.relaypay.domain.enums.*;
import com.relaypay.idempotency.IdempotencyService;
import com.relaypay.provider.*;
import com.relaypay.repository.*;
import com.relaypay.resilience.CircuitBreakerService;
import com.relaypay.resilience.RetryPolicy;
import com.relaypay.routing.AdaptiveRoutingEngine;
import com.relaypay.routing.ProviderScore;
import com.relaypay.security.CryptoUtils;
import com.relaypay.util.CurrencyUtils;
import com.relaypay.web.dto.PaymentDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Service
public class PaymentOrchestrationService {
    private final MerchantRepository merchantRepo;
    private final PaymentProviderRepository providerRepo;
    private final PaymentTransactionRepository txRepo;
    private final PaymentAttemptRepository attemptRepo;
    private final RecoveryJobRepository recoveryRepo;
    private final ProviderAdapterRegistry adapterRegistry;
    private final AdaptiveRoutingEngine routingEngine;
    private final CircuitBreakerService circuitBreaker;
    private final IdempotencyService idempotencyService;
    private final RoutingRuleService routingRuleService;
    private final AuditService auditService;
    private final WebhookEventService webhookService;
    private final ObjectMapper objectMapper;

    public static class IdempotencyConflictException extends RuntimeException {
        public IdempotencyConflictException(String message) { super(message); }
    }

    public static class RequestInProgressException extends RuntimeException {
        public RequestInProgressException(String message) { super(message); }
    }

    public record ExecutionOutcome(PaymentResponse response, boolean idempotentReplay, int httpStatus) {}

    public PaymentOrchestrationService(
            MerchantRepository merchantRepo,
            PaymentProviderRepository providerRepo,
            PaymentTransactionRepository txRepo,
            PaymentAttemptRepository attemptRepo,
            RecoveryJobRepository recoveryRepo,
            ProviderAdapterRegistry adapterRegistry,
            AdaptiveRoutingEngine routingEngine,
            CircuitBreakerService circuitBreaker,
            IdempotencyService idempotencyService,
            RoutingRuleService routingRuleService,
            AuditService auditService,
            WebhookEventService webhookService,
            ObjectMapper objectMapper) {
        this.merchantRepo = merchantRepo;
        this.providerRepo = providerRepo;
        this.txRepo = txRepo;
        this.attemptRepo = attemptRepo;
        this.recoveryRepo = recoveryRepo;
        this.adapterRegistry = adapterRegistry;
        this.routingEngine = routingEngine;
        this.circuitBreaker = circuitBreaker;
        this.idempotencyService = idempotencyService;
        this.routingRuleService = routingRuleService;
        this.auditService = auditService;
        this.webhookService = webhookService;
        this.objectMapper = objectMapper;
    }

    public Merchant resolveDefaultMerchant() {
        return merchantRepo.findFirstByStatusOrderByCreatedAtAsc("ACTIVE")
                .orElseThrow(() -> new IllegalStateException("No active merchant configured"));
    }

    public ExecutionOutcome initiatePayment(CreatePaymentRequest req, String idempotencyKeyHeader, String correlationId) {
        Merchant merchant = resolveDefaultMerchant();
        String idempotencyKey = (idempotencyKeyHeader != null && !idempotencyKeyHeader.isBlank())
                ? idempotencyKeyHeader.trim()
                : (req.idempotencyKey() != null && !req.idempotencyKey().isBlank()
                    ? req.idempotencyKey().trim()
                    : "auto_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16));

        String currency = CurrencyUtils.validateAndNormalizeCurrency(req.currency());
        String requestHash = CryptoUtils.sha256Hex(
                req.amountCents() + "|" + currency + "|" + req.paymentMethod() + "|"
                        + (req.orderReference() == null ? "" : req.orderReference()) + "|"
                        + (req.customerEmail() == null ? "" : req.customerEmail().toLowerCase()) + "|"
                        + (req.preferredProviderCode() == null ? "" : req.preferredProviderCode().toUpperCase())
        );

        IdempotencyService.CheckResult check = idempotencyService.checkAndLock(merchant.getId(), idempotencyKey, requestHash);
        if (check.conflict()) {
            throw new IdempotencyConflictException("Idempotency-Key '" + idempotencyKey
                    + "' was already used with a different payment payload.");
        }
        if (check.inProgress()) {
            throw new RequestInProgressException("A payment with Idempotency-Key '" + idempotencyKey + "' is currently processing.");
        }
        if (check.replay()) {
            try {
                PaymentResponse cached = objectMapper.readValue(check.existing().getResponseBody(), PaymentResponse.class);
                return new ExecutionOutcome(cached, true, 200);
            } catch (Exception e) {
                Optional<PaymentTransaction> txOpt = txRepo.findByMerchantIdAndIdempotencyKey(merchant.getId(), idempotencyKey);
                if (txOpt.isPresent()) {
                    return new ExecutionOutcome(toResponse(txOpt.get()), true, 200);
                }
            }
        }

        try {
            RoutingRule rule = routingRuleService.getActiveRule();
            RoutingStrategy effectiveStrategy = req.routingStrategy() != null ? req.routingStrategy() : rule.getStrategy();

            PaymentTransaction tx = new PaymentTransaction();
            tx.setId(UUID.randomUUID());
            tx.setMerchantId(merchant.getId());
            tx.setIdempotencyKey(idempotencyKey);
            tx.setOrderReference(req.orderReference() != null && !req.orderReference().isBlank()
                    ? req.orderReference().trim()
                    : "ORD-" + (100000 + Math.abs(tx.getId().hashCode() % 900000)));
            tx.setAmountCents(req.amountCents());
            tx.setCurrency(currency);
            tx.setStatus(PaymentStatus.PROCESSING);
            tx.setPaymentMethod(req.paymentMethod());
            tx.setCustomerEmailMasked(CryptoUtils.maskEmail(req.customerEmail()));
            tx.setDescription(req.description() != null ? req.description() : "Simulated merchant checkout");
            tx.setPreferredProviderCode(req.preferredProviderCode() != null && !req.preferredProviderCode().isBlank()
                    ? req.preferredProviderCode().toUpperCase() : null);
            tx.setRoutingStrategy(effectiveStrategy);
            tx.setCorrelationId(correlationId);
            tx.setCreatedAt(Instant.now());
            tx.setUpdatedAt(Instant.now());
            tx = txRepo.save(tx);

            executeWithFailover(tx, rule, Boolean.TRUE.equals(req.simulateDecline()), correlationId, false);
            PaymentResponse response = toResponse(tx);

            try {
                String json = objectMapper.writeValueAsString(response);
                idempotencyService.store(merchant.getId(), idempotencyKey, requestHash, tx.getId(), 201, json);
            } catch (Exception ignored) {
                // Non-fatal serialization fallback
            }

            return new ExecutionOutcome(response, false, 201);
        } finally {
            idempotencyService.releaseLock(merchant.getId(), idempotencyKey);
        }
    }

    public PaymentTransaction executeWithFailover(
            PaymentTransaction tx,
            RoutingRule rule,
            boolean simulateDecline,
            String correlationId,
            boolean isRecoveryAttempt) {

        long startMs = System.currentTimeMillis();
        List<PaymentProvider> allProviders = providerRepo.findAllByOrderByPriorityOrderAsc();
        List<ProviderScore> ranked = routingEngine.scoreAndRank(
                allProviders, rule, tx.getAmountCents(), tx.getCurrency(),
                tx.getRoutingStrategy(), tx.getPreferredProviderCode());

        int existingAttempts = attemptRepo.findByTransactionIdOrderByAttemptNumberAsc(tx.getId()).size();
        int attemptNum = existingAttempts;
        int maxAttempts = Math.max(1, rule.getMaxRetries() + 1);
        int localAttempts = 0;
        String lastErrorCode = null;
        String lastErrorMessage = null;
        String lastProvider = null;
        boolean sawTransientFailure = false;

        Map<String, PaymentProvider> providerMap = new HashMap<>();
        allProviders.forEach(p -> providerMap.put(p.getCode(), p));

        // Record skipped open-circuit providers so the operator sees full trace visibility
        for (ProviderScore score : ranked) {
            if (!score.eligible()) {
                attemptNum++;
                PaymentAttempt skipped = new PaymentAttempt();
                skipped.setId(UUID.randomUUID());
                skipped.setTransactionId(tx.getId());
                skipped.setAttemptNumber(attemptNum);
                skipped.setProviderCode(score.providerCode());
                skipped.setStatus(AttemptStatus.SKIPPED_CIRCUIT_OPEN);
                skipped.setErrorCode("CIRCUIT_OPEN");
                skipped.setErrorMessage(score.exclusionReason());
                skipped.setRetryable(true);
                skipped.setLatencyMs(0);
                skipped.setBackoffDelayMs(0);
                skipped.setRoutingScore(score.totalScore());
                skipped.setRoutingReason(score.exclusionReason());
                skipped.setAttemptedAt(Instant.now());
                attemptRepo.save(skipped);
            }
        }

        List<ProviderScore> eligibleCandidates = ranked.stream().filter(ProviderScore::eligible).toList();
        if (eligibleCandidates.isEmpty()) {
            lastErrorCode = "NO_HEALTHY_PROVIDERS";
            lastErrorMessage = "All payment providers are disabled or have OPEN circuit breakers.";
            sawTransientFailure = true;
        } else {
            // Try eligible providers in ranked order; allow retry with backoff if fewer providers than maxAttempts
            int idx = 0;
            while (localAttempts < maxAttempts && !eligibleCandidates.isEmpty()) {
                ProviderScore candidate = eligibleCandidates.get(idx % eligibleCandidates.size());
                PaymentProvider provider = providerMap.get(candidate.providerCode());
                PaymentProviderAdapter adapter = adapterRegistry.getAdapter(candidate.providerCode()).orElse(null);
                idx++;

                if (provider == null || adapter == null || !circuitBreaker.allowRequest(provider, rule)) {
                    if (idx >= eligibleCandidates.size()) break;
                    continue;
                }

                long backoffDelayMs = 0;
                if (localAttempts > 0) {
                    backoffDelayMs = RetryPolicy.computeBackoffMs(localAttempts, rule.getBaseBackoffMs(), rule.getMaxBackoffMs());
                    RetryPolicy.sleepForBackoff(backoffDelayMs);
                }

                localAttempts++;
                attemptNum++;
                lastProvider = candidate.providerCode();

                ProviderRequest pReq = new ProviderRequest(
                        tx.getId(), tx.getOrderReference(), tx.getAmountCents(),
                        tx.getCurrency(), tx.getPaymentMethod(),
                        tx.getIdempotencyKey() + ":att:" + attemptNum,
                        tx.getCustomerEmailMasked(), simulateDecline
                );

                ProviderResponse pRes = adapter.charge(pReq);

                PaymentAttempt attempt = new PaymentAttempt();
                attempt.setId(UUID.randomUUID());
                attempt.setTransactionId(tx.getId());
                attempt.setAttemptNumber(attemptNum);
                attempt.setProviderCode(candidate.providerCode());
                attempt.setLatencyMs(pRes.latencyMs());
                attempt.setBackoffDelayMs(backoffDelayMs);
                attempt.setRoutingScore(Math.min(1.0, candidate.totalScore()));
                attempt.setRoutingReason(candidate.reason());
                attempt.setRetryable(pRes.retryable());
                attempt.setAttemptedAt(Instant.now());

                if (pRes.success()) {
                    attempt.setStatus(AttemptStatus.SUCCEEDED);
                    attempt.setProviderReference(pRes.providerReference());
                    attemptRepo.save(attempt);

                    circuitBreaker.recordSuccess(candidate.providerCode(), pRes.latencyMs(), rule, correlationId);

                    tx.setSelectedProviderCode(candidate.providerCode());
                    tx.setProviderReference(pRes.providerReference());
                    tx.setFailoverUsed(localAttempts > 1 || isRecoveryAttempt);
                    tx.setStatus(isRecoveryAttempt ? PaymentStatus.RECOVERED : PaymentStatus.SUCCEEDED);
                    tx.setFailureCode(null);
                    tx.setFailureMessage(null);
                    tx.setAttemptCount(attemptNum);
                    tx.setProcessingTimeMs(tx.getProcessingTimeMs() + Math.max(pRes.latencyMs(), System.currentTimeMillis() - startMs));
                    tx.setUpdatedAt(Instant.now());
                    txRepo.save(tx);

                    if (tx.isFailoverUsed()) {
                        auditService.log("TRANSACTION", tx.getId().toString(),
                                isRecoveryAttempt ? "TX_RECOVERED" : "TX_FAILOVER_SUCCEEDED",
                                "ORCHESTRATOR",
                                String.format("Payment %s succeeded via %s after %d attempts.",
                                        tx.getOrderReference(), candidate.providerCode(), attemptNum),
                                correlationId);
                    }
                    webhookService.emit(tx, isRecoveryAttempt ? "payment.recovered" : "payment.succeeded");
                    return tx;
                }

                // Failure path
                attempt.setStatus(pRes.timeout() ? AttemptStatus.TIMEOUT : AttemptStatus.FAILED);
                attempt.setErrorCode(pRes.errorCode());
                attempt.setErrorMessage(pRes.errorMessage());
                attemptRepo.save(attempt);

                lastErrorCode = pRes.errorCode();
                lastErrorMessage = pRes.errorMessage();

                if (!pRes.retryable()) {
                    // Business decline: DO NOT trip circuit breaker, DO NOT retry/failover!
                    tx.setSelectedProviderCode(candidate.providerCode());
                    tx.setStatus(PaymentStatus.FAILED);
                    tx.setFailureCode(lastErrorCode);
                    tx.setFailureMessage(lastErrorMessage);
                    tx.setAttemptCount(attemptNum);
                    tx.setProcessingTimeMs(tx.getProcessingTimeMs() + Math.max(pRes.latencyMs(), System.currentTimeMillis() - startMs));
                    tx.setUpdatedAt(Instant.now());
                    txRepo.save(tx);
                    webhookService.emit(tx, "payment.failed");
                    return tx;
                }

                // Transient error: update circuit breaker & continue failover loop
                sawTransientFailure = true;
                circuitBreaker.recordTransientFailure(candidate.providerCode(), pRes.latencyMs(), pRes.errorCode(), rule, correlationId);
            }
        }

        // All immediate attempts exhausted
        tx.setSelectedProviderCode(lastProvider);
        tx.setAttemptCount(attemptNum);
        tx.setFailureCode(lastErrorCode);
        tx.setFailureMessage(lastErrorMessage);
        tx.setProcessingTimeMs(tx.getProcessingTimeMs() + (System.currentTimeMillis() - startMs));
        tx.setUpdatedAt(Instant.now());

        if (sawTransientFailure && !isRecoveryAttempt) {
            tx.setStatus(PaymentStatus.RECOVERING);
            txRepo.save(tx);
            enqueueRecoveryJob(tx, lastProvider, lastErrorCode, rule);
            auditService.log("TRANSACTION", tx.getId().toString(), "TX_QUEUED_RECOVERY", "ORCHESTRATOR",
                    "All immediate attempts failed (" + lastErrorCode + "); queued for async recovery with backoff.", correlationId);
            webhookService.emit(tx, "payment.recovering");
        } else {
            tx.setStatus(PaymentStatus.FAILED);
            txRepo.save(tx);
            webhookService.emit(tx, "payment.failed");
        }
        return tx;
    }

    private void enqueueRecoveryJob(PaymentTransaction tx, String lastProvider, String lastErrorCode, RoutingRule rule) {
        RecoveryJob job = new RecoveryJob();
        job.setId(UUID.randomUUID());
        job.setTransactionId(tx.getId());
        job.setStatus(RecoveryStatus.PENDING);
        job.setRetryCount(0);
        job.setMaxRetries(Math.max(2, rule.getMaxRetries()));
        job.setLastProviderCode(lastProvider);
        job.setLastErrorCode(lastErrorCode);
        job.setNextRetryAt(Instant.now().plus(Duration.ofSeconds(15)));
        job.setResolutionNote("Awaiting automated recovery window");
        job.setCreatedAt(Instant.now());
        job.setUpdatedAt(Instant.now());
        recoveryRepo.save(job);
    }

    @Transactional
    public PaymentResponse cancelTransaction(UUID id) {
        PaymentTransaction tx = txRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found: " + id));
        if (tx.getStatus() == PaymentStatus.SUCCEEDED || tx.getStatus() == PaymentStatus.RECOVERED) {
            throw new IllegalStateException("Cannot cancel a completed payment.");
        }
        tx.setStatus(PaymentStatus.CANCELLED);
        tx.setUpdatedAt(Instant.now());
        txRepo.save(tx);
        auditService.log("TRANSACTION", id.toString(), "TX_CANCELLED", "OPERATOR",
                "Cancelled transaction " + tx.getOrderReference(), null);
        webhookService.emit(tx, "payment.cancelled");
        return toResponse(tx);
    }

    public PaymentResponse getPayment(UUID id) {
        PaymentTransaction tx = txRepo.findById(id)
                .orElseThrow(() -> new NoSuchElementException("Transaction not found: " + id));
        return toResponse(tx);
    }

    public PaymentResponse toResponse(PaymentTransaction tx) {
        List<PaymentAttemptDto> attempts = attemptRepo.findByTransactionIdOrderByAttemptNumberAsc(tx.getId())
                .stream()
                .map(a -> new PaymentAttemptDto(
                        a.getId(), a.getAttemptNumber(), a.getProviderCode(), a.getStatus(),
                        a.getErrorCode(), a.getErrorMessage(), a.isRetryable(),
                        a.getLatencyMs(), a.getBackoffDelayMs(), a.getRoutingScore(),
                        a.getRoutingReason(), a.getProviderReference(), a.getAttemptedAt()
                )).toList();

        return new PaymentResponse(
                tx.getId(), tx.getOrderReference(), tx.getIdempotencyKey(),
                tx.getAmountCents(), tx.getCurrency(), tx.getStatus(),
                tx.getPaymentMethod(), tx.getCustomerEmailMasked(), tx.getDescription(),
                tx.getSelectedProviderCode(), tx.getPreferredProviderCode(), tx.getProviderReference(),
                tx.getRoutingStrategy(), tx.isFailoverUsed(), tx.getAttemptCount(),
                tx.getProcessingTimeMs(), tx.getFailureCode(), tx.getFailureMessage(),
                tx.getCorrelationId(), tx.getCreatedAt(), tx.getUpdatedAt(), attempts
        );
    }
}
