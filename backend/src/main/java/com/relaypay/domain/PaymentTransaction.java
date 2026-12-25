package com.relaypay.domain;

import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.domain.enums.RoutingStrategy;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "payment_transactions",
       uniqueConstraints = @UniqueConstraint(name = "uq_tx_merchant_idempotency",
                                             columnNames = {"merchant_id", "idempotency_key"}))
public class PaymentTransaction {
    @Id
    private UUID id;

    @Column(name = "merchant_id", nullable = false)
    private UUID merchantId;

    @Column(name = "idempotency_key", nullable = false, length = 128)
    private String idempotencyKey;

    @Column(name = "order_reference", nullable = false, length = 80)
    private String orderReference;

    // Minor currency unit amount (paise for INR, 100 paise = ₹1.00; column kept as amount_cents for schema compatibility)
    @Column(name = "amount_cents", nullable = false)
    private long amountCents;

    @Column(nullable = false, length = 3)
    private String currency = "INR";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private PaymentStatus status;

    @Column(name = "payment_method", nullable = false, length = 60)
    private String paymentMethod;

    @Column(name = "customer_email_masked", nullable = false, length = 160)
    private String customerEmailMasked;

    @Column(length = 240)
    private String description;

    @Column(name = "selected_provider_code", length = 40)
    private String selectedProviderCode;

    @Column(name = "preferred_provider_code", length = 40)
    private String preferredProviderCode;

    @Column(name = "provider_reference", length = 120)
    private String providerReference;

    @Enumerated(EnumType.STRING)
    @Column(name = "routing_strategy", nullable = false, length = 32)
    private RoutingStrategy routingStrategy = RoutingStrategy.ADAPTIVE;

    @Column(name = "failover_used", nullable = false)
    private boolean failoverUsed = false;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "processing_time_ms", nullable = false)
    private long processingTimeMs = 0;

    @Column(name = "failure_code", length = 60)
    private String failureCode;

    @Column(name = "failure_message", columnDefinition = "TEXT")
    private String failureMessage;

    @Column(name = "correlation_id", length = 64)
    private String correlationId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public PaymentTransaction() {}

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getMerchantId() { return merchantId; }
    public void setMerchantId(UUID merchantId) { this.merchantId = merchantId; }
    public String getIdempotencyKey() { return idempotencyKey; }
    public void setIdempotencyKey(String idempotencyKey) { this.idempotencyKey = idempotencyKey; }
    public String getOrderReference() { return orderReference; }
    public void setOrderReference(String orderReference) { this.orderReference = orderReference; }
    public long getAmountCents() { return amountCents; }
    public void setAmountCents(long amountCents) { this.amountCents = amountCents; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public PaymentStatus getStatus() { return status; }
    public void setStatus(PaymentStatus status) { this.status = status; }
    public String getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(String paymentMethod) { this.paymentMethod = paymentMethod; }
    public String getCustomerEmailMasked() { return customerEmailMasked; }
    public void setCustomerEmailMasked(String customerEmailMasked) { this.customerEmailMasked = customerEmailMasked; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getSelectedProviderCode() { return selectedProviderCode; }
    public void setSelectedProviderCode(String selectedProviderCode) { this.selectedProviderCode = selectedProviderCode; }
    public String getPreferredProviderCode() { return preferredProviderCode; }
    public void setPreferredProviderCode(String preferredProviderCode) { this.preferredProviderCode = preferredProviderCode; }
    public String getProviderReference() { return providerReference; }
    public void setProviderReference(String providerReference) { this.providerReference = providerReference; }
    public RoutingStrategy getRoutingStrategy() { return routingStrategy; }
    public void setRoutingStrategy(RoutingStrategy routingStrategy) { this.routingStrategy = routingStrategy; }
    public boolean isFailoverUsed() { return failoverUsed; }
    public void setFailoverUsed(boolean failoverUsed) { this.failoverUsed = failoverUsed; }
    public int getAttemptCount() { return attemptCount; }
    public void setAttemptCount(int attemptCount) { this.attemptCount = attemptCount; }
    public long getProcessingTimeMs() { return processingTimeMs; }
    public void setProcessingTimeMs(long processingTimeMs) { this.processingTimeMs = processingTimeMs; }
    public String getFailureCode() { return failureCode; }
    public void setFailureCode(String failureCode) { this.failureCode = failureCode; }
    public String getFailureMessage() { return failureMessage; }
    public void setFailureMessage(String failureMessage) { this.failureMessage = failureMessage; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Instant updatedAt) { this.updatedAt = updatedAt; }
}
