package com.wallet.goldpay.auth;

import java.time.Instant;

/** Access/refresh token pair issued by applyToken. */
public class TokenRecord {

    private final String accessToken;
    private final String refreshToken;
    private final String customerId;
    private final String authClientId;
    private final Instant issuedAt;
    private final Instant accessTokenExpiresAt;
    private final Instant refreshTokenExpiresAt;

    private volatile Instant lastUsedAt;
    private volatile boolean revoked;

    public TokenRecord(String accessToken,
                       String refreshToken,
                       String customerId,
                       String authClientId,
                       Instant issuedAt,
                       Instant accessTokenExpiresAt,
                       Instant refreshTokenExpiresAt) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.customerId = customerId;
        this.authClientId = authClientId;
        this.issuedAt = issuedAt;
        this.accessTokenExpiresAt = accessTokenExpiresAt;
        this.refreshTokenExpiresAt = refreshTokenExpiresAt;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public String getCustomerId() {
        return customerId;
    }

    public String getAuthClientId() {
        return authClientId;
    }

    public Instant getIssuedAt() {
        return issuedAt;
    }

    public Instant getAccessTokenExpiresAt() {
        return accessTokenExpiresAt;
    }

    public Instant getRefreshTokenExpiresAt() {
        return refreshTokenExpiresAt;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public void markUsed(Instant now) {
        this.lastUsedAt = now;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public void revoke() {
        this.revoked = true;
    }
}
