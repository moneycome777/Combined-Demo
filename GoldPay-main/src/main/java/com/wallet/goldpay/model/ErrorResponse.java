package com.wallet.goldpay.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Error body for the MPP's own demo endpoints (the scan / confirm flow used
 * by the GoldPay app and portal). Alipay+-facing endpoints return their
 * normal result envelope instead.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ErrorResponse {
    /** "ERROR" for unexpected failures, otherwise a resultCode such as CODE_NOT_SUPPORTED. */
    private String status;
    private String resultCode;
    private String message;

    public ErrorResponse() {
    }

    public ErrorResponse(String status, String message) {
        this.status = status;
        this.resultCode = status;
        this.message = message;
    }

    public ErrorResponse(String status, String resultCode, String message) {
        this.status = status;
        this.resultCode = resultCode;
        this.message = message;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getResultCode() {
        return resultCode;
    }

    public void setResultCode(String resultCode) {
        this.resultCode = resultCode;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }
}
