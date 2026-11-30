package com.wallet.goldpay.portal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

/**
 * In-memory ring buffer of recent HTTP exchanges, shown on the portal's
 * "API inspector" page.
 *
 * <p>Both directions are recorded: requests that arrive at this backend and
 * the calls this backend makes to Alipay+ (through the RestTemplate
 * interceptor). Each entry carries the caller/callee labels so the portal can
 * draw the flow as "iOS app -> backend", "Alipay+ -> backend" or
 * "backend -> Alipay+".
 *
 * <p>Bodies are kept in full up to {@link #MAX_BODY} characters; only
 * passwords and private keys are masked.
 */
@Component
public class TrafficLog {

    private static final int MAX_ENTRIES = 200;
    /** Bodies larger than this are cut, but this is well above any A+ payload. */
    private static final int MAX_BODY = 64_000;
    private static final int CONSOLE_BODY = 4_000;
    private static final String RULE = "────────────────────────────────────────────────────────────────────────";
    private static final Logger logger = LoggerFactory.getLogger("com.wallet.goldpay.traffic");
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("HH:mm:ss.SSS").withZone(ZoneOffset.of("+08:00"));

    public static class Entry {
        public long id;
        public String time;
        public String method;
        public String path;
        public String query;
        public int status;
        public long durationMs;
        public String clientId;
        public String requestTime;
        public String signature;
        public String requestBody;
        public String responseBody;
        /** Who started the call, e.g. "iOS app", "Alipay+", "Backend". */
        public String from;
        /** Who received it, e.g. "Backend", "Alipay+". */
        public String to;

        public long getId() { return id; }
        public String getTime() { return time; }
        public String getMethod() { return method; }
        public String getPath() { return path; }
        public String getQuery() { return query; }
        public int getStatus() { return status; }
        public long getDurationMs() { return durationMs; }
        public String getClientId() { return clientId; }
        public String getRequestTime() { return requestTime; }
        public String getSignature() { return signature; }
        public String getRequestBody() { return requestBody; }
        public String getResponseBody() { return responseBody; }
        public String getFrom() { return from; }
        public String getTo() { return to; }
    }

    private final Deque<Entry> entries = new ConcurrentLinkedDeque<>();
    private final AtomicLong sequence = new AtomicLong(1);

    /** Reserves the id of the next exchange so the console blocks can share it. */
    public long nextId() {
        return sequence.getAndIncrement();
    }

    void record(long id, String method, String path, String query, int status, long durationMs,
                String clientId, String requestTime, String signature,
                String requestBody, String responseBody, String from, String to) {
        Entry entry = new Entry();
        entry.id = id;
        entry.time = TIME.format(Instant.now());
        entry.method = method;
        entry.path = path;
        entry.query = query;
        entry.status = status;
        entry.durationMs = durationMs;
        entry.clientId = clientId;
        entry.requestTime = requestTime;
        entry.signature = signature;
        entry.requestBody = truncate(requestBody);
        entry.responseBody = truncate(responseBody);
        entry.from = from;
        entry.to = to;
        entries.addFirst(entry);
        while (entries.size() > MAX_ENTRIES) {
            entries.removeLast();
        }
    }

    public List<Entry> recent(int limit) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if (result.size() >= limit) {
                break;
            }
            result.add(entry);
        }
        return result;
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }

    /** Masks credentials before a body reaches any log sink. Tokens stay readable. */
    public static String maskSecrets(String body) {
        if (body == null) {
            return null;
        }
        return body.replaceAll(
                "(\"(?:password|passwd|privateKey|private_key)\"\\s*:\\s*\")[^\"]*\"", "$1***\"");
    }

    /** One console block header, e.g. {@code ──── REQUEST #7 ... ────}. */
    static void consoleBlock(String title) {
        logger.info("{} {} {}", RULE, title, RULE);
    }

    /** The body line under a block header; masked and clipped for the console. */
    static void consoleBody(String body) {
        if (body == null || body.isEmpty()) {
            return;
        }
        String safe = maskSecrets(body);
        if (safe.length() > CONSOLE_BODY) {
            safe = safe.substring(0, CONSOLE_BODY) + "…(" + safe.length() + " chars)";
        }
        logger.info("body: {}", safe);
    }

    /** Console clock used in block titles (demo timezone, matches log prefixes). */
    static String now() {
        return TIME.format(Instant.now());
    }

    private static String truncate(String body) {
        if (body == null || body.isEmpty()) {
            return body;
        }
        String masked = maskSecrets(body);
        return masked.length() > MAX_BODY
                ? masked.substring(0, MAX_BODY) + "…(" + masked.length() + " chars, truncated)"
                : masked;
    }
}
