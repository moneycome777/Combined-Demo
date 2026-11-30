package com.wallet.goldpay.portal;

import com.wallet.goldpay.auth.AuthCodeService;
import com.wallet.goldpay.entity.TransactionInfo;
import com.wallet.goldpay.entity.UserInfo;
import com.wallet.goldpay.repository.TransactionRepository;
import com.wallet.goldpay.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import javax.persistence.EntityManager;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Read/utility API for the operations portal: what the demo currently holds,
 * what traffic it saw, and which scenario overrides are armed.
 */
@RestController
@RequestMapping("/api/portal")
@CrossOrigin(origins = "*", allowedHeaders = "*",
        methods = {RequestMethod.GET, RequestMethod.PUT, RequestMethod.DELETE})
public class PortalController {

    private static final Logger logger = LoggerFactory.getLogger(PortalController.class);

    /** Active goldpay.log plus weekly rotations goldpay.YYYY-WW.N.log. */
    private static final Pattern LOG_FILE_NAME =
            Pattern.compile("^goldpay\\.log$|^goldpay\\.\\d{4}-\\d{2}\\.\\d+\\.log$");

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final DemoSettings demoSettings;
    private final TrafficLog trafficLog;
    private final AuthCodeService authCodeService;
    private final String clientId;
    private final String apiUrl;
    private final Path logDirectory;
    private final String activeLogName;

    public PortalController(TransactionRepository transactionRepository,
                            UserRepository userRepository,
                            EntityManager entityManager,
                            DemoSettings demoSettings,
                            TrafficLog trafficLog,
                            AuthCodeService authCodeService,
                            @Value("${alipay.client.id}") String clientId,
                            @Value("${alipay.api.url}") String apiUrl,
                            @Value("${LOG_DIR:logs}/goldpay.log") String logFile) {
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.demoSettings = demoSettings;
        this.trafficLog = trafficLog;
        this.authCodeService = authCodeService;
        this.clientId = clientId;
        this.apiUrl = apiUrl;
        Path configured = Paths.get(logFile).toAbsolutePath().normalize();
        this.logDirectory = configured.getParent();
        this.activeLogName = configured.getFileName().toString();
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("serverTime", Instant.now().toString());
        body.put("clientId", maskClientId(clientId));
        body.put("apiUrl", apiUrl);
        body.put("configuredMode", demoSettings.getMode().name());

        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("transactions", transactionRepository.count());
        counts.put("users", userRepository.count());
        counts.put("recentAuthCodes", authCodeService.recentAuthCodes(50).size());
        counts.put("activeTokens", authCodeService.recentTokens(50).size());
        counts.put("capturedRequests", trafficLog.size());
        body.put("counts", counts);

        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("authCodePrefix", AuthCodeService.AUTH_CODE_PREFIX);
        auth.put("authCodeTtlSeconds", AuthCodeService.AUTH_CODE_TTL.toSeconds());
        auth.put("applyTokenPath", "/aps/api/v1/authorizations/applyToken");
        auth.put("getAuthCodeEndpoint", "/api/authCode");
        body.put("cnQr", auth);

        body.put("settings", demoSettings.snapshot());
        return body;
    }

    @GetMapping("/transactions")
    public List<Map<String, Object>> transactions(
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String paymentRequestId) {

        int size = Math.max(1, Math.min(limit, 500));
        Sort sort = Sort.by(Sort.Direction.DESC, "transactionId");

        List<TransactionInfo> rows;
        if (paymentRequestId != null && !paymentRequestId.isEmpty()) {
            rows = entityManager.createQuery(
                            "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :id ORDER BY t.transactionId DESC",
                            TransactionInfo.class)
                    .setParameter("id", paymentRequestId)
                    .setMaxResults(size)
                    .getResultList();
        } else if (status != null && !status.isEmpty()) {
            rows = entityManager.createQuery(
                            "SELECT t FROM TransactionInfo t WHERE t.transactionStatus = :status ORDER BY t.transactionId DESC",
                            TransactionInfo.class)
                    .setParameter("status", status)
                    .setMaxResults(size)
                    .getResultList();
        } else {
            rows = transactionRepository.findAll(PageRequest.of(0, size, sort)).getContent();
        }

        return rows.stream().map(this::transactionView).collect(Collectors.toList());
    }

    @GetMapping("/users")
    public List<Map<String, Object>> users() {
        return userRepository.findAll().stream().map(user -> {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", user.getId());
            row.put("username", user.getUsername());
            row.put("balance", user.getBalance());
            row.put("validAccount", user.getValidAccount());
            return row;
        }).collect(Collectors.toList());
    }

    @GetMapping("/traffic")
    public Map<String, Object> traffic(@RequestParam(defaultValue = "50") int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", trafficLog.size());
        body.put("entries", trafficLog.recent(Math.max(1, Math.min(limit, 200))));
        return body;
    }

    @DeleteMapping("/traffic")
    public Map<String, Object> clearTraffic() {
        trafficLog.clear();
        return Map.of("cleared", true);
    }

