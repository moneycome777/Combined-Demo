package com.wallet.goldpay.auth;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.Map;

/**
 * Alipay+ applyToken response. Field names follow the Alipay+ API reference:
 * result, accessToken, accessTokenExpiryTime, refreshToken,
 * refreshTokenExpiryTime, customerId, userLoginId, passThroughInfo.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApplyTokenResponse {

    private Result result;
    private String accessToken;
    private String accessTokenExpiryTime;
    private String refreshToken;
    private String refreshTokenExpiryTime;
    private String customerId;
    private String userLoginId;
    private String passThroughInfo;
    private Map<String, Object> indirectMpp;

    public static ApplyTokenResponse success(TokenRecord token,
                                             String passThroughInfo) {
        ApplyTokenResponse response = new ApplyTokenResponse();
        response.result = new Result("SUCCESS", "S", "successful");
        response.accessToken = token.getAccessToken();
        response.accessTokenExpiryTime = AuthTime.format(token.getAccessTokenExpiresAt());
        response.refreshToken = token.getRefreshToken();
        response.refreshTokenExpiryTime = AuthTime.format(token.getRefreshTokenExpiresAt());
        response.customerId = token.getCustomerId();
        response.userLoginId = token.getCustomerId();
        response.passThroughInfo = passThroughInfo;
        return response;
    }

    public static ApplyTokenResponse failure(String resultCode, String message) {
        ApplyTokenResponse response = new ApplyTokenResponse();
        response.result = new Result(resultCode, "F", message);
        return response;
    }

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getAccessTokenExpiryTime() {
        return accessTokenExpiryTime;
    }

    public void setAccessTokenExpiryTime(String accessTokenExpiryTime) {
        this.accessTokenExpiryTime = accessTokenExpiryTime;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public String getRefreshTokenExpiryTime() {
        return refreshTokenExpiryTime;
    }

    public void setRefreshTokenExpiryTime(String refreshTokenExpiryTime) {
        this.refreshTokenExpiryTime = refreshTokenExpiryTime;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getUserLoginId() {
        return userLoginId;
    }

    public void setUserLoginId(String userLoginId) {
        this.userLoginId = userLoginId;
    }

    public String getPassThroughInfo() {
        return passThroughInfo;
    }

    public void setPassThroughInfo(String passThroughInfo) {
        this.passThroughInfo = passThroughInfo;
    }

    public Map<String, Object> getIndirectMpp() {
        return indirectMpp;
    }

    public void setIndirectMpp(Map<String, Object> indirectMpp) {
        this.indirectMpp = indirectMpp;
    }

    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;

        public Result() {
        }

        public Result(String resultCode, String resultStatus, String resultMessage) {
            this.resultCode = resultCode;
            this.resultStatus = resultStatus;
            this.resultMessage = resultMessage;
        }

        public String getResultCode() {
            return resultCode;
        }

        public void setResultCode(String resultCode) {
            this.resultCode = resultCode;
        }

        public String getResultStatus() {
            return resultStatus;
        }

        public void setResultStatus(String resultStatus) {
            this.resultStatus = resultStatus;
        }

        public String getResultMessage() {
            return resultMessage;
        }

        public void setResultMessage(String resultMessage) {
            this.resultMessage = resultMessage;
        }
    }
}
