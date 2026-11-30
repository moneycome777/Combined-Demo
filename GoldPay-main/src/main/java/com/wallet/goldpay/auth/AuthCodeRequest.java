package com.wallet.goldpay.auth;

import java.util.List;

/** Request from the GoldPay client app to the GoldPay backend. */
public class AuthCodeRequest {

    private String customerId;
    private String authClientId;
    private List<String> scopes;

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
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
}
