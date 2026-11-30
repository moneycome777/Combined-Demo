package com.wallet.goldpay.portal;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;

import javax.servlet.FilterChain;
import javax.servlet.ReadListener;
import javax.servlet.ServletException;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Captures request/response pairs for the portal's API inspector and prints one
 * readable block per direction to the console. Static assets, the H2 console
 * and the inspector's own endpoints are skipped.
 *
 * <p>The request body is buffered before the chain runs so the REQUEST block is
 * printed when the call arrives, not after it completes. Credentials are masked
 * by {@link TrafficLog#maskSecrets(String)}; auth codes and access tokens stay
 * readable on purpose (this is a test wallet).
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class ApiTrafficFilter extends OncePerRequestFilter {

    private final TrafficLog trafficLog;

    public ApiTrafficFilter(TrafficLog trafficLog) {
        this.trafficLog = trafficLog;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.equals("/")
                || path.endsWith(".html")
                || path.startsWith("/css/")
                || path.startsWith("/js/")
                || path.startsWith("/images/")
                || path.equals("/favicon.ico")
                || path.startsWith("/h2-console")
                // The portal's own polling and read views would otherwise fill
                // the inspector with self-generated noise.
                || path.startsWith("/api/portal")
                || path.equals("/api/authCode/recent")
                || path.equals("/api/authCode/tokens")
                || path.startsWith("/actuator");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        CachedBodyRequest requestWrapper = new CachedBodyRequest(request);
        ContentCachingResponseWrapper responseWrapper = new ContentCachingResponseWrapper(response);

        long id = trafficLog.nextId();
        String from = caller(request);
        String method = request.getMethod();
        String target = target(request);
        String requestBody = new String(requestWrapper.getBody(), StandardCharsets.UTF_8);

        block("REQUEST #" + id + "  " + method + " " + target + "  ← " + from
                + "  (" + TrafficLog.now() + ")");
        TrafficLog.consoleBody(requestBody);

        long start = System.currentTimeMillis();
        try {
            filterChain.doFilter(requestWrapper, responseWrapper);
        } finally {
            long duration = System.currentTimeMillis() - start;
            String responseBody = new String(responseWrapper.getContentAsByteArray(), StandardCharsets.UTF_8);
            String signature = request.getHeader("Signature");
            // Keep only the tail of the signature: enough to prove it was
            // sent, not enough to reuse.
            String signatureHint = signature == null ? null
                    : (signature.length() > 24 ? "…" + signature.substring(signature.length() - 16) : signature);

            trafficLog.record(id, method, request.getRequestURI(), request.getQueryString(),
                    responseWrapper.getStatus(), duration,
                    request.getHeader("Client-Id"), request.getHeader("Request-Time"), signatureHint,
                    requestBody, responseBody, from, "Backend");

            block("RESPONSE #" + id + "  " + method + " " + target + "  → " + from
                    + "  " + responseWrapper.getStatus() + "  (" + duration + " ms)");
            TrafficLog.consoleBody(responseBody);

            responseWrapper.copyBodyToResponse();
        }
    }

    private static void block(String title) {
        TrafficLog.consoleBlock(title);
    }

    private static String target(HttpServletRequest request) {
        String query = request.getQueryString();
        return request.getRequestURI() + (query == null ? "" : "?" + query);
    }

    /**
     * Labels the inbound caller so the inspector can show the direction of the
     * call. Alipay+ server notifications are signed with the A+ headers; the
     * iOS app identifies itself through its User-Agent; browsers are the portal.
     */
    private static String caller(HttpServletRequest request) {
        String path = request.getRequestURI();
        if (path.startsWith("/aps/")) {
            return "Alipay+";
        }
        String ua = request.getHeader("User-Agent");
        String signature = request.getHeader("Signature");
        if (ua == null) {
            return signature == null ? "HTTP client" : "Signed caller";
        }
        String lower = ua.toLowerCase();
        if (lower.contains("mozilla")) {
            return "Portal (browser)";
        }
        if (lower.contains("goldpay") || lower.contains("cfnetwork") || lower.contains("darwin")) {
            return "iOS app";
        }
        return "HTTP client";
    }

    /** Replayable wrapper: controllers can still read the body after we logged it. */
    private static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request) throws IOException {
            super(request);
            this.body = StreamUtils.copyToByteArray(request.getInputStream());
        }

        byte[] getBody() {
            return body;
        }

        @Override
        public ServletInputStream getInputStream() {
            return new ByteArrayServletInputStream(body);
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }
    }

    private static final class ByteArrayServletInputStream extends ServletInputStream {

        private final ByteArrayInputStream source;

        ByteArrayServletInputStream(byte[] body) {
            this.source = new ByteArrayInputStream(body);
        }

        @Override
        public int read() {
            return source.read();
        }

        @Override
        public boolean isFinished() {
            return source.available() == 0;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public void setReadListener(ReadListener listener) {
            throw new UnsupportedOperationException("Async reads are not supported");
        }
    }
}
