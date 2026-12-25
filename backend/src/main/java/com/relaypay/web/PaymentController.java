package com.relaypay.web;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.repository.PaymentTransactionRepository;
import com.relaypay.security.CorrelationIdFilter;
import com.relaypay.service.PaymentOrchestrationService;
import com.relaypay.service.PaymentOrchestrationService.ExecutionOutcome;
import com.relaypay.service.RecoveryService;
import com.relaypay.web.dto.PaymentDtos.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {
    private final PaymentOrchestrationService orchestrationService;
    private final RecoveryService recoveryService;
    private final PaymentTransactionRepository txRepo;

    public PaymentController(
            PaymentOrchestrationService orchestrationService,
            RecoveryService recoveryService,
            PaymentTransactionRepository txRepo) {
        this.orchestrationService = orchestrationService;
        this.recoveryService = recoveryService;
        this.txRepo = txRepo;
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> createPayment(
            @Valid @RequestBody CreatePaymentRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            HttpServletRequest httpReq) {
        String cid = String.valueOf(httpReq.getAttribute(CorrelationIdFilter.HEADER));
        ExecutionOutcome outcome = orchestrationService.initiatePayment(request, idempotencyKey, cid);
        return ResponseEntity.status(outcome.httpStatus())
                .header("X-Idempotent-Replay", String.valueOf(outcome.idempotentReplay()))
                .body(outcome.response());
    }

    @GetMapping
    public PagedResponse<PaymentResponse> listPayments(
            @RequestParam(required = false) PaymentStatus status,
            @RequestParam(required = false) String provider,
            @RequestParam(required = false) String currency,
            @RequestParam(defaultValue = "false") boolean failoverOnly,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        String normProvider = (provider == null || provider.isBlank()) ? null : provider.toUpperCase();
        String normCurrency = (currency == null || currency.isBlank()) ? null : currency.toUpperCase();
        String normSearch = (search == null || search.isBlank()) ? null : search.trim();
        Page<PaymentTransaction> res = txRepo.searchTransactions(
                status, normProvider, normCurrency, failoverOnly, normSearch,
                PageRequest.of(Math.max(0, page), Math.min(100, Math.max(1, size)))
        );
        List<PaymentResponse> items = res.getContent().stream()
                .map(orchestrationService::toResponse)
                .toList();
        return new PagedResponse<>(items, res.getNumber(), res.getSize(), res.getTotalElements(), res.getTotalPages());
    }

    @GetMapping("/{id}")
    public PaymentResponse getPayment(@PathVariable UUID id) {
        return orchestrationService.getPayment(id);
    }

    @PostMapping("/{id}/recover")
    public PaymentResponse recoverPayment(@PathVariable UUID id, @RequestBody(required = false) RecoverRequest req) {
        String preferred = req != null ? req.preferredProvider() : null;
        return recoveryService.recoverByTransactionId(id, preferred);
    }

    @PostMapping("/{id}/cancel")
    public PaymentResponse cancelPayment(@PathVariable UUID id) {
        return orchestrationService.cancelTransaction(id);
    }
}
