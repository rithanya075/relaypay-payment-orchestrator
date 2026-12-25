package com.relaypay.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.relaypay.domain.PaymentTransaction;
import com.relaypay.security.CryptoUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedDeque;

/**
 * Simulates outbound merchant webhook events with HMAC-SHA256 signing
 * (header format: {@code t=<unixEpochSec>,v1=<hexDigest>}).
 * Retains the most recent 100 signed events in memory for demo inspection & verification.
 */
@Service
public class WebhookEventService {
    private static final int MAX_RETAINED_EVENTS = 100;

    public record WebhookEvent(
            UUID id,
            String eventType,
            UUID transactionId,
            String orderReference,
            long amountCents,
            String currency,
            String status,
            String providerCode,
            String signatureHeader,
            String payloadJson,
            boolean deliverySimulated,
            Instant createdAt
    ) {}

    private final ObjectMapper objectMapper;
    private final String webhookSecret;
    private final Deque<WebhookEvent> recentEvents = new ConcurrentLinkedDeque<>();

    public WebhookEventService(
            ObjectMapper objectMapper,
            @Value("${relaypay.security.webhook-secret:whsec_simulated_relaypay_demo_secret}") String webhookSecret) {
        this.objectMapper = objectMapper;
        this.webhookSecret = webhookSecret;
    }

    public WebhookEvent emit(PaymentTransaction tx, String eventType) {
        Instant now = Instant.now();
        long epochSec = now.getEpochSecond();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("eventId", UUID.randomUUID().toString());
        payload.put("type", eventType);
        payload.put("transactionId", tx.getId().toString());
        payload.put("orderReference", tx.getOrderReference());
        payload.put("amountCents", tx.getAmountCents());
        payload.put("currency", tx.getCurrency());
        payload.put("status", tx.getStatus().name());
        payload.put("providerCode", tx.getSelectedProviderCode());
        payload.put("failoverUsed", tx.isFailoverUsed());
        payload.put("createdAt", now.toString());

        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (Exception e) {
            payloadJson = "{}";
        }

        String signedPayload = epochSec + "." + payloadJson;
        String digest = CryptoUtils.hmacSha256Hex(signedPayload, webhookSecret);
        String signatureHeader = "t=" + epochSec + ",v1=" + digest;

        WebhookEvent event = new WebhookEvent(
                UUID.randomUUID(),
                eventType,
                tx.getId(),
                tx.getOrderReference(),
                tx.getAmountCents(),
                tx.getCurrency(),
                tx.getStatus().name(),
                tx.getSelectedProviderCode(),
                signatureHeader,
                payloadJson,
                true,
                now
        );

        recentEvents.addFirst(event);
        while (recentEvents.size() > MAX_RETAINED_EVENTS) {
            recentEvents.pollLast();
        }
        return event;
    }

    /**
     * Constant-time verification helper matching the {@code X-RelayPay-Signature} header format.
     */
    public boolean verifySignature(String payloadJson, String signatureHeader) {
        if (payloadJson == null || signatureHeader == null) return false;
        String timestamp = null;
        String signature = null;
        for (String part : signatureHeader.split(",")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("t=")) timestamp = trimmed.substring(2);
            if (trimmed.startsWith("v1=")) signature = trimmed.substring(3);
        }
        if (timestamp == null || signature == null) return false;
        String expected = CryptoUtils.hmacSha256Hex(timestamp + "." + payloadJson, webhookSecret);
        return CryptoUtils.constantTimeEquals(expected, signature);
    }

    public List<WebhookEvent> listRecent(int limit) {
        int clamped = Math.max(1, Math.min(limit, MAX_RETAINED_EVENTS));
        List<WebhookEvent> out = new ArrayList<>(clamped);
        for (WebhookEvent e : recentEvents) {
            if (out.size() >= clamped) break;
            out.add(e);
        }
        return out;
    }
}
