package com.wallet.goldpay.portal;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestExecution;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Records the calls this backend makes to Alipay+ into the same ring buffer as
 * the inbound servlet traffic, so the portal can show both directions.
 *
 * <p>Spring's servlet filter only sees requests that arrive here; outbound REST
 * calls bypass it. This interceptor reads the request body it is given and
 * buffers the response body so {@code RestTemplate} can still deserialize it.
 */
public class OutboundTrafficInterceptor implements ClientHttpRequestInterceptor {

    private final TrafficLog trafficLog;

    public OutboundTrafficInterceptor(TrafficLog trafficLog) {
        this.trafficLog = trafficLog;
    }

    @Override
    public ClientHttpResponse intercept(HttpRequest request, byte[] body, ClientHttpRequestExecution execution)
            throws IOException {
        long id = trafficLog.nextId();
        long start = System.currentTimeMillis();
        String method = request.getMethodValue();
        String path = path(request.getURI());
        String query = request.getURI().getQuery();
        String target = path + (query == null ? "" : "?" + query);
        String requestBody = new String(body, StandardCharsets.UTF_8);

        TrafficLog.consoleBlock("REQUEST #" + id + "  " + method + " " + target
                + "  Backend → Alipay+  (" + TrafficLog.now() + ")");
        TrafficLog.consoleBody(requestBody);

        ClientHttpResponse response;
        try {
            response = execution.execute(request, body);
        } catch (IOException | RuntimeException ex) {
            long duration = System.currentTimeMillis() - start;
            String failure = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            trafficLog.record(id, method, path, query,
                    0, duration,
                    request.getHeaders().getFirst("Client-Id"),
                    request.getHeaders().getFirst("Request-Time"),
                    signatureHint(request.getHeaders()),
                    requestBody,
                    failure,
                    "Backend", "Alipay+");
            TrafficLog.consoleBlock("RESPONSE #" + id + "  " + method + " " + target
                    + "  Alipay+ → Backend  ✗  (" + duration + " ms)");
            TrafficLog.consoleBody(failure);
            throw ex;
        }

        BufferedResponse buffered = new BufferedResponse(response);
        long duration = System.currentTimeMillis() - start;
        String responseBody = new String(buffered.bytes, StandardCharsets.UTF_8);

        trafficLog.record(id, method, path, query,
                buffered.getRawStatusCode(), duration,
                request.getHeaders().getFirst("Client-Id"),
                request.getHeaders().getFirst("Request-Time"),
                signatureHint(request.getHeaders()),
                requestBody,
                responseBody,
                "Backend", "Alipay+");

        TrafficLog.consoleBlock("RESPONSE #" + id + "  " + method + " " + target
                + "  Alipay+ → Backend  " + buffered.getRawStatusCode() + "  (" + duration + " ms)");
        TrafficLog.consoleBody(responseBody);

        return buffered;
    }

    private static String path(URI uri) {
        return uri.getPath() == null ? "/" : uri.getPath();
    }

    private static String signatureHint(HttpHeaders headers) {
        String signature = headers.getFirst("Signature");
        return signature == null ? null
                : (signature.length() > 24 ? "…" + signature.substring(signature.length() - 16) : signature);
    }

    /**
     * Reads the whole response once and replays it from memory, so the caller
     * (Jackson, error handlers, ...) still receives a usable stream.
     */
    private static final class BufferedResponse implements ClientHttpResponse {

        private final ClientHttpResponse delegate;
        private final byte[] bytes;

        private BufferedResponse(ClientHttpResponse delegate) throws IOException {
            this.delegate = delegate;
            try (InputStream in = delegate.getBody()) {
                this.bytes = StreamUtils.copyToByteArray(in);
            }
        }

        @Override
        public org.springframework.http.HttpStatus getStatusCode() throws IOException {
            return org.springframework.http.HttpStatus.valueOf(delegate.getRawStatusCode());
        }

        @Override
        public int getRawStatusCode() throws IOException {
            return delegate.getRawStatusCode();
        }

        @Override
        public String getStatusText() throws IOException {
            return delegate.getStatusText();
        }

        @Override
        public void close() {
            delegate.close();
        }

        @Override
        public InputStream getBody() {
            return new ByteArrayInputStream(bytes);
        }

        @Override
        public HttpHeaders getHeaders() {
            return delegate.getHeaders();
        }
    }
}
