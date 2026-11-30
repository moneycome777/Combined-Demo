package com.wallet.goldpay.model;

import lombok.Data;

/** Alipay+ response envelope for POST /aps/api/v1/payments/pushPayment. */
@Data
public class pushPaymentResponse {
    private Result result;
    private String acquirerId;
    private String pspId;
    private String paymentId;
    private String paymentRequestId;
    private String paymentTime;

    @Data
    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;
    }
}
