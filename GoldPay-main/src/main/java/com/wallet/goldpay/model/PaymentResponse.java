/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/

package com.wallet.goldpay.model;

import lombok.Data;
import java.util.Map;

@Data
public class PaymentResponse {
    private String status;
    private String message;
    private String transactionId;
    private String merchantName;
    private String orderAmount;
    private String exchangeRate;
    private String alipayDiscount;
    private String totalToPay;
    private String paymentRequestId;
    private Map<String, Object> acDecodeConfig;
    private String redirectUrl;
    private String userAgent;
    private String sdkActionPayload;
    /** Alipay+ code family (ORDER_CODE, STORE_CODE, ...) for the scanned/handled code. */
    private String codeType;
    /** Alipay+ result envelope, set when HANDLE_BY_SDK carries an error (for example a daily limit). */
    private String resultStatus;
    private String resultCode;
    private String resultMessage;

    // ---- push mode -------------------------------------------------------
    /** PULL or PUSH, so the app can label the screen it is about to show. */
    private String mode;
    /** MPP-generated paymentId sent to Alipay+ in pushPayment. */
    private String pushPaymentId;
    /** Structured amounts for the amount-input page (the string fields above are display-only). */
    private String orderAmountValue;
    private String orderCurrency;
    private String paymentAmountValue;
    private String paymentCurrency;
    private String payToAmountValue;
    private String payToCurrency;
    private String minAmountValue;
    private String minAmountCurrency;
    private String maxAmountValue;
    private String maxAmountCurrency;
    private String paymentExpiryTime;
    /** True when the merchant code carries no fixed amount, so the payer must type one. */
    private boolean amountEditable;

    public PaymentResponse() {
    }

    public PaymentResponse(String status, String message, String transactionId, String merchantName, String orderAmount, String exchangeRate, String alipayDiscount, String totalToPay, String paymentRequestId) {
        this.status = status;
        this.message = message;
        this.transactionId = transactionId;
        this.merchantName = merchantName;
        this.orderAmount = orderAmount;
        this.exchangeRate = exchangeRate;
        this.alipayDiscount = alipayDiscount;
        this.totalToPay = totalToPay;
        this.paymentRequestId = paymentRequestId;
    }

    public PaymentResponse(String status, String message, String transactionId, String merchantName, String orderAmount, String exchangeRate, String alipayDiscount, String totalToPay, String paymentRequestId, Map<String, Object> acDecodeConfig, String redirectUrl, String userAgent) {
        this.status = status;
        this.message = message;
        this.transactionId = transactionId;
        this.merchantName = merchantName;
        this.orderAmount = orderAmount;
        this.exchangeRate = exchangeRate;
        this.alipayDiscount = alipayDiscount;
        this.totalToPay = totalToPay;
        this.paymentRequestId = paymentRequestId;
        this.acDecodeConfig = acDecodeConfig;
        this.redirectUrl = redirectUrl;
        this.userAgent = userAgent;
    }
}