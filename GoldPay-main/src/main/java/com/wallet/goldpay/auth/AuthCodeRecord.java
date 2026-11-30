package com.wallet.goldpay.auth;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** One short-lived authorization code handed to the Alipay+ client SDK. */
public class AuthCodeRecord {

    private final String authCode;
    private final String customerId;
    private final String authClientId;
    private final List<String> scopes;
    private final Instant createdAt;
    private final Instant expiresAt;

    private boolean used;
    private Instant usedAt;

    public AuthCodeRecord(String authCode,
                          String customerId,
                          String authClientId,
                          List<String> scopes,
                          Instant createdAt,
                          Instant expiresAt) {
        this.authCode = authCode;
        this.customerId = customerId;
        this.authClientId = authClientId;
        this.scopes = scopes == null
                ? Collections.emptyList()
                : Collections.unmodifiableList(new ArrayList<>(scopes));
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public String getAuthCode() {
        return authCode;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getAuthClientId() {
        return authClientId;
    }

    public List<String> getScopes() {
        return scopes;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isUsed() {
        return used;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public boolean isExpired(Instant now) {
        return !now.isBefore(expiresAt);
    }

    /** Marks the code consumed. Returns false when it was already used. */
    public synchronized boolean markUsed(Instant now) {
        if (used) {
            return false;
        }
        used = true;
        usedAt = now;
        return true;
    }
}
