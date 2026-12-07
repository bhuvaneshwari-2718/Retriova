package com.retriova.lab;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.Semaphore;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
@ConditionalOnProperty(name = "retriova.public-demo", havingValue = "true")
class PublicDemoFilter extends OncePerRequestFilter {
    private static final String WORKSPACE = "X-Lab-Workspace";
    private static final String COOKIE = "__Host-retriova";
    private static final String UUID_PATTERN = "[a-f0-9]{8}(-[a-f0-9]{4}){3}-[a-f0-9]{12}";
    private final PublicDemoSessions sessions;
    private final SecretKeySpec secret;
    private final Semaphore concurrent = new Semaphore(16);
    private final Bucket requests = new Bucket(100, 20);
    private final Bucket enrollments = new Bucket(12, 0.5);
    private final Bucket writes = new Bucket(24, 2);

    PublicDemoFilter(PublicDemoSessions sessions, @Value("${RETRIOVA_SESSION_SECRET:}") String encoded) {
        this.sessions = sessions;
        byte[] key = Base64.getDecoder().decode(encoded);
        if (key.length < 32) throw new IllegalArgumentException("Public demo requires a base64 session secret of at least 32 random bytes");
        secret = new SecretKeySpec(key, "HmacSHA256");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        response.setHeader("Cache-Control", "no-store");
        if (!requests.take() || !concurrent.tryAcquire()) {
            reject(response, 429, "The demo is busy. Try again shortly.");
            return;
        }
        String held = null;
        try {
            boolean write = !Set.of("GET", "HEAD").contains(request.getMethod());
            if (write && (request.getHeader(WORKSPACE) == null || "cross-site".equals(request.getHeader("Sec-Fetch-Site")))) {
                reject(response, 403, "Open the demo in its own browser tab to make changes.");
                return;
            }
            if (request.getContentLengthLong() > 16_384) {
                reject(response, 413, "Request body exceeds the public demo limit.");
                return;
            }
            var id = cookieWorkspace(request);
            if (id != null && sessions.enter(id)) held = id;
            else id = null;
            if (id == null && !"/api/session".equals(request.getRequestURI())) {
                reject(response, 428, "Reload the demo to open a visitor session before making changes.");
                return;
            }
            if (id == null) {
                if (!enrollments.take() || !sessions.useGlobalBudget("enrollment", 30) || (id = sessions.create()) == null) {
                    reject(response, 429, "The demo is at visitor capacity. Try again later.");
                    return;
                }
                if (!sessions.enter(id)) {
                    reject(response, 503, "Demo storage is temporarily unavailable.");
                    return;
                }
                held = id;
                var cookie = ResponseCookie.from(COOKIE, id + "." + signature(id))
                        .path("/").secure(true).httpOnly(true).sameSite("Strict")
                        .maxAge(PublicDemoSessions.LIFETIME).build();
                response.addHeader("Set-Cookie", cookie.toString());
            }
            if (write && (!writes.take() || !sessions.useGlobalBudget("mutation", 120) || !sessions.useMutation(id))) {
                reject(response, 429, "The demo write limit has been reached.");
                return;
            }
            chain.doFilter(new WorkspaceRequest(request, id), response);
        } catch (org.springframework.dao.DataAccessException failure) {
            if (response.isCommitted()) throw failure;
            reject(response, 503, "Demo storage is temporarily unavailable.");
        } finally {
            if (held != null) sessions.leave(held);
            concurrent.release();
        }
    }

    private String cookieWorkspace(HttpServletRequest request) {
        var cookies = request.getCookies();
        if (cookies == null) return null;
        for (var cookie : cookies) {
            if (!COOKIE.equals(cookie.getName())) continue;
            String[] pieces = cookie.getValue().split("\\.", -1);
            if (pieces.length == 2 && pieces[0].matches(UUID_PATTERN) && pieces[1].length() == 43
                    && MessageDigest.isEqual(signature(pieces[0]).getBytes(StandardCharsets.US_ASCII),
                            pieces[1].getBytes(StandardCharsets.US_ASCII))) {
                return pieces[0];
            }
        }
        return null;
    }

    private String signature(String id) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(secret);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal(id.getBytes(StandardCharsets.US_ASCII)));
        } catch (java.security.GeneralSecurityException failure) {
            throw new IllegalStateException("Session signing is unavailable", failure);
        }
    }

    private void reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        if (status == 429) response.setHeader("Retry-After", "5");
        response.setContentType("application/problem+json");
        response.getWriter().write("{\"status\":" + status + ",\"detail\":\"" + message + "\"}");
    }

    private static final class WorkspaceRequest extends HttpServletRequestWrapper {
        private final String workspace;

        WorkspaceRequest(HttpServletRequest request, String workspace) {
            super(request);
            this.workspace = workspace;
        }

        @Override public String getHeader(String name) {
            return WORKSPACE.equalsIgnoreCase(name) ? workspace : super.getHeader(name);
        }

        @Override public Enumeration<String> getHeaders(String name) {
            return WORKSPACE.equalsIgnoreCase(name) ? Collections.enumeration(List.of(workspace)) : super.getHeaders(name);
        }

        @Override public Enumeration<String> getHeaderNames() {
            var names = Collections.list(super.getHeaderNames());
            names.removeIf(WORKSPACE::equalsIgnoreCase);
            names.add(WORKSPACE);
            return Collections.enumeration(names);
        }
    }

    private static final class Bucket {
        private final double capacity;
        private final double perSecond;
        private double tokens;
        private long updated = System.nanoTime();

        Bucket(double capacity, double perSecond) {
            this.capacity = capacity;
            this.perSecond = perSecond;
            tokens = capacity;
        }

        synchronized boolean take() {
            long now = System.nanoTime();
            tokens = Math.min(capacity, tokens + (now - updated) * perSecond / 1_000_000_000d);
            updated = now;
            if (tokens < 1) return false;
            tokens--;
            return true;
        }
    }
}
