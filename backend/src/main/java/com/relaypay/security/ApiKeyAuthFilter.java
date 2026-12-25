package com.relaypay.security;

import com.relaypay.domain.Merchant;
import com.relaypay.repository.MerchantRepository;
import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;

/**
 * Optional API key authentication filter for /api/** endpoints.
 * Disabled by default in local demo mode (relaypay.security.enforce-api-key=false);
 * when enabled, verifies X-API-Key via SHA-256 + constant-time comparison against the stored merchant hash.
 */
@Component
@Order(2)
public class ApiKeyAuthFilter implements Filter {
    public static final String API_KEY_HEADER = "X-API-Key";

    private final MerchantRepository merchantRepo;
    private final boolean enforceApiKey;

    public ApiKeyAuthFilter(
            MerchantRepository merchantRepo,
            @Value("${relaypay.security.enforce-api-key:false}") boolean enforceApiKey) {
        this.merchantRepo = merchantRepo;
        this.enforceApiKey = enforceApiKey;
    }

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        if (!enforceApiKey) {
            chain.doFilter(req, res);
            return;
        }

        HttpServletRequest httpReq = (HttpServletRequest) req;
        HttpServletResponse httpRes = (HttpServletResponse) res;
        String path = httpReq.getRequestURI();

        if ("OPTIONS".equalsIgnoreCase(httpReq.getMethod())
                || !path.startsWith("/api/")
                || path.equals("/api/v1/health")) {
            chain.doFilter(req, res);
            return;
        }

        String presentedKey = httpReq.getHeader(API_KEY_HEADER);
        if (presentedKey == null || presentedKey.isBlank()) {
            writeUnauthorized(httpReq, httpRes, "Missing X-API-Key header.");
            return;
        }

        String presentedHash = CryptoUtils.sha256Hex(presentedKey.trim());
        Merchant active = merchantRepo.findFirstByStatusOrderByCreatedAtAsc("ACTIVE").orElse(null);
        if (active == null || !CryptoUtils.constantTimeEquals(active.getApiKeyHash(), presentedHash)) {
            writeUnauthorized(httpReq, httpRes, "Invalid API key.");
            return;
        }

        chain.doFilter(req, res);
    }

    private void writeUnauthorized(HttpServletRequest req, HttpServletResponse res, String message) throws IOException {
        Object cid = req.getAttribute(CorrelationIdFilter.HEADER);
        res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        String body = String.format(
                "{\"timestamp\":\"%s\",\"status\":401,\"error\":\"UNAUTHORIZED\",\"message\":\"%s\",\"correlationId\":\"%s\",\"path\":\"%s\"}",
                Instant.now(), message, cid == null ? "" : cid, req.getRequestURI()
        );
        res.getWriter().write(body);
    }
}
