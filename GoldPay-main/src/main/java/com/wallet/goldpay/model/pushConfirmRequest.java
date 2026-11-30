package com.wallet.goldpay.model;

import lombok.Data;

/**
 * Amount-page confirmation for push mode. {@code paymentId} is the id the MPP
 * generated during prepare; the amount is what the payer typed.
 */
@Data
public class pushConfirmRequest {
    private String paymentId;
    private String paymentRequestId;
    private String customerId;
    /** Amount the payer typed, in {@link #currency}. */
    private String amount;
    private String currency;
    /**
     * Optional amount in the wallet currency. Only needed when the payment
     * currency differs from the wallet currency and no quote is available.
     */
    private String payAmount;
}
