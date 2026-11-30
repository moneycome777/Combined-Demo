package com.wallet.goldpay.model;

public class refundResponse {
    private Result result;
    private String refundId;
    private String refundTime;

    public refundResponse(Result result, String refundId, String refundTime) {
        this.result = result;
        this.refundId = refundId;
        this.refundTime = refundTime;
    }

    public refundResponse(Result result) {
        this.result = result;
    }

    public String getRefundTime() {
        return refundTime;
    }

    public void setRefundTime(String refundTime) {
        this.refundTime = refundTime;
    }

    public String getRefundId() {
        return refundId;
    }

    public void setRefundId(String refundId) {
        this.refundId = refundId;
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
}
