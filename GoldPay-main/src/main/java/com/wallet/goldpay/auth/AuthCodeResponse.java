package com.wallet.goldpay.auth;

import java.util.List;

/** Response returned to the GoldPay client app (not to Alipay+). */
public class AuthCodeResponse {

    private Result result;
    private String authCode;
    private String authClientId;
    private List<String> scopes;
    private long expiresIn;
    private String expiresAt;

    public static AuthCodeResponse success(AuthCodeRecord record, long expiresIn, String expiresAt) {
        AuthCodeResponse response = new AuthCodeResponse();
        Result result = new Result("SUCCESS", "S", "Authorization code issued");
        response.setResult(result);
        response.setAuthCode(record.getAuthCode());
        response.setAuthClientId(record.getAuthClientId());
        response.setScopes(record.getScopes());
        response.setExpiresIn(expiresIn);
        response.setExpiresAt(expiresAt);
        return response;
    }

    public static AuthCodeResponse failure(String resultCode, String message) {
        AuthCodeResponse response = new AuthCodeResponse();
        response.setResult(new Result(resultCode, "F", message));
        return response;
    }

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public String getAuthCode() {
        return authCode;
    }

    public void setAuthCode(String authCode) {
        this.authCode = authCode;
    }

    public String getAuthClientId() {
        return authClientId;
    }

    public void setAuthClientId(String authClientId) {
        this.authClientId = authClientId;
    }

    public List<String> getScopes() {
        return scopes;
    }

    public void setScopes(List<String> scopes) {
        this.scopes = scopes;
    }

    public long getExpiresIn() {
        return expiresIn;
    }

    public void setExpiresIn(long expiresIn) {
        this.expiresIn = expiresIn;
    }

    public String getExpiresAt() {
        return expiresAt;
    }

    public void setExpiresAt(String expiresAt) {
        this.expiresAt = expiresAt;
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
