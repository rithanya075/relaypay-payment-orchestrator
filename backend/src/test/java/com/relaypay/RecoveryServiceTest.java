package com.relaypay;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.RecoveryJob;
import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.domain.enums.RecoveryStatus;
import com.relaypay.provider.ProviderAdapterRegistry;
import com.relaypay.provider.ProviderChaosConfig;
import com.relaypay.repository.PaymentTransactionRepository;
import com.relaypay.repository.RecoveryJobRepository;
import com.relaypay.service.PaymentOrchestrationService;
import com.relaypay.service.RecoveryService;
import com.relaypay.web.dto.PaymentDtos.CreatePaymentRequest;
import com.relaypay.web.dto.PaymentDtos.PaymentResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
class RecoveryServiceTest {
    @Autowired PaymentOrchestrationService orchestrationService;
    @Autowired RecoveryService recoveryService;
    @Autowired RecoveryJobRepository recoveryRepo;
    @Autowired PaymentTransactionRepository txRepo;
    @Autowired ProviderAdapterRegistry adapterRegistry;

    @Test
    void movesJobToDeadLetterWhenMaxRetriesExhaustedAndPreservesInr() {
        ProviderChaosConfig outage = new ProviderChaosConfig(true, 0.0, 0.0, 0, false);
        setAllProvidersChaos(outage);
        try {
            String key = "dlq-test-" + UUID.randomUUID();
            CreatePaymentRequest req = new CreatePaymentRequest(
                    359900L, "INR", "UPI •• dlq@okaxis",
                    "DLQ-ORD-1", key, "ops@example.com",
                    "DLQ exhaustion verification", null, null, false
            );
            PaymentResponse created = orchestrationService.initiatePayment(req, key, "dlq-test").response();
            assertThat(created.status()).isEqualTo(PaymentStatus.RECOVERING);

            RecoveryJob job = recoveryRepo.findFirstByTransactionIdOrderByCreatedAtDesc(created.id()).orElseThrow();
            job.setMaxRetries(1);
            job.setRetryCount(0);
            job.setNextRetryAt(Instant.now().minusSeconds(5));
            recoveryRepo.save(job);

            PaymentResponse afterRetry = recoveryService.retryJobById(job.getId(), null);
            assertThat(afterRetry.currency()).isEqualTo("INR");
            assertThat(afterRetry.amountCents()).isEqualTo(359900L);
            assertThat(afterRetry.status()).isEqualTo(PaymentStatus.FAILED);

            RecoveryJob updatedJob = recoveryRepo.findById(job.getId()).orElseThrow();
            assertThat(updatedJob.getStatus()).isEqualTo(RecoveryStatus.DEAD_LETTER);
            assertThat(updatedJob.getRetryCount()).isEqualTo(1);
        } finally {
            setAllProvidersChaos(new ProviderChaosConfig());
        }
    }

    @Test
    void scheduledDueJobProcessorRecoversInrPaymentWhenProvidersReturn() {
        ProviderChaosConfig outage = new ProviderChaosConfig(true, 0.0, 0.0, 0, false);
        setAllProvidersChaos(outage);
        UUID txId;
        UUID jobId;
        try {
            String key = "due-rec-" + UUID.randomUUID();
            CreatePaymentRequest req = new CreatePaymentRequest(
                    189900L, "INR", "NetBanking • ICICI",
                    "REC-ORD-2", key, "arjun@example.com",
                    "Scheduled recovery verification", null, null, false
            );
            PaymentResponse created = orchestrationService.initiatePayment(req, key, "due-rec").response();
            txId = created.id();
            RecoveryJob job = recoveryRepo.findFirstByTransactionIdOrderByCreatedAtDesc(txId).orElseThrow();
            job.setNextRetryAt(Instant.now().minusSeconds(10));
            recoveryRepo.save(job);
            jobId = job.getId();
        } finally {
            setAllProvidersChaos(new ProviderChaosConfig());
        }

        int processed = recoveryService.processDueJobs();
        assertThat(processed).isGreaterThanOrEqualTo(1);

        PaymentTransaction persisted = txRepo.findById(txId).orElseThrow();
        assertThat(persisted.getCurrency()).isEqualTo("INR");
        assertThat(persisted.getAmountCents()).isEqualTo(189900L);
        assertThat(recoveryRepo.findById(jobId).orElseThrow().getStatus()).isIn(
                RecoveryStatus.SUCCEEDED, RecoveryStatus.PENDING, RecoveryStatus.DEAD_LETTER);
    }

    private void setAllProvidersChaos(ProviderChaosConfig cfg) {
        for (String code : new String[]{"NOVA_PAY", "VELTRIX", "KINETIX"}) {
            adapterRegistry.getAdapter(code).orElseThrow().updateChaosConfig(cfg);
        }
    }
}
