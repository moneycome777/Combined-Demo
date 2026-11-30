package com.wallet.goldpay.model;

import lombok.Data;

/** Body Alipay+ sends to POST /api/notifyPushPayment. */
@Data
public class pushNotifyRequest {
    private String acquirerId;
    private String pspId;
    private String paymentId;
    private String paymentRequestId;
    private String paymentTime;
    /** Only used by the portal's local simulation; Alipay+ does not send it. */
    private String customerId;
    private PaymentResult paymentResult;
    private Amount payToAmount;

    @Data
    public static class PaymentResult {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;
    }

    @Data
    public static class Amount {
        private String value;
        private String currency;
    }
}
