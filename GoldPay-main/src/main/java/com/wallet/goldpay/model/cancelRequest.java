package com.wallet.goldpay.model;

public class cancelRequest {
    private String paymentRequestId;
    private String acquirerId;
    private String pspId;

    public String getPaymentRequestId() {
        return paymentRequestId;
    }

    public String getAcquirerId() {
        return acquirerId;
    }

    public String getPspId() {
        return pspId;
    }

    public void setPaymentRequestId(String paymentRequestId) {
        this.paymentRequestId = paymentRequestId;
    }

    public void setAcquirerId(String acquirerId) {
        this.acquirerId = acquirerId;
    }

    public void setPspId(String pspId) {
        this.pspId = pspId;
    }
}
