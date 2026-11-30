package com.wallet.goldpay.model;

public class notifyResponse {
    public Result result;

    public class Result {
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

    public Result getResult() {
        return result;
    }

    public void setResult(Result result) {
        this.result = result;
    }
}
