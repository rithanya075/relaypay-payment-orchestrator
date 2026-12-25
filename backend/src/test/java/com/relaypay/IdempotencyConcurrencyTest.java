package com.relaypay;

import com.relaypay.domain.PaymentTransaction;
import com.relaypay.repository.PaymentTransactionRepository;
import com.relaypay.service.PaymentOrchestrationService;
import com.relaypay.service.PaymentOrchestrationService.ExecutionOutcome;
import com.relaypay.service.PaymentOrchestrationService.RequestInProgressException;
import com.relaypay.web.dto.PaymentDtos.CreatePaymentRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.*;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
class IdempotencyConcurrencyTest {
    @Autowired PaymentOrchestrationService orchestrationService;
    @Autowired PaymentTransactionRepository txRepo;

    @Test
    void concurrentDuplicateRequestsWithSameIdempotencyKeyCreateExactlyOneTransaction() throws Exception {
        int threads = 8;
        String sharedKey = "race-idem-" + UUID.randomUUID();
        CreatePaymentRequest req = new CreatePaymentRequest(
                249900L, "INR", "UPI •• race@okaxis",
                "RACE-ORDER-001", sharedKey, "buyer@example.com",
                "Concurrent idempotency race test", null, null, false
        );

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final int idx = i;
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                try {
                    ExecutionOutcome outcome = orchestrationService.initiatePayment(req, sharedKey, "race-" + idx);
                    return outcome.response().id().toString();
                } catch (RequestInProgressException inProgress) {
                    return "IN_PROGRESS";
                }
            }));
        }

        assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
        start.countDown();

        Set<String> transactionIds = new HashSet<>();
        int inProgressCount = 0;
        for (Future<String> f : futures) {
            String result = f.get(15, TimeUnit.SECONDS);
            if ("IN_PROGRESS".equals(result)) {
                inProgressCount++;
            } else {
                transactionIds.add(result);
            }
        }
        pool.shutdownNow();

        // Exactly ONE transaction must be created across all concurrent callers
        assertThat(transactionIds).hasSize(1);
        assertThat(transactionIds.size() + inProgressCount).isGreaterThanOrEqualTo(1);

        UUID merchantId = orchestrationService.resolveDefaultMerchant().getId();
        List<PaymentTransaction> matches = txRepo.findAll().stream()
                .filter(t -> t.getMerchantId().equals(merchantId) && sharedKey.equals(t.getIdempotencyKey()))
                .toList();
        assertThat(matches).hasSize(1);
        assertThat(matches.get(0).getCurrency()).isEqualTo("INR");
        assertThat(matches.get(0).getAmountCents()).isEqualTo(249900L);
    }
}
