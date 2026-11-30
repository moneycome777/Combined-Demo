package com.wallet.goldpay.model;

import lombok.Data;

/** Local view of a push payment: what the app polls while Alipay+ decides. */
@Data
public class pushPaymentResult {
    /** PENDING while waiting for notifyPushPayment/inquiryPushPayment, then SUCCESS or FAILED. */
    private String status;
    private String message;
    private String paymentId;
    private String paymentRequestId;
    private String customerId;
    private String amount;
    private String currency;
    private String paymentTime;
    private String transactionId;
    /** Raw Alipay+ result envelope, when this came from an Alipay+ call. */
    private Result result;

    @Data
    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;
    }
}
