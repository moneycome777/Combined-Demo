package com.wallet.goldpay.model;

public class refundRequest {
    private String paymentRequestId;
    private String acquirerId;
    private String pspId;
    private String paymentId;
    private String refundRequestId;
    private RefundAmount refundAmount;   //Refund amount in merchant currency
    private RefundFromAmount refundFromAmount;  //Refund amount in MPP currency
    private RefundQuote refundQuote;
    private PromoInfo promoInfo;
    private SurchargeInfo surchargeInfo;

    public SurchargeInfo getSurchargeInfo() {
        return surchargeInfo;
    }

    public void setSurchargeInfo(SurchargeInfo surchargeInfo) {
        this.surchargeInfo = surchargeInfo;
    }

    public static class SurchargeInfo {
        private SurchargeAmount surchargeAmount;
        private SurchargeQuote surchargeQuote;

        public static class SurchargeQuote {
            private String quoteId;
            private String quoteCurrencyPair;
            private String quotePrice;

            public String getQuoteId() {
                return quoteId;
            }

            public void setQuoteId(String quoteId) {
                this.quoteId = quoteId;
            }

            public String getQuoteCurrencyPair() {
                return quoteCurrencyPair;
            }

            public void setQuoteCurrencyPair(String quoteCurrencyPair) {
                this.quoteCurrencyPair = quoteCurrencyPair;
            }

            public String getQuotePrice() {
                return quotePrice;
            }

            public void setQuotePrice(String quotePrice) {
                this.quotePrice = quotePrice;
            }
        }
        public SurchargeQuote getSurchargeQuote() {
            return surchargeQuote;
        }

        public void setSurchargeQuote(SurchargeQuote surchargeQuote) {
            this.surchargeQuote = surchargeQuote;
        }

        public static class SurchargeAmount {
            private String value;
            private String currency;

            public String getValue() {
                return value;
            }

            public void setValue(String value) {
                this.value = value;
            }

            public String getCurrency() {
                return currency;
            }

            public void setCurrency(String currency) {
                this.currency = currency;
            }
        }

        public SurchargeAmount getSurchargeAmount() {
            return surchargeAmount;
        }

        public void setSurchargeAmount(SurchargeAmount surchargeAmount) {
            this.surchargeAmount = surchargeAmount;
        }
    }

    public static class PromoInfo {
        private RefundPromoDetails promoDetails;

        public RefundPromoDetails getPromoDetails() {
            return promoDetails;
        }

        public void setPromoDetails(RefundPromoDetails promoDetails) {
            this.promoDetails = promoDetails;
        }
    
        public static class RefundPromoDetails {
            private String promoId;
            private String promoType;
            private String promoName;
            private RefundPromoAmount refundPromoAmount;

            public String getPromoId() {
                return promoId;
            }

            public void setPromoId(String promoId) {
                this.promoId = promoId;
            }

            public String getPromoType() {
                return promoType;
            }

            public void setPromoType(String promoType) {
                this.promoType = promoType;
            }

            public String getPromoName() {
                return promoName;
            }

            public void setPromoName(String promoName) {
                this.promoName = promoName;
            }

            public RefundPromoAmount getRefundPromoAmount() {
                return refundPromoAmount;
            }

            public void setRefundPromoAmount(RefundPromoAmount refundPromoAmount) {
                this.refundPromoAmount = refundPromoAmount;
            }

            public static class RefundPromoAmount {
                private String value;
                private String currency;

                public String getValue() {
                    return value;
                }

                public void setValue(String value) {
                    this.value = value;
                }

                public String getCurrency() {
                    return currency;
                }

                public void setCurrency(String currency) {
                    this.currency = currency;
                }
            }
        }
    }

    public PromoInfo getPromoInfo() {
        return promoInfo;
    }

    public void setPromoInfo(PromoInfo promoInfo) {
        this.promoInfo = promoInfo;
    }

    public RefundQuote getRefundQuote() {
        return refundQuote;
    }

    public void setRefundQuote(RefundQuote refundQuote) {
        this.refundQuote = refundQuote;
    }

    public static class RefundQuote {
        private String quoteId;
        private String quoteCurrencyPair;
        private String quotePrice;
        
        public String getQuoteId() {
            return quoteId;
        }

        public void setQuoteId(String quoteId) {
            this.quoteId = quoteId;
        }

        public String getQuoteCurrencyPair() {
            return quoteCurrencyPair;
        }

        public void setQuoteCurrencyPair(String quoteCurrencyPair) {
            this.quoteCurrencyPair = quoteCurrencyPair;
        }

        public String getQuotePrice() {
            return quotePrice;
        }

        public void setQuotePrice(String quotePrice) {
            this.quotePrice = quotePrice;
        }
    }

    
    public RefundFromAmount getRefundFromAmount() {
        return refundFromAmount;
    }

    public void setRefundFromAmount(RefundFromAmount refundFromAmount) {
        this.refundFromAmount = refundFromAmount;
    }

    public static class RefundFromAmount {
        private String value;
        private String currency;

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }
    }

    

    public RefundAmount getRefundAmount() {
        return refundAmount;
    }

    public void setRefundAmount(RefundAmount refundAmount) {
        this.refundAmount = refundAmount;
    }
    
    public static class RefundAmount {
        private String value;
        private String currency;

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }

        public String getCurrency() {
            return currency;
        }

        public void setCurrency(String currency) {
            this.currency = currency;
        }
    }

    public String getPaymentRequestId() {
        return paymentRequestId;
    }

    public void setPaymentRequestId(String paymentRequestId) {
        this.paymentRequestId = paymentRequestId;
    }

    public String getAcquirerId() {
        return acquirerId;
    }

    public void setAcquirerId(String acquirerId) {
        this.acquirerId = acquirerId;
    }

    public String getPspId() {
        return pspId;
    }

    public void setPspId(String pspId) {
        this.pspId = pspId;
    }

    public String getPaymentId() {
        return paymentId;
    }

    public void setPaymentId(String paymentId) {
        this.paymentId = paymentId;
    }

    public String getRefundRequestId() {
        return refundRequestId;
    }

    public void setRefundRequestId(String refundRequestId) {
        this.refundRequestId = refundRequestId;
    }
}
