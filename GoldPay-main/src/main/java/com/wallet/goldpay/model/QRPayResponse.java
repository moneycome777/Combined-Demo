package com.wallet.goldpay.model;

public class QRPayResponse {
    private String paymentResult;
    private String payToAmount;
    private String orderAmount;
    private String exchangeRate;
    private String aPlusDiscount;

    private Result result;
    private String paymentId;
    private String paymentTime;
    private String customerId;


    public QRPayResponse() {
    }

    public QRPayResponse(Result result, String paymentId) {
        this.result = result;
        this.paymentId = paymentId;
    }

    public QRPayResponse(Result result, String paymentId, String paymentTime, String customerId) {
        this.result = result;
        this.paymentId = paymentId;
        this.paymentTime = paymentTime;
        this.customerId = customerId;
    }

    public QRPayResponse(Result result, String paymentId, String paymentTime, String customerId, String paymentResult, String payToAmount, String orderAmount, String exchangeRate, String aPlusDiscount) {
        this.result = result;
        this.paymentId = paymentId;
        this.paymentTime = paymentTime;
        this.customerId = customerId;
        this.paymentResult = paymentResult;
        this.payToAmount = payToAmount;
        this.orderAmount = orderAmount;
        this.exchangeRate = exchangeRate;
        this.aPlusDiscount = aPlusDiscount;
    }

    public QRPayResponse(Result result2) {
        this.result = result2;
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

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }

    public static class Result {
        private String resultCode;
        private String resultStatus;
        private String resultMessage;

        public Result() {
        }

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

    public QRPayResponse(String paymentResult, String payToAmount, String orderAmount, String exchangeRate, String aPlusDiscount) {
        this.paymentResult = paymentResult;
        this.payToAmount = payToAmount;
        this.orderAmount = orderAmount;
        this.exchangeRate = exchangeRate;
        this.aPlusDiscount = aPlusDiscount;
    }

    public String getPaymentResult() {
        return paymentResult;
    }

    public void setPaymentResult(String paymentResult) {
        this.paymentResult = paymentResult;
    }
    public String getPayToAmount() {
        return payToAmount;
    }

    public void setPayToAmount(String payToAmount) {
        this.payToAmount = payToAmount;
    }
    public String getOrderAmount() {
        return orderAmount;
    }

    public void setOrderAmount(String orderAmount) {
        this.orderAmount = orderAmount;
    }
    public String getExchangeRate() {
        return exchangeRate;
    }

    public void setExchangeRate(String exchangeRate) {
        this.exchangeRate = exchangeRate;
    }
    public String getAPlusDiscount() {
        return aPlusDiscount;
    }

    public void setAPlusDiscount(String aPlusDiscount) {
        this.aPlusDiscount = aPlusDiscount;
    }
}
