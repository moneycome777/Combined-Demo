package com.wallet.goldpay.model;

public class inquiryResponse {
    private Result result;
    private PaymentResult paymentResult;
    private String paymentId;
    private String paymentTime;
    private String customerId;
    private PaymentAmount paymentAmount;
    private PayToAmount payToAmount;

    public static class PaymentAmount {
        private String value;
        private String currency;

        public PaymentAmount(String value, String currency) {
            this.value = value;
            this.currency = currency;
        }

        public String getValue() {
            return value;
        }

        public String getCurrency() {
            return currency;
        }

        public void setValue(String value) {
            this.value = value;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }
    }

    public static class PayToAmount {
        private String value;
        private String currency;

        public PayToAmount(String value, String currency) {
            this.value = value;
            this.currency = currency;
        }

        public String getValue() {
            return value;
        }

        public String getCurrency() {
            return currency;
        }

        public void setValue(String value) {
            this.value = value;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }
    }        

    public PaymentAmount getPaymentAmount() {
        return paymentAmount;
    }

    public void setPaymentAmount(PaymentAmount paymentAmount) {
        this.paymentAmount = paymentAmount;
    }

    public PayToAmount getPayToAmount() {
        return payToAmount;
    }

    public void setPayToAmount(PayToAmount payToAmount) {
        this.payToAmount = payToAmount;
    }

    public inquiryResponse(){}

    public inquiryResponse(Result result, PaymentResult paymentResult, String paymentId) {
        this.result = result;
        this.paymentResult = paymentResult;
        this.paymentId = paymentId;
    }

    public inquiryResponse(Result result, PaymentResult paymentResult, String paymentId, String paymentTime, String customerId, PaymentAmount paymentAmount, PayToAmount payToAmount) {
        this.result = result;
        this.paymentResult = paymentResult;
        this.paymentId = paymentId;
        this.paymentTime = paymentTime;
        this.customerId = customerId;
        this.paymentAmount = paymentAmount;
        this.payToAmount = payToAmount;
    }

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public PaymentResult getPaymentResult() {
        return paymentResult;
    }

    public void setPaymentResult(PaymentResult paymentResult) {
        this.paymentResult = paymentResult;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public String getPaymentTime() {
        return paymentTime;
    }

    public void setPaymentTime(String paymentTime) {
        this.paymentTime = paymentTime;
    }

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;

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

    public static class PaymentResult {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;

        public PaymentResult(String resultCode, String resultStatus, String resultMessage) {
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
