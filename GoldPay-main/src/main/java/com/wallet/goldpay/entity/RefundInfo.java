package com.wallet.goldpay.entity;

import javax.persistence.*;

@Entity
@Table(name = "REFUND_INFO")
public class RefundInfo {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "REFUND_ID", nullable = false)
    private Long refundId;

    //@ManyToOne
    @JoinColumn(name = "ORIGINAL_TRANSACTION_ID", nullable = false)
    private String originalTransactionId;

    //@ManyToOne
    @JoinColumn(name = "USER_ID", nullable = false)
    private String userId;

    @Column(name = "ORIGINAL_PAYMENT_REQUEST_ID", length = 64, nullable = false)
    private String originalPaymentRequestId;

    @Column(name = "REFUND_REQUEST_ID", length = 64, nullable = false)
    private String refundRequestId;

    @Column(name = "REFUND_AMOUNT", nullable = false)
    private String refundAmount;            //merchant refund amount

    @Column(name = "REFUND_CURRENCY", length = 3, nullable = false)
    private String refundCurrency;          //merchant refund currency

    @Column(name = "REFUND_FROM_AMOUNT", nullable = false)
    private String refundFromAmount;        //MPP refund amount

    @Column(name = "REFUND_FROM_CURRENCY", length = 3, nullable = false)
    private String refundFromCurrency;      //MPP refund currency

    @Column(name = "REFUND_TIME", nullable = false)
    private String refundTime;

    @Column(name = "UPDATE_TIMESTAMP", nullable = false)
    private String updateTimestamp;

    @Column(name = "REFUND_STATUS", length = 20, nullable = false)
    private String refundStatus;

    @Column(name = "REFUND_DESCRIPTION", length = 256, nullable = true)
    private String refundDescription;

    @Column(name = "REFUND_PROMO_ID", length = 128, nullable = true)
    private String refundPromoId;

    @Column(name = "REFUND_PROMO_TYPE")
    private String refundPromoType;
    
    @Column(name = "REFUND_PROMO_AMOUNT")
    private String refundPromoAmount;

    @Column(name = "REFUND_PROMO_CURRENCY")
    private String refundPromoCurrency;

    @Column(name = "REFUND_PROMO_NAME")
    private String refundPromoName;

    @Column(name = "REFUND_SURCHARGE_AMOUNT")
    private String refundSurchargeAmount;

    @Column(name = "REFUND_SURCHARGE_CURRENCY")
    private String refundSurchargeCurrency;
    
    @Column(name = "REFUND_SURCHARGE_QUOTE_ID")
    private String refundSurchargeQuoteId;

    @Column(name = "REFUND_SURCHARGE_QUOTE_CURRENCY_PAIR")
    private String refundSurchargeQuoteCurrencyPair;
    
    @Column(name = "REFUND_SURCHARGE_QUOTE_PRICE")
    private String refundSurchargeQuotePrice;
    
    
    
    

    // Getters and setters
    public Long getRefundId() {
        return refundId;
    }

    public void setRefundId(Long refundId) {
        this.refundId = refundId;
    }

    public String getOriginalTransactionId() {
        return originalTransactionId;
    }

    public void setOriginalTransactionId(String originalTransactionId) {
        this.originalTransactionId = originalTransactionId;
    }

    public String getRefundRequestId() {
        return refundRequestId;
    }

    public void setRefundRequestId(String refundRequestId) {
        this.refundRequestId = refundRequestId;
    }

    public String getRefundFromAmount() {
        return refundFromAmount;
    }

    public void setRefundFromAmount(String refundFromAmount) {
        this.refundFromAmount = refundFromAmount;
    }

    public String getRefundFromCurrency() {
        return refundFromCurrency;
    }

    public void setRefundFromCurrency(String refundFromCurrency) {
        this.refundFromCurrency = refundFromCurrency;
    }

    public String getRefundTime() {
        return refundTime;
    }

    public void setRefundTime(String refundTime) {
        this.refundTime = refundTime;
    }

    public String getRefundStatus() {
        return refundStatus;
    }

    public void setRefundStatus(String refundStatus) {
        this.refundStatus = refundStatus;
    }

    public String getRefundDescription() {
        return refundDescription;
    }

    public void setRefundDescription(String refundDescription) {
        this.refundDescription = refundDescription;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getUpdateTimestamp() {
        return updateTimestamp;
    }

    public void setUpdateTimestamp(String updateTimestamp) {
        this.updateTimestamp = updateTimestamp;
    }

    public String getOriginalPaymentRequestId() {
        return originalPaymentRequestId;
    }

    public void setOriginalPaymentRequestId(String originalPaymentRequestId) {
        this.originalPaymentRequestId = originalPaymentRequestId;
    }

    public String getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(String refundAmount) {
        this.refundAmount = refundAmount;
    }

    public String getRefundCurrency() {
        return refundCurrency;
    }

    public void setRefundCurrency(String refundCurrency) {
        this.refundCurrency = refundCurrency;
    }

    public String getRefundSurchargeAmount() {
        return refundSurchargeAmount;
    }

    public void setRefundSurchargeAmount(String refundSurchargeAmount) {
        this.refundSurchargeAmount = refundSurchargeAmount;
    }

    public String getRefundSurchargeCurrency() {
        return refundSurchargeCurrency;
    }

    public void setRefundSurchargeCurrency(String refundSurchargeCurrency) {
        this.refundSurchargeCurrency = refundSurchargeCurrency;
    }

    public String getRefundSurchargeQuoteId() {
        return refundSurchargeQuoteId;
    }

    public void setRefundSurchargeQuoteId(String refundSurchargeQuoteId) {
        this.refundSurchargeQuoteId = refundSurchargeQuoteId;
    }

    public String getRefundSurchargeQuoteCurrencyPair() {
        return refundSurchargeQuoteCurrencyPair;
    }

    public void setRefundSurchargeQuoteCurrencyPair(String refundSurchargeQuoteCurrencyPair) {
        this.refundSurchargeQuoteCurrencyPair = refundSurchargeQuoteCurrencyPair;
    }

    public String getRefundSurchargeQuotePrice() {
        return refundSurchargeQuotePrice;
    }

    public void setRefundSurchargeQuotePrice(String refundSurchargeQuotePrice) {
        this.refundSurchargeQuotePrice = refundSurchargeQuotePrice;
    }

    public String getRefundPromoId() {
        return refundPromoId;
    }

    public void setRefundPromoId(String refundPromoId) {
        this.refundPromoId = refundPromoId;
    }

    public String getRefundPromoType() {
        return refundPromoType;
    }

    public void setRefundPromoType(String refundPromoType) {
        this.refundPromoType = refundPromoType;
    }

    public String getRefundPromoAmount() {
        return refundPromoAmount;
    }

    public void setRefundPromoAmount(String refundPromoAmount) {
        this.refundPromoAmount = refundPromoAmount;
    }

    public String getRefundPromoCurrency() {
        return refundPromoCurrency;
    }

    public void setRefundPromoCurrency(String refundPromoCurrency) {
        this.refundPromoCurrency = refundPromoCurrency;
    }

    public String getRefundPromoName() {
        return refundPromoName;
    }

    public void setRefundPromoName(String refundPromoName) {
        this.refundPromoName = refundPromoName;
    }
} 