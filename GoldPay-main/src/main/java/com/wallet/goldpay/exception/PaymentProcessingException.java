package com.wallet.goldpay.exception;

/**
 * Expected, user-facing failure in the payment flow.
 *
 * <p>The {@code resultCode} is an Alipay+-style code (for example
 * {@code CODE_NOT_SUPPORTED}) that the client portals can display and that
 * makes the reason visible in the API inspector. Anything else (NPEs, IO
 * errors) should stay a plain RuntimeException so it is clearly a bug.
 */
public class PaymentProcessingException extends RuntimeException {

    private final String resultCode;

    public PaymentProcessingException(String message) {
        this("PROCESS_FAIL", message);
    }

    public PaymentProcessingException(String resultCode, String message) {
        super(message);
        this.resultCode = resultCode;
    }

    public PaymentProcessingException(String resultCode, String message, Throwable cause) {
        super(message, cause);
        this.resultCode = resultCode;
    }

    public String getResultCode() {
        return resultCode;
    }
}
