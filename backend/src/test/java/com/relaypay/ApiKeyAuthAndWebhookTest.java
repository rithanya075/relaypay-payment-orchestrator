package com.relaypay;

import com.relaypay.domain.Merchant;
import com.relaypay.domain.PaymentTransaction;
import com.relaypay.domain.enums.PaymentStatus;
import com.relaypay.repository.MerchantRepository;
import com.relaypay.security.ApiKeyAuthFilter;
import com.relaypay.security.CryptoUtils;
import com.relaypay.service.WebhookEventService;
import com.relaypay.service.WebhookEventService.WebhookEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ApiKeyAuthAndWebhookTest {
    @Test
    void apiKeyFilterRejectsMissingAndInvalidKeysAndAllowsValidAndHealth() throws Exception {
        String rawKey = "rp_test_secret_key_2026";
        Merchant merchant = new Merchant(
                UUID.randomUUID(), "Test Merchant", "test@example.com",
                CryptoUtils.sha256Hex(rawKey), "https://example.com/hook"
        );
        MerchantRepository repo = mock(MerchantRepository.class);
        when(repo.findFirstByStatusOrderByCreatedAtAsc("ACTIVE")).thenReturn(Optional.of(merchant));

        ApiKeyAuthFilter filter = new ApiKeyAuthFilter(repo, true);

        // Public health check passes without key
        MockHttpServletRequest healthReq = new MockHttpServletRequest("GET", "/api/v1/health");
        MockHttpServletResponse healthRes = new MockHttpServletResponse();
        MockFilterChain healthChain = new MockFilterChain();
        filter.doFilter(healthReq, healthRes, healthChain);
        assertThat(healthRes.getStatus()).isEqualTo(200);
        assertThat(healthChain.getRequest()).isNotNull();

        // Missing API key -> 401
        MockHttpServletRequest missingReq = new MockHttpServletRequest("POST", "/api/v1/payments");
        MockHttpServletResponse missingRes = new MockHttpServletResponse();
        filter.doFilter(missingReq, missingRes, new MockFilterChain());
        assertThat(missingRes.getStatus()).isEqualTo(401);
        assertThat(missingRes.getContentAsString()).contains("UNAUTHORIZED");

        // Wrong API key -> 401
        MockHttpServletRequest badReq = new MockHttpServletRequest("POST", "/api/v1/payments");
        badReq.addHeader(ApiKeyAuthFilter.API_KEY_HEADER, "rp_wrong_key");
        MockHttpServletResponse badRes = new MockHttpServletResponse();
        filter.doFilter(badReq, badRes, new MockFilterChain());
        assertThat(badRes.getStatus()).isEqualTo(401);

        // Valid API key -> allowed
        MockHttpServletRequest okReq = new MockHttpServletRequest("POST", "/api/v1/payments");
        okReq.addHeader(ApiKeyAuthFilter.API_KEY_HEADER, rawKey);
        MockHttpServletResponse okRes = new MockHttpServletResponse();
        MockFilterChain okChain = new MockFilterChain();
        filter.doFilter(okReq, okRes, okChain);
        assertThat(okRes.getStatus()).isEqualTo(200);
        assertThat(okChain.getRequest()).isNotNull();
    }

    @Test
    void webhookEventSignsPayloadWithHmacSha256AndDetectsTampering() {
        WebhookEventService service = new WebhookEventService(new ObjectMapper(), "whsec_unit_test_secret");
        PaymentTransaction tx = new PaymentTransaction();
        tx.setId(UUID.randomUUID());
        tx.setOrderReference("ORD-INR-9001");
        tx.setAmountCents(199900L);
        tx.setCurrency("INR");
        tx.setStatus(PaymentStatus.SUCCEEDED);
        tx.setSelectedProviderCode("KINETIX");
        tx.setFailoverUsed(true);

        WebhookEvent event = service.emit(tx, "payment.succeeded");

        assertThat(event.signatureHeader()).startsWith("t=").contains(",v1=");
        assertThat(event.currency()).isEqualTo("INR");
        assertThat(service.verifySignature(event.payloadJson(), event.signatureHeader())).isTrue();
        assertThat(service.verifySignature(event.payloadJson().replace("199900", "999900"), event.signatureHeader())).isFalse();
        assertThat(service.listRecent(10)).hasSize(1);
    }
}
