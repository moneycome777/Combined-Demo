package com.wallet.goldpay.auth;

/**
 * Alipay+ -> MPP request body for
 * {@code POST /aps/api/v1/authorizations/applyToken}.
 */
public class ApplyTokenRequest {

    private String pspId;
    private String acquirerId;
    private String grantType;
    private String authCode;
    private String refreshToken;
    private String passThroughInfo;

    public String getPspId() {
        return pspId;
    }

    public void setPspId(String pspId) {
        this.pspId = pspId;
    }

    public String getAcquirerId() {
        return acquirerId;
    }

    public void setAcquirerId(String acquirerId) {
        this.acquirerId = acquirerId;
    }

    public String getGrantType() {
        return grantType;
    }

    public void setGrantType(String grantType) {
        this.grantType = grantType;
    }

    public String getAuthCode() {
        return authCode;
    }

    public void setAuthCode(String authCode) {
        this.authCode = authCode;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public String getPassThroughInfo() {
        return passThroughInfo;
    }

    public void setPassThroughInfo(String passThroughInfo) {
        this.passThroughInfo = passThroughInfo;
    }
}
