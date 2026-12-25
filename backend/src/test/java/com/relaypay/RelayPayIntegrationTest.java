package com.relaypay;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.relaypay.provider.ProviderAdapterRegistry;
import com.relaypay.provider.ProviderChaosConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
class RelayPayIntegrationTest {
    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired ProviderAdapterRegistry adapterRegistry;

    @Test
    void idempotencyReplaysExactResultAndRejectsMismatchedPayload() throws Exception {
        String key = "test-idem-" + UUID.randomUUID();
        String payload = """
            {"amountCents": 125000, "currency": "INR", "paymentMethod": "UPI •• customer@okaxis", "customerEmail": "buyer@example.com"}
            """;

        MvcResult first = mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(header().string("X-Idempotent-Replay", "false"))
                .andExpect(jsonPath("$.currency").value("INR"))
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(first.getResponse().getContentAsString());

        MvcResult replay = mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isOk())
                .andExpect(header().string("X-Idempotent-Replay", "true"))
                .andReturn();

        JsonNode replayJson = objectMapper.readTree(replay.getResponse().getContentAsString());
        assertThat(replayJson.get("id").asText()).isEqualTo(firstJson.get("id").asText());
        assertThat(replayJson.get("currency").asText()).isEqualTo("INR");

        // Mismatched amount with same Idempotency-Key must return 409 Conflict
        String differentPayload = """
            {"amountCents": 999000, "currency": "INR", "paymentMethod": "UPI •• customer@okaxis", "customerEmail": "buyer@example.com"}
            """;
        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(differentPayload))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("IDEMPOTENCY_CONFLICT"));
    }

    @Test
    void automaticFailoverWorksWhenPreferredProviderHasOutage() throws Exception {
        ProviderChaosConfig outage = new ProviderChaosConfig(true, 0.0, 0.0, 0, false);
        adapterRegistry.getAdapter("NOVA_PAY").orElseThrow().updateChaosConfig(outage);
        try {
            String key = "failover-" + UUID.randomUUID();
            String payload = """
                {"amountCents": 75000, "currency": "INR", "paymentMethod": "RuPay •••• 6071", "preferredProviderCode": "NOVA_PAY"}
                """;

            MvcResult res = mockMvc.perform(post("/api/v1/payments")
                            .header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currency").value("INR"))
                    .andExpect(jsonPath("$.amountCents").value(75000))
                    .andReturn();

            JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
            assertThat(json.get("failoverUsed").asBoolean()).isTrue();
            assertThat(json.get("selectedProviderCode").asText()).isNotEqualTo("NOVA_PAY");
            assertThat(json.get("attemptCount").asInt()).isGreaterThanOrEqualTo(2);
        } finally {
            adapterRegistry.getAdapter("NOVA_PAY").orElseThrow().updateChaosConfig(new ProviderChaosConfig());
        }
    }

    @Test
    void businessDeclineStopsImmediatelyWithoutFailover() throws Exception {
        String key = "decline-" + UUID.randomUUID();
        String payload = """
            {"amountCents": 49000, "currency": "INR", "paymentMethod": "VISA •••• 0002", "simulateDecline": true}
            """;

        mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payload))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureCode").value("INSUFFICIENT_FUNDS"))
                .andExpect(jsonPath("$.attemptCount").value(1))
                .andExpect(jsonPath("$.failoverUsed").value(false));
    }

    @Test
    void defaultsToInrWhenCurrencyOmittedAndRejectsInvalidCurrency() throws Exception {
        String key = "default-inr-" + UUID.randomUUID();
        String payloadWithoutCurrency = """
            {"amountCents": 149900, "paymentMethod": "UPI •• demo@okaxis", "customerEmail": "arjun@example.com"}
            """;

        MvcResult created = mockMvc.perform(post("/api/v1/payments")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(payloadWithoutCurrency))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.amountCents").value(149900))
                .andReturn();

        String txId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asText();
        mockMvc.perform(get("/api/v1/payments/" + txId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.amountCents").value(149900));

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountCents\": 10000, \"currency\": \"ZZZ\", \"paymentMethod\": \"UPI •• demo@okaxis\"}"))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountCents\": 10000, \"currency\": \"IN\", \"paymentMethod\": \"UPI •• demo@okaxis\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void recoveryPreservesOriginalInrCurrencyAndAmount() throws Exception {
        ProviderChaosConfig outage = new ProviderChaosConfig(true, 0.0, 0.0, 0, false);
        for (String code : new String[]{"NOVA_PAY", "VELTRIX", "KINETIX"}) {
            adapterRegistry.getAdapter(code).orElseThrow().updateChaosConfig(outage);
        }
        String txId;
        try {
            String key = "recover-inr-" + UUID.randomUUID();
            String payload = """
                {"amountCents": 249900, "currency": "INR", "paymentMethod": "NetBanking • HDFC"}
                """;
            MvcResult res = mockMvc.perform(post("/api/v1/payments")
                            .header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.status").value("RECOVERING"))
                    .andExpect(jsonPath("$.currency").value("INR"))
                    .andExpect(jsonPath("$.amountCents").value(249900))
                    .andReturn();
            txId = objectMapper.readTree(res.getResponse().getContentAsString()).get("id").asText();
        } finally {
            for (String code : new String[]{"NOVA_PAY", "VELTRIX", "KINETIX"}) {
                adapterRegistry.getAdapter(code).orElseThrow().updateChaosConfig(new ProviderChaosConfig());
            }
        }

        // Recover via healthy provider pool — currency & amount must stay INR 249900
        mockMvc.perform(post("/api/v1/payments/" + txId + "/recover"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.amountCents").value(249900))
                .andExpect(jsonPath("$.failoverUsed").value(true));
    }

    @Test
    void failoverPreservesOriginalNonInrValidIsoCurrency() throws Exception {
        ProviderChaosConfig outage = new ProviderChaosConfig(true, 0.0, 0.0, 0, false);
        adapterRegistry.getAdapter("NOVA_PAY").orElseThrow().updateChaosConfig(outage);
        try {
            String key = "preserve-sgd-" + UUID.randomUUID();
            String payload = """
                {"amountCents": 15000, "currency": "SGD", "paymentMethod": "VISA •••• 4242", "preferredProviderCode": "NOVA_PAY"}
                """;
            mockMvc.perform(post("/api/v1/payments")
                            .header("Idempotency-Key", key)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.currency").value("SGD"))
                    .andExpect(jsonPath("$.amountCents").value(15000))
                    .andExpect(jsonPath("$.failoverUsed").value(true));
        } finally {
            adapterRegistry.getAdapter("NOVA_PAY").orElseThrow().updateChaosConfig(new ProviderChaosConfig());
        }
    }

    @Test
    void healthProvidersAnalyticsAndRoutingSimulationUseInrDefaults() throws Exception {
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.defaultCurrency").value("INR"))
                .andExpect(jsonPath("$.locale").value("en-IN"));

        mockMvc.perform(get("/api/v1/providers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].supportedCurrencies").value("INR"))
                .andExpect(jsonPath("$[1].supportedCurrencies").value("INR"))
                .andExpect(jsonPath("$[2].supportedCurrencies").value("INR"));

        mockMvc.perform(get("/api/v1/analytics/overview"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalProviders").value(3));

        mockMvc.perform(post("/api/v1/routing/simulate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amountCents\": 199900}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].providerCode").exists());
    }
}
