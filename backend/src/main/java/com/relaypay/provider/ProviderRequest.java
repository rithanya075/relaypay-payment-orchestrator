package com.relaypay.provider;

import java.util.UUID;

public record ProviderRequest(
        UUID transactionId,
        String orderReference,
        long amountCents,
        String currency,
        String paymentMethod,
        String idempotencyKey,
        String customerEmailMasked,
        boolean simulateDecline
) {}
