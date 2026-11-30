package com.wallet.goldpay.model;

public class PaymentCodeRequest {
    private String region;
    private String customerId;
    private String codeQuantity;
    private Env env;

    public static class Env {
        private String deviceTokenId;

        public String getDeviceTokenId() {
            return deviceTokenId;
        }

        public void setDeviceTokenId(String deviceTokenId) {
            this.deviceTokenId = deviceTokenId;
        }
    }

    // Getters and Setters
    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getCodeQuantity() {
        return codeQuantity;
    }

    public void setCodeQuantity(String codeQuantity) {
        this.codeQuantity = codeQuantity;
    }

    public Env getEnv() {
        return env;
    }

    public void setEnv(Env env) {
        this.env = env;
    }

    // For backward compatibility
    public String getDeviceTokenId() {
        return env != null ? env.getDeviceTokenId() : null;
    }
} 