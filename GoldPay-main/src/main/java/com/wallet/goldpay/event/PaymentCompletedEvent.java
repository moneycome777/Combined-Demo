package com.wallet.goldpay.event;

import com.wallet.goldpay.model.payResponse;

public class PaymentCompletedEvent {
    private final String paymentRequestId;
    private final payResponse response;

    public PaymentCompletedEvent(String paymentRequestId, payResponse response) {
        this.paymentRequestId = paymentRequestId;
        this.response = response;
    }

    public String getPaymentRequestId() {
        return paymentRequestId;
    }

    public payResponse getResponse() {
        return response;
    }
} 