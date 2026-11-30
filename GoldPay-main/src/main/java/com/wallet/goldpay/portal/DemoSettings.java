package com.wallet.goldpay.portal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Runtime knobs for demo testing, editable from the web portal and persisted
 * to a JSON file so they survive a restart without touching code or
 * redeploying.
 *
 * <p>Everything is inert until switched on. Intended for local/demo use:
 * when the backend is exposed to Alipay+ as a real MPP, leave all overrides
 * disabled (or point {@code goldpay.settings.file} at a controlled file).
 */
@Component
public class DemoSettings {

    private static final Logger logger = LoggerFactory.getLogger(DemoSettings.class);
    private final ObjectMapper objectMapper;
    private final Path file;

    private final Object lock = new Object();

    // ---- persisted state -------------------------------------------------
    private volatile Mode mode = Mode.PULL;
    private volatile boolean amountOverrideEnabled;
    private volatile String amountOverrideValue;
    private volatile String amountOverrideCurrency;

    private volatile boolean forceResultEnabled;
    private volatile String forceResultCode;
    private volatile String forceResultMessage;

    private final AtomicInteger failNextPayments = new AtomicInteger(0);
    private volatile boolean notifyEnabled = true;
    private volatile long notifyDelayMs = 3000L;

    public enum Mode {
        /** Standard pull mode: client SDK identifies the code and shows amount input. */
        PULL,
        /** Place-order/push mode: userInitiatedPay on the MPP opens its own amount page. */
        PUSH
    }

    public DemoSettings(ObjectMapper objectMapper,
                        @Value("${goldpay.settings.file:./data/demo-settings.json}") String filePath) {
        this.objectMapper = objectMapper;
        this.file = Paths.get(filePath);
        load();
    }

    // ---- accessors --------------------------------------------------------

    public Mode getMode() {
        return mode;
    }

    public boolean isAmountOverrideEnabled() {
        return amountOverrideEnabled;
    }

    public String getAmountOverrideValue() {
        return amountOverrideValue;
    }

    public String getAmountOverrideCurrency() {
        return amountOverrideCurrency;
    }

    public boolean isForceResultEnabled() {
        return forceResultEnabled;
    }

    public String getForceResultCode() {
        return forceResultCode;
    }

    public String getForceResultMessage() {
        return forceResultMessage;
    }

    public int getFailNextPayments() {
        return failNextPayments.get();
    }

    public boolean isNotifyEnabled() {
        return notifyEnabled;
    }

    public long getNotifyDelayMs() {
        return notifyDelayMs;
    }

    /**
     * Returns a forced failure resultCode when a scenario is armed; consumes
     * one unit of {@code failNextPayments} if that is what triggers it.
     */
    public String consumeForcedFailure() {
        if (failNextPayments.get() > 0) {
            failNextPayments.decrementAndGet();
            persist();
            logger.warn("Scenario armed: failing this payment (remaining failNextPayments={})", getFailNextPayments());
            return forceResultCode == null || forceResultCode.isEmpty() ? "PROCESS_FAIL" : forceResultCode;
        }
        if (forceResultEnabled) {
            logger.warn("Scenario armed: forcing result {}", forceResultCode);
            return forceResultCode == null || forceResultCode.isEmpty() ? "PROCESS_FAIL" : forceResultCode;
        }
        return null;
    }

    /** Parsed override amount, or null when the override is off/invalid. */
    public java.math.BigDecimal getAmountOverride() {
        if (!amountOverrideEnabled || amountOverrideValue == null || amountOverrideValue.trim().isEmpty()) {
            return null;
        }
        try {
            return new java.math.BigDecimal(amountOverrideValue.trim());
        } catch (NumberFormatException e) {
            logger.warn("Ignoring invalid amountOverrideValue '{}'", amountOverrideValue);
            return null;
        }
    }

    // ---- portal view / update --------------------------------------------

