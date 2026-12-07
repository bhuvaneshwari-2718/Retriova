package com.retriova.lab;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@ConditionalOnProperty(name = "retriova.hosted-gateway", havingValue = "true")
class HostedGatewayFilter extends OncePerRequestFilter {
    private final byte[] secret;

    HostedGatewayFilter(@Value("${RETRIOVA_GATEWAY_SECRET:}") String secret,
                        @Value("${retriova.public-demo:false}") boolean publicDemo) {
        if (!publicDemo || !secret.matches("[a-fA-F0-9]{64}")) {
            throw new IllegalArgumentException("A hosted gateway requires public demo mode and a 32-byte hex key");
        }
        this.secret = secret.getBytes(StandardCharsets.US_ASCII);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var header = request.getHeader("X-Retriova-Gateway");
        if (header == null || header.length() != secret.length || !MessageDigest.isEqual(secret, header.getBytes(StandardCharsets.US_ASCII))) {
            response.setStatus(403);
            response.setHeader("Cache-Control", "no-store");
            response.setContentType("application/problem+json");
            response.getWriter().write("{\"status\":403,\"detail\":\"Use the public Retriova website.\"}");
            return;
        }
        chain.doFilter(request, response);
    }
}
