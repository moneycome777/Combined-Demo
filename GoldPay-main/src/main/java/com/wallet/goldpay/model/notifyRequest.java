package com.wallet.goldpay.model;

public class notifyRequest {
    public String paymentRequestId;
    public String paymentId;
    public String paymentTime;
    public PaymentResult paymentResult;
    public PaymentAmount paymentAmount; //merchant currency
    public PayToAmount payToAmount; //MPP currency
    public String customerId;

    public notifyRequest() {
        this.payToAmount = new PayToAmount();
        this.paymentAmount = new PaymentAmount();
        this.paymentResult = new PaymentResult();
    }

    public class PaymentResult {
        public String resultCode;
        public String resultStatus;
        public String resultMessage;
        
        public String getResultCode() {
            return resultCode;
        }

        public String getResultStatus() {
            return resultStatus;
        }

        public String getResultMessage() {
            return resultMessage;
        }

        public void setResultCode(String resultCode) {
            this.resultCode = resultCode;
        }

        public void setResultStatus(String resultStatus) {
            this.resultStatus = resultStatus;
        }

        public void setResultMessage(String resultMessage) {
            this.resultMessage = resultMessage;
        }
    }

    public class PaymentAmount {
        public String value;
        public String currency;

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

    public class PayToAmount {
        public String value;
        public String currency;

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

    public String getCustomerId() {
        return customerId;
    }

    public void setCustomerId(String customerId) {
        this.customerId = customerId;
    }

    public String getPaymentRequestId() {
        return paymentRequestId;
    }

    public void setPaymentRequestId(String paymentRequestId) {
        this.paymentRequestId = paymentRequestId;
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

    public PayToAmount getPayToAmount() {
        return payToAmount;
    }

    public void setPayToAmount(PayToAmount payToAmount) {
        this.payToAmount = payToAmount;
    }

    public PaymentAmount getPaymentAmount() {
        return paymentAmount;
    }

    public void setPaymentAmount(PaymentAmount paymentAmount) {
        this.paymentAmount = paymentAmount;
    }

    public PaymentResult getPaymentResult() {
        return paymentResult;
    }

    public void setPaymentResult(PaymentResult paymentResult) {
        this.paymentResult = paymentResult;
    }
}

