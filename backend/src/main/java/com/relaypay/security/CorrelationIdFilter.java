package com.relaypay.security;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.UUID;

@Component
@Order(1)
public class CorrelationIdFilter implements Filter {
    public static final String HEADER = "X-Correlation-Id";

    @Override
    public void doFilter(ServletRequest req, ServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpReq = (HttpServletRequest) req;
        HttpServletResponse httpRes = (HttpServletResponse) res;

        String cid = httpReq.getHeader(HEADER);
        if (cid == null || cid.isBlank()) {
            cid = "cor-" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        }
        httpReq.setAttribute(HEADER, cid);
        httpRes.setHeader(HEADER, cid);
        httpRes.setHeader("X-Content-Type-Options", "nosniff");
        httpRes.setHeader("X-Frame-Options", "DENY");
        chain.doFilter(req, res);
    }
}
