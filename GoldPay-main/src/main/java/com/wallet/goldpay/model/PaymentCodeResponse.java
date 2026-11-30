package com.wallet.goldpay.model;

import java.util.List;

public class PaymentCodeResponse {
    private Result result;
    private List<PaymentCodeInfoList> paymentCodeInfoList;

    public static class Result {
        private String resultCode;
        private String resultMessage;
        private String resultStatus;

        // Getters and Setters
        public String getResultCode() {
            return resultCode;
        }

        public void setResultCode(String resultCode) {
            this.resultCode = resultCode;
        }

        public String getResultMessage() {
            return resultMessage;
        }

        public void setResultMessage(String resultMessage) {
            this.resultMessage = resultMessage;
        }

        public String getResultStatus() {
            return resultStatus;
        }

        public void setResultStatus(String resultStatus) {
            this.resultStatus = resultStatus;
        }
    }

    public static class PaymentCodeInfoList {
        private String paymentCode;
        private String codeValidityStartTime;
        private String codeExpiryTime;

        // Getters and Setters
        public String getPaymentCode() {
            return paymentCode;
        }

        public void setPaymentCode(String paymentCode) {
            this.paymentCode = paymentCode;
        }

        public String getCodeValidityStartTime() {
            return codeValidityStartTime;
        }

        public void setCodeValidityStartTime(String codeValidityStartTime) {
            this.codeValidityStartTime = codeValidityStartTime;
        }

        public String getCodeExpiryTime() {
            return codeExpiryTime;
        }

        public void setCodeExpiryTime(String codeExpiryTime) {
            this.codeExpiryTime = codeExpiryTime;
        }
    }

    // Getters and Setters
    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public List<PaymentCodeInfoList> getPaymentCodeInfoList() {
        return paymentCodeInfoList;
    }

    public void setPaymentCodeInfoList(List<PaymentCodeInfoList> paymentCodeInfoList) {
        this.paymentCodeInfoList = paymentCodeInfoList;
    }
} 