    public Map<String, Object> snapshot() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("mode", mode.name());
        map.put("amountOverrideEnabled", amountOverrideEnabled);
        map.put("amountOverrideValue", amountOverrideValue);
        map.put("amountOverrideCurrency", amountOverrideCurrency);
        map.put("forceResultEnabled", forceResultEnabled);
        map.put("forceResultCode", forceResultCode);
        map.put("forceResultMessage", forceResultMessage);
        map.put("failNextPayments", failNextPayments.get());
        map.put("notifyEnabled", notifyEnabled);
        map.put("notifyDelayMs", notifyDelayMs);
        map.put("file", file.toAbsolutePath().toString());
        return map;
    }

    /** Partial update; unknown keys are ignored. Null values mean "no change". */
    public Map<String, Object> update(Map<String, Object> body) {
        synchronized (lock) {
            if (body.get("mode") != null) {
                mode = Mode.valueOf(String.valueOf(body.get("mode")).toUpperCase());
            }
            if (body.get("amountOverrideEnabled") != null) {
                amountOverrideEnabled = Boolean.parseBoolean(String.valueOf(body.get("amountOverrideEnabled")));
            }
            if (body.get("amountOverrideValue") != null) {
                amountOverrideValue = String.valueOf(body.get("amountOverrideValue"));
            }
            if (body.get("amountOverrideCurrency") != null) {
                amountOverrideCurrency = String.valueOf(body.get("amountOverrideCurrency"));
            }
            if (body.get("forceResultEnabled") != null) {
                forceResultEnabled = Boolean.parseBoolean(String.valueOf(body.get("forceResultEnabled")));
            }
            if (body.get("forceResultCode") != null) {
                forceResultCode = String.valueOf(body.get("forceResultCode"));
            }
            if (body.get("forceResultMessage") != null) {
                forceResultMessage = String.valueOf(body.get("forceResultMessage"));
            }
            if (body.get("failNextPayments") != null) {
                failNextPayments.set(Integer.parseInt(String.valueOf(body.get("failNextPayments"))));
            }
            if (body.get("notifyEnabled") != null) {
                notifyEnabled = Boolean.parseBoolean(String.valueOf(body.get("notifyEnabled")));
            }
            if (body.get("notifyDelayMs") != null) {
                notifyDelayMs = Long.parseLong(String.valueOf(body.get("notifyDelayMs")));
            }
            persist();
        }
        return snapshot();
    }

    // ---- persistence ------------------------------------------------------

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.readValue(Files.readAllBytes(file), Map.class);
            @SuppressWarnings("unchecked")
            Map<String, Object> copy = new LinkedHashMap<>(map);
            // Reuse update() without re-persisting, to keep one validation path.
            synchronized (lock) {
                if (copy.get("mode") != null) mode = Mode.valueOf(String.valueOf(copy.get("mode")).toUpperCase());
                if (copy.get("amountOverrideEnabled") != null) amountOverrideEnabled = Boolean.parseBoolean(String.valueOf(copy.get("amountOverrideEnabled")));
                if (copy.get("amountOverrideValue") != null) amountOverrideValue = String.valueOf(copy.get("amountOverrideValue"));
                if (copy.get("amountOverrideCurrency") != null) amountOverrideCurrency = String.valueOf(copy.get("amountOverrideCurrency"));
                if (copy.get("forceResultEnabled") != null) forceResultEnabled = Boolean.parseBoolean(String.valueOf(copy.get("forceResultEnabled")));
                if (copy.get("forceResultCode") != null) forceResultCode = String.valueOf(copy.get("forceResultCode"));
                if (copy.get("forceResultMessage") != null) forceResultMessage = String.valueOf(copy.get("forceResultMessage"));
                if (copy.get("failNextPayments") != null) failNextPayments.set(Integer.parseInt(String.valueOf(copy.get("failNextPayments"))));
                if (copy.get("notifyEnabled") != null) notifyEnabled = Boolean.parseBoolean(String.valueOf(copy.get("notifyEnabled")));
                if (copy.get("notifyDelayMs") != null) notifyDelayMs = Long.parseLong(String.valueOf(copy.get("notifyDelayMs")));
            }
            logger.info("Loaded demo settings from {}", file.toAbsolutePath());
        } catch (Exception e) {
            logger.warn("Could not load demo settings from {}: {}", file, e.getMessage());
        }
    }

    private void persist() {
        try {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("mode", mode.name());
            map.put("amountOverrideEnabled", amountOverrideEnabled);
            map.put("amountOverrideValue", amountOverrideValue);
            map.put("amountOverrideCurrency", amountOverrideCurrency);
            map.put("forceResultEnabled", forceResultEnabled);
            map.put("forceResultCode", forceResultCode);
            map.put("forceResultMessage", forceResultMessage);
            map.put("failNextPayments", failNextPayments.get());
            map.put("notifyEnabled", notifyEnabled);
            map.put("notifyDelayMs", notifyDelayMs);
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            Files.write(file, objectMapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(map));
        } catch (IOException e) {
            logger.warn("Could not persist demo settings to {}: {}", file, e.getMessage());
        }
    }
}
