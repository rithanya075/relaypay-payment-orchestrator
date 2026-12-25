package com.relaypay.web;

import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.service.PaymentOrchestrationService;
import com.relaypay.util.CurrencyUtils;
import com.relaypay.web.dto.PaymentDtos.CreatePaymentRequest;
import com.relaypay.web.dto.PaymentDtos.PaymentResponse;
import com.relaypay.web.dto.ProviderDtos.BurstRequest;
import org.springframework.web.bind.annotation.*;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

@RestController
@RequestMapping("/api/v1/simulator")
public class SimulatorController {
    private final PaymentOrchestrationService orchestrationService;

    public SimulatorController(PaymentOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @PostMapping("/burst")
    public Map<String, Object> fireBurst(@RequestBody(required = false) BurstRequest req) {
        int count = req == null ? 8 : Math.max(1, Math.min(req.count(), 25));
        long minAmt = (req == null || req.minAmountCents() <= 0) ? 49900 : req.minAmountCents();
        long maxAmt = (req == null || req.maxAmountCents() < minAmt) ? 4999900 : req.maxAmountCents();
        String currency = (req != null && req.currency() != null && !req.currency().isBlank())
                ? CurrencyUtils.validateAndNormalizeCurrency(req.currency())
                : CurrencyUtils.DEFAULT_CURRENCY;
        String[] methods = {"UPI •• demo@okaxis", "UPI •• buyer@ybl", "RuPay •••• 6071", "VISA •••• 4242", "MASTERCARD •••• 5100", "NetBanking • HDFC"};

        ThreadLocalRandom rng = ThreadLocalRandom.current();
        List<PaymentResponse> results = new ArrayList<>();
        int succeeded = 0, failovers = 0, failed = 0, recovering = 0;

        for (int i = 0; i < count; i++) {
            long amt = rng.nextLong(minAmt, maxAmt + 1);
            String method = methods[rng.nextInt(methods.length)];
            String idem = "sim_" + UUID.randomUUID().toString().replace("-", "").substring(0, 14);
            CreatePaymentRequest pReq = new CreatePaymentRequest(
                    amt, currency, method,
                    "SIM-" + rng.nextInt(100000, 999999),
                    idem, "loadtest@relaypay.in",
                    "Adaptive INR routing simulator burst tx",
                    null, null, false
            );
            PaymentResponse res = orchestrationService.initiatePayment(pReq, idem, "sim-burst").response();
            results.add(res);
            if (res.status() == PaymentStatus.SUCCEEDED || res.status() == PaymentStatus.RECOVERED) succeeded++;
            if (res.status() == PaymentStatus.FAILED) failed++;
            if (res.status() == PaymentStatus.RECOVERING) recovering++;
            if (res.failoverUsed()) failovers++;
        }

        return Map.of(
                "totalSent", count,
                "succeeded", succeeded,
                "failoversUsed", failovers,
                "recovering", recovering,
                "failed", failed,
                "transactions", results
        );
    }
}
