package com.wallet.goldpay.model;

import lombok.Data;

/** Reply to Alipay+'s notifyPushPayment. Alipay+ retries unless this is SUCCESS. */
@Data
public class pushNotifyResponse {
    private Result result;

    public pushNotifyResponse() {
    }

    public pushNotifyResponse(String resultCode, String resultStatus, String resultMessage) {
        this.result = new Result();
        this.result.setResultCode(resultCode);
        this.result.setResultStatus(resultStatus);
        this.result.setResultMessage(resultMessage);
    }

    @Data
    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;
    }
}