    /**
     * Weekly log files available to the portal's viewer: the active
     * {@code goldpay.log} first, then rotations newest-first.
     */
    @GetMapping("/logs/files")
    public Map<String, Object> logFiles() {
        List<Map<String, Object>> files = new ArrayList<>();
        if (Files.isDirectory(logDirectory)) {
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(logDirectory)) {
                for (Path path : stream) {
                    String name = path.getFileName().toString();
                    if (!LOG_FILE_NAME.matcher(name).matches() || !Files.isRegularFile(path)) {
                        continue;
                    }
                    Map<String, Object> entry = new LinkedHashMap<>();
                    entry.put("name", name);
                    entry.put("active", name.equals(activeLogName));
                    entry.put("size", Files.size(path));
                    entry.put("modified", Files.getLastModifiedTime(path).toInstant().toString());
                    files.add(entry);
                }
            } catch (IOException e) {
                logger.warn("Could not list log files in {}: {}", logDirectory, e.toString());
            }
        }
        files.sort(Comparator
                .comparing((Map<String, Object> file) -> !Boolean.TRUE.equals(file.get("active")))
                .thenComparing(file -> String.valueOf(file.get("modified")), Comparator.reverseOrder()));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("directory", logDirectory.toString());
        body.put("active", activeLogName);
        body.put("rotation", "weekly");
        body.put("files", files);
        return body;
    }

    /**
     * Tail of a weekly log file for the portal's log viewer. Defaults to the
     * active {@code goldpay.log}; {@code file} must be one of the names that
     * {@link #logFiles()} exposes, which also blocks path traversal.
     */
    @GetMapping(value = "/logs", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<String> logs(@RequestParam(defaultValue = "400") int lines,
                                       @RequestParam(required = false) String file) {
        int wanted = Math.max(10, Math.min(lines, 5000));
        String name = (file == null || file.trim().isEmpty()) ? activeLogName : file.trim();
        Path path = logDirectory.resolve(name).normalize();
        if (!LOG_FILE_NAME.matcher(name).matches()
                || !logDirectory.equals(path.getParent())
                || !Files.isRegularFile(path)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("Unknown log file " + name + " in " + logDirectory + "."
                            + "\nUse /api/portal/logs/files to list available files.");
        }
        try {
            String tail = readTail(path, wanted);
            return ResponseEntity.ok()
                    .header("Cache-Control", "no-store")
                    .body(tail);
        } catch (IOException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body("No log file at " + path + " yet (" + e.getClass().getSimpleName() + ")."
                            + "\nThe file is created on the first log write; check goldpay.log/LOG_DIR.");
        }
    }

    /** Reads the last {@code maxLines} lines without loading a 20 MB file whole. */
    private static String readTail(java.nio.file.Path path, int maxLines) throws java.io.IOException {
        try (java.io.RandomAccessFile file = new java.io.RandomAccessFile(path.toFile(), "r")) {
            long position = file.length();
            int newlines = 0;
            byte[] chunk = new byte[16 * 1024];
            java.util.List<byte[]> chunks = new java.util.ArrayList<>();
            boolean fromStart = true;
            while (position > 0 && newlines <= maxLines) {
                int read = (int) Math.min(chunk.length, position);
                position -= read;
                file.seek(position);
                byte[] bytes = new byte[read];
                file.readFully(bytes);
                chunks.add(bytes);
                fromStart = position == 0;
                for (byte b : bytes) {
                    if (b == '\n') {
                        newlines++;
                    }
                }
            }
            java.io.ByteArrayOutputStream ordered = new java.io.ByteArrayOutputStream();
            for (int i = chunks.size() - 1; i >= 0; i--) {
                ordered.write(chunks.get(i));
            }
            String text = ordered.toString(java.nio.charset.StandardCharsets.UTF_8);
            if (!fromStart) {
                // The first line is probably cut mid-way; drop it.
                int firstBreak = text.indexOf('\n');
                text = firstBreak < 0 ? "" : text.substring(firstBreak + 1);
            }
            String[] split = text.split("\n", -1);
            if (split.length <= maxLines) {
                return text;
            }
            StringBuilder sb = new StringBuilder();
            for (int i = split.length - maxLines; i < split.length; i++) {
                sb.append(split[i]);
                if (i < split.length - 1) {
                    sb.append('\n');
                }
            }
            return sb.toString();
        }
    }

    @GetMapping("/settings")
    public Map<String, Object> getSettings() {
        return demoSettings.snapshot();
    }

    @PutMapping("/settings")
    public ResponseEntity<?> updateSettings(@RequestBody Map<String, Object> body) {
        try {
            Map<String, Object> updated = demoSettings.update(body);
            logger.info("Demo settings updated from portal: {}", updated);
            return ResponseEntity.ok(updated);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(Map.of("error", "Invalid settings: " + e.getMessage()));
        }
    }

    private Map<String, Object> transactionView(TransactionInfo t) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("transactionId", t.getTransactionId());
        row.put("paymentRequestId", t.getPaymentRequestId());
        row.put("transactionType", t.getTransactionType());
        row.put("transactionStatus", t.getTransactionStatus());
        row.put("userId", t.getUserId());
        row.put("referenceOrderId", t.getReferenceOrderId());
        row.put("merchantName", t.getMerchantName());
        row.put("orderAmount", t.getOrderAmount());
        row.put("orderCurrency", t.getOrderCurrency());
        row.put("paymentAmount", t.getPaymentAmount());
        row.put("paymentAmountCurrency", t.getPaymentAmountCurrency());
        row.put("payToAmount", t.getPayToAmount());
        row.put("payToAmountCurrency", t.getPayToAmountCurrency());
        row.put("surchargeAmount", t.getSurchargeAmount());
        row.put("paymentQuote", t.getPaymentQuoteCurrencyPair() == null ? null
                : t.getPaymentQuoteCurrencyPair() + " @ " + t.getPaymentQuotePrice());
        row.put("paymentDescription", t.getPaymentDescription());
        row.put("initialTransactionDate", t.getInitialTransactionDate());
        row.put("updateTimestamp", t.getUpdateTimestamp());
        return row;
    }

    private static String maskClientId(String value) {
        if (value == null || value.length() <= 8) {
            return value;
        }
        return value.substring(0, 6) + "…" + value.substring(value.length() - 4);
    }
}
