package com.relaypay.service;

import com.relaypay.domain.*;
import com.relaypay.domain.enums.*;
import com.relaypay.repository.*;
import com.relaypay.security.CryptoUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@Component
public class DataInitializer implements CommandLineRunner {
    private final MerchantRepository merchantRepo;
    private final PaymentProviderRepository providerRepo;
    private final RoutingRuleRepository ruleRepo;
    private final PaymentTransactionRepository txRepo;
    private final PaymentAttemptRepository attemptRepo;
    private final ProviderHealthMetricRepository metricRepo;
    private final RecoveryJobRepository recoveryRepo;
    private final AuditLogRepository auditRepo;
    private final String demoApiKey;

    public DataInitializer(
            MerchantRepository merchantRepo,
            PaymentProviderRepository providerRepo,
            RoutingRuleRepository ruleRepo,
            PaymentTransactionRepository txRepo,
            PaymentAttemptRepository attemptRepo,
            ProviderHealthMetricRepository metricRepo,
            RecoveryJobRepository recoveryRepo,
            AuditLogRepository auditRepo,
            @Value("${relaypay.security.demo-api-key:rp_live_demo_merchant_key_2026}") String demoApiKey) {
        this.merchantRepo = merchantRepo;
        this.providerRepo = providerRepo;
        this.ruleRepo = ruleRepo;
        this.txRepo = txRepo;
        this.attemptRepo = attemptRepo;
        this.metricRepo = metricRepo;
        this.recoveryRepo = recoveryRepo;
        this.auditRepo = auditRepo;
        this.demoApiKey = demoApiKey;
    }

    @Override
    public void run(String... args) {
        // 1. Seed default merchant (India-focused demo merchant)
        Merchant merchant = merchantRepo.findFirstByStatusOrderByCreatedAtAsc("ACTIVE")
                .orElseGet(() -> merchantRepo.save(new Merchant(
                        UUID.fromString("00000000-0000-0000-0000-000000000001"),
                        "Bharati Cloud Commerce (Demo)",
                        "payments@bharaticloud.example",
                        CryptoUtils.sha256Hex(demoApiKey),
                        "https://merchant.example/webhooks/relaypay"
                )));

        // 2. Seed 3 simulated India-focused INR providers if absent (fixed fees stored in paise: 100 paise = ₹1.00)
        if (providerRepo.count() == 0) {
            seedProvider("11111111-1111-1111-1111-111111111101", "NOVA_PAY", "NovaPay Gateway (Sim)",
                    "StripeSimAdapter", "Mumbai (ap-south-1) / India", 1, "0.0200", 300, "INR", 142.0, 0.978);
            seedProvider("11111111-1111-1111-1111-111111111102", "VELTRIX", "Veltrix Payments (Sim)",
                    "AdyenSimAdapter", "Hyderabad (ap-south-2) / India", 2, "0.0185", 250, "INR", 186.0, 0.954);
            seedProvider("11111111-1111-1111-1111-111111111103", "KINETIX", "Kinetix Pay (Sim)",
                    "RazorpaySimAdapter", "Bengaluru / India", 3, "0.0150", 200, "INR", 214.0, 0.941);
        }

        // 3. Seed active routing rule if absent
        if (ruleRepo.count() == 0) {
            RoutingRule rule = new RoutingRule();
            rule.setId(UUID.fromString("22222222-2222-2222-2222-222222222201"));
            rule.setName("Default Adaptive Multi-Factor Policy");
            rule.setStrategy(RoutingStrategy.ADAPTIVE);
            rule.setActive(true);
            rule.setUpdatedAt(Instant.now());
            ruleRepo.save(rule);
        }

        // 4. Seed realistic historical transactions, metrics & audit events so UI launches live
        if (txRepo.count() == 0) {
            seedHistoricalData(merchant.getId());
        }
    }

