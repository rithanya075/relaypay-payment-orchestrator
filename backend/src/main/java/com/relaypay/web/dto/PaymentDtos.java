package com.relaypay.web.dto;

import com.relaypay.domain.enums.AttemptStatus;
import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.domain.enums.RoutingStrategy;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class PaymentDtos {
    private PaymentDtos() {}

    public record CreatePaymentRequest(
            @Positive(message = "amountCents (paise) must be positive")
            @Max(value = 500_000_000L, message = "amountCents (paise) exceeds simulated limit (₹50,00,000)")
            long amountCents,

            @Pattern(regexp = "^[A-Za-z]{3}$", message = "currency must be a 3-letter ISO 4217 code (default: INR)")
            String currency,

            @NotBlank @Size(max = 60)
            String paymentMethod,

            @Size(max = 80)
            String orderReference,

            @Size(max = 128)
            String idempotencyKey,

            @Email @Size(max = 160)
            String customerEmail,

            @Size(max = 240)
            String description,

            String preferredProviderCode,
            RoutingStrategy routingStrategy,
            Boolean simulateDecline
    ) {}

    public record PaymentAttemptDto(
            UUID id,
            int attemptNumber,
            String providerCode,
            AttemptStatus status,
            String errorCode,
            String errorMessage,
            boolean retryable,
            long latencyMs,
            long backoffDelayMs,
            double routingScore,
            String routingReason,
            String providerReference,
            Instant attemptedAt
    ) {}

    public record PaymentResponse(
            UUID id,
            String orderReference,
            String idempotencyKey,
            long amountCents,
            String currency,
            PaymentStatus status,
            String paymentMethod,
            String customerEmailMasked,
            String description,
            String selectedProviderCode,
            String preferredProviderCode,
            String providerReference,
            RoutingStrategy routingStrategy,
            boolean failoverUsed,
            int attemptCount,
            long processingTimeMs,
            String failureCode,
            String failureMessage,
            String correlationId,
            Instant createdAt,
            Instant updatedAt,
            List<PaymentAttemptDto> attempts
    ) {}

    public record PagedResponse<T>(
            List<T> items,
            int page,
            int size,
            long totalElements,
            int totalPages
    ) {}

    public record RecoverRequest(String preferredProvider) {}
}
