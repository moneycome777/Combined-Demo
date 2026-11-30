package com.wallet.goldpay.auth;

/**
 * Business failure from the auth-code / token exchange.
 *
 * <p>The Alipay+ applyToken contract reports failures in the response body
 * ({@code result.resultStatus = "F"}) rather than as an HTTP error, so this
 * exception carries the documented result code that should be returned.</p>
 */
public class AuthException extends RuntimeException {

    private final String resultCode;

    public AuthException(String resultCode, String message) {
        super(message);
        this.resultCode = resultCode;
    }

    public String getResultCode() {
        return resultCode;
    }
}