    private void seedProvider(String id, String code, String name, String adapter, String region,
                              int priority, String feePct, int fixedFee, String currencies, double latency, double sr) {
        PaymentProvider p = new PaymentProvider();
        p.setId(UUID.fromString(id));
        p.setCode(code);
        p.setDisplayName(name);
        p.setAdapterType(adapter);
        p.setRegion(region);
        p.setEnabled(true);
        p.setPriorityOrder(priority);
        p.setFeePercentage(new BigDecimal(feePct));
        p.setFixedFeeCents(fixedFee);
        p.setSupportedCurrencies(currencies);
        p.setCircuitState(CircuitState.CLOSED);
        p.setHealthStatus(HealthStatus.HEALTHY);
        p.setEwmaLatencyMs(latency);
        p.setRollingSuccessRate(sr);
        p.setTotalRequests(180 + priority * 25L);
        p.setTotalSuccesses((long) ((180 + priority * 25L) * sr));
        p.setTotalFailures((180 + priority * 25L) - p.getTotalSuccesses());
        p.setLastHealthCheckAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        providerRepo.save(p);
    }

    private void seedHistoricalData(UUID merchantId) {
        Random rng = new Random(42L);
        String[] providers = {"NOVA_PAY", "VELTRIX", "KINETIX"};
        // Fresh realistic INR ticket sizes in paise (₹499 to ₹49,999 — 100 paise = ₹1.00)
        long[] sampleRupees = {499, 799, 1299, 1499, 1999, 2499, 3499, 4999, 6450, 8999, 12999, 18500, 24999, 32000, 45000, 49999};
        String[] methods = {
                "UPI •• customer@okaxis", "UPI •• buyer@ybl", "RuPay •••• 6071",
                "VISA •••• 4242", "MASTERCARD •••• 5100", "NetBanking • HDFC", "NetBanking • ICICI"
        };
        String[] emails = {
                "arjun.m@finscale.example", "priya.n@kaveri.example", "rohan.s@deccanpay.example",
                "ananya.k@malabar.example", "vikram.r@indusworks.example", "kavya.p@narmada.example"
        };
        String[] descs = {
                "Annual Pro Subscription (GST incl.)", "Cloud Compute Credits", "Enterprise Seat Renewal",
                "API Usage Tier Upgrade", "POS Hardware Dev Kit", "Marketplace Order Settlement"
        };

        Instant now = Instant.now();
        for (int i = 0; i < 64; i++) {
            Instant ts = now.minus(Duration.ofMinutes((64 - i) * 14L + rng.nextInt(8)));
            String currency = "INR";
            long baseRupees = sampleRupees[rng.nextInt(sampleRupees.length)];
            long amountPaise = baseRupees * 100L + (rng.nextInt(4) == 0 ? 50 : 0);
            int roll = rng.nextInt(100);

            int pRoll = rng.nextInt(10);
            String primary = pRoll < 4 ? "NOVA_PAY" : (pRoll < 7 ? "VELTRIX" : "KINETIX");
            String fallback = primary.equals("NOVA_PAY") ? "VELTRIX" : primary.equals("VELTRIX") ? "KINETIX" : "NOVA_PAY";

            PaymentTransaction tx = new PaymentTransaction();
            tx.setId(UUID.randomUUID());
            tx.setMerchantId(merchantId);
            tx.setIdempotencyKey("seed_idem_" + String.format("%04d", i + 1));
            tx.setOrderReference("ORD-" + (41080 + i));
            tx.setAmountCents(amountPaise);
            tx.setCurrency(currency);
            tx.setPaymentMethod(methods[rng.nextInt(methods.length)]);
            tx.setCustomerEmailMasked(CryptoUtils.maskEmail(emails[rng.nextInt(emails.length)]));
            tx.setDescription(descs[rng.nextInt(descs.length)]);
            tx.setRoutingStrategy(RoutingStrategy.ADAPTIVE);
            tx.setCorrelationId("cor-" + UUID.randomUUID().toString().substring(0, 8));
            tx.setCreatedAt(ts);
            tx.setUpdatedAt(ts);

            if (roll < 74) {
                // Clean first-attempt success
                long lat = baseLatency(primary) + rng.nextInt(55);
                tx.setStatus(PaymentStatus.SUCCEEDED);
                tx.setSelectedProviderCode(primary);
                tx.setProviderReference(refFor(primary));
                tx.setAttemptCount(1);
                tx.setProcessingTimeMs(lat);
                tx.setFailoverUsed(false);
                txRepo.save(tx);
                saveAttempt(tx.getId(), 1, primary, AttemptStatus.SUCCEEDED, null, null, false, lat, 0,
                        0.89 + rng.nextDouble() * 0.08, "Adaptive primary winner", tx.getProviderReference(), ts);
            } else if (roll < 89) {
                // Failover succeeded after transient error!
                long lat1 = 1150 + rng.nextInt(320);
                long backoff = 160 + rng.nextInt(140);
                long lat2 = baseLatency(fallback) + rng.nextInt(45);
                boolean isRecovered = i % 3 == 0;
                tx.setStatus(isRecovered ? PaymentStatus.RECOVERED : PaymentStatus.SUCCEEDED);
                tx.setSelectedProviderCode(fallback);
                tx.setProviderReference(refFor(fallback));
                tx.setAttemptCount(2);
                tx.setFailoverUsed(true);
                tx.setProcessingTimeMs(lat1 + backoff + lat2);
                txRepo.save(tx);
                saveAttempt(tx.getId(), 1, primary, roll % 2 == 0 ? AttemptStatus.TIMEOUT : AttemptStatus.FAILED,
                        roll % 2 == 0 ? "GATEWAY_TIMEOUT" : "PROVIDER_502",
                        roll % 2 == 0 ? "Upstream acquirer read timeout (>1200ms)" : "HTTP 502 Bad Gateway from provider edge",
                        true, lat1, 0, 0.84, "Adaptive initial choice", null, ts);
                saveAttempt(tx.getId(), 2, fallback, AttemptStatus.SUCCEEDED, null, null, false, lat2, backoff,
                        0.91, "Automatic failover after transient error", tx.getProviderReference(), ts.plusMillis(lat1 + backoff));
            } else if (roll < 95) {
                // Business decline (non-retryable)
                long lat = baseLatency(primary) + rng.nextInt(30);
                tx.setStatus(PaymentStatus.FAILED);
                tx.setSelectedProviderCode(primary);
                tx.setAttemptCount(1);
                tx.setFailureCode("INSUFFICIENT_FUNDS");
                tx.setFailureMessage("Issuer declined: insufficient funds (non-retryable).");
                tx.setProcessingTimeMs(lat);
                txRepo.save(tx);
                saveAttempt(tx.getId(), 1, primary, AttemptStatus.FAILED, "INSUFFICIENT_FUNDS",
                        "Issuer declined: insufficient funds (non-retryable).", false, lat, 0,
                        0.90, "Adaptive primary winner", null, ts);
            } else {
                // Queued in recovery queue!
                long lat1 = 1280 + rng.nextInt(250);
                tx.setStatus(PaymentStatus.RECOVERING);
                tx.setSelectedProviderCode(fallback);
                tx.setAttemptCount(2);
                tx.setFailureCode("PROVIDER_UNAVAILABLE");
                tx.setFailureMessage("Transient outage across primary and secondary providers; queued for recovery.");
                tx.setProcessingTimeMs(lat1 + 310);
                txRepo.save(tx);
                saveAttempt(tx.getId(), 1, primary, AttemptStatus.TIMEOUT, "GATEWAY_TIMEOUT",
                        "Primary provider timed out", true, lat1, 0, 0.85, "Adaptive primary winner", null, ts);
                saveAttempt(tx.getId(), 2, fallback, AttemptStatus.FAILED, "PROVIDER_UNAVAILABLE",
                        "Secondary returned HTTP 503", true, 310, 220, 0.78, "Failover attempt", null, ts.plusMillis(lat1 + 220));

                RecoveryJob job = new RecoveryJob();
                job.setId(UUID.randomUUID());
                job.setTransactionId(tx.getId());
                job.setStatus(i % 2 == 0 ? RecoveryStatus.PENDING : RecoveryStatus.DEAD_LETTER);
                job.setRetryCount(i % 2 == 0 ? 1 : 3);
                job.setMaxRetries(3);
                job.setLastProviderCode(fallback);
                job.setLastErrorCode("PROVIDER_UNAVAILABLE");
                job.setNextRetryAt(now.plus(Duration.ofSeconds(i % 2 == 0 ? 180 : -60)));
                job.setResolutionNote(i % 2 == 0 ? "Scheduled exponential backoff retry" : "Exhausted max retries — operator review");
                job.setCreatedAt(ts);
                job.setUpdatedAt(ts);
                recoveryRepo.save(job);
            }
        }

        // Seed time-series health metrics (last 12 intervals per provider)
        for (String code : providers) {
            double baseLat = baseLatency(code);
            double baseSr = code.equals("NOVA_PAY") ? 0.978 : code.equals("VELTRIX") ? 0.954 : 0.941;
            for (int m = 11; m >= 0; m--) {
                ProviderHealthMetric metric = new ProviderHealthMetric();
                metric.setId(UUID.randomUUID());
                metric.setProviderCode(code);
                metric.setHealthStatus(HealthStatus.HEALTHY);
                metric.setCircuitState(CircuitState.CLOSED);
                metric.setSuccessRate(Math.min(0.999, Math.max(0.86, baseSr + (rng.nextDouble() - 0.5) * 0.04)));
                double avg = Math.round((baseLat + (rng.nextDouble() - 0.45) * 45) * 100.0) / 100.0;
                metric.setAvgLatencyMs(avg);
                metric.setP95LatencyMs(Math.round(avg * (1.35 + rng.nextDouble() * 0.25) * 100.0) / 100.0);
                metric.setSampleCount(12 + rng.nextInt(18));
                metric.setErrorCount(rng.nextInt(2));
                metric.setRecordedAt(now.minus(Duration.ofMinutes(m * 10L)));
                metricRepo.save(metric);
            }
        }

        // Seed initial audit logs
        auditRepo.save(new AuditLog(UUID.randomUUID(), "SYSTEM", "RELAYPAY", "PLATFORM_BOOT", "SYSTEM",
                "RelayPay India (INR / en-IN) adaptive orchestrator initialized with 3 simulated providers (NOVA_PAY, VELTRIX, KINETIX).", "boot-001"));
        auditRepo.save(new AuditLog(UUID.randomUUID(), "PROVIDER", "VELTRIX", "CIRCUIT_CLOSED", "HEALTH_MONITOR",
                "Half-open recovery probes passed (2/2); traffic restored to adaptive pool.", "mon-014"));
        auditRepo.save(new AuditLog(UUID.randomUUID(), "ROUTING_RULE", "default", "ROUTING_UPDATED", "OPERATOR",
                "Activated ADAPTIVE policy (SR=0.45, LAT=0.25, H=0.15, COST=0.10, AFF=0.05).", "ops-009"));
    }

    private void saveAttempt(UUID txId, int num, String provider, AttemptStatus status, String errCode, String errMsg,
                             boolean retryable, long lat, long backoff, double score, String reason, String ref, Instant at) {
        PaymentAttempt a = new PaymentAttempt();
        a.setId(UUID.randomUUID());
        a.setTransactionId(txId);
        a.setAttemptNumber(num);
        a.setProviderCode(provider);
        a.setStatus(status);
        a.setErrorCode(errCode);
        a.setErrorMessage(errMsg);
        a.setRetryable(retryable);
        a.setLatencyMs(lat);
        a.setBackoffDelayMs(backoff);
        a.setRoutingScore(Math.round(score * 1000.0) / 1000.0);
        a.setRoutingReason(reason);
        a.setProviderReference(ref);
        a.setAttemptedAt(at);
        attemptRepo.save(a);
    }

    private long baseLatency(String code) {
        return switch (code) {
            case "NOVA_PAY" -> 125;
            case "VELTRIX" -> 165;
            default -> 195;
        };
    }

    private String refFor(String code) {
        String pfx = switch (code) {
            case "NOVA_PAY" -> "nvp_";
            case "VELTRIX" -> "vlx_";
            default -> "knx_";
        };
        return pfx + UUID.randomUUID().toString().replace("-", "").substring(0, 12).toUpperCase();
    }
}
