package com.wallet.goldpay.model;

import java.util.List;
import com.wallet.goldpay.model.PaymentCodeRequest.Env;

public class payRequest {
    private String paymentRequestId;
    private String acquirerId;
    private String pspId;
    private Order order;
    private String paymentExpiryTime;
    private PaymentAmount paymentAmount;
    private PayToAmount payToAmount;
    private PaymentQuote paymentQuote;
    private SurchargeInfo surchargeInfo;
    private PaymentMethod paymentMethod;
    private PaymentFactor paymentFactor;
    private PaymentPromoInfo paymentPromoInfo;

    public static class Order {
        private String referenceOrderId;
        private String orderDescription;
        private String shippingPhoneNo;
        private OrderAmount orderAmount;
        private Merchant merchant;
        private List<Goods> goods;
        private ShippingAddress shippingAddress;
        private ShippingName shippingName;
        private Buyer buyer;
        private Env env;
        private Store store;
        
        public Store getStore() {
            return store;
        }

        public void setStore(Store store) {
            this.store = store;
        }

        public static class Store {
            private String referenceStoreId;
            private String storeDisplayName;
            private String storeMCC;
            private String storeName;
            private String storeTerminalId;
            private StoreAddress storeAddress;
            
            public StoreAddress getStoreAddress() {
                return storeAddress;
            }

            public void setStoreAddress(StoreAddress storeAddress) {
                this.storeAddress = storeAddress;
            }

            public static class StoreAddress {
                private String region;
                private String city;
                private String address1;
                private String address2;
                private String state;
                private String zipCode;

                public String getRegion() {
                    return region;
                }

                public void setRegion(String region) {
                    this.region = region;
                }
                
                public String getCity() {
                    return city;
                }

                public void setCity(String city) {
                    this.city = city;
                }

                public String getAddress1() {
                    return address1;
                }

                public void setAddress1(String address1) {
                    this.address1 = address1;
                }

                public String getAddress2() {
                    return address2;
                }

                public void setAddress2(String address2) {
                    this.address2 = address2;
                }

                public String getState() {
                    return state;
                }

                public void setState(String state) {
                    this.state = state;
                }

                public String getZipCode() {
                    return zipCode;
                }

                public void setZipCode(String zipCode) {
                    this.zipCode = zipCode;
                }
            }

            public String getReferenceStoreId() {
                return referenceStoreId;
            }

            public void setReferenceStoreId(String referenceStoreId) {
                this.referenceStoreId = referenceStoreId;
            }

            public String getStoreDisplayName() {
                return storeDisplayName;
            }

            public void setStoreDisplayName(String storeDisplayName) {
                this.storeDisplayName = storeDisplayName;
            }

            public String getStoreMCC() {
                return storeMCC;
            }

            public void setStoreMCC(String storeMCC) {
                this.storeMCC = storeMCC;
            }

            public String getStoreName() {
                return storeName;
            }

            public void setStoreName(String storeName) {
                this.storeName = storeName;
            }

            public String getStoreTerminalId() {
                return storeTerminalId;
            }

            public void setStoreTerminalId(String storeTerminalId) {
                this.storeTerminalId = storeTerminalId;
            }
            
        }

        private String shippingCarrier;

        public String getShippingPhoneNo() {
            return shippingPhoneNo;
        }

        public void setShippingPhoneNo(String shippingPhoneNo) {
            this.shippingPhoneNo = shippingPhoneNo;
        }

        public ShippingName getShippingName() {
            return shippingName;
        }

        public void setShippingName(ShippingName shippingName) {
            this.shippingName = shippingName;
        }

        public static class ShippingName {
            private String fullName;
            private String firstName;
            private String lastName;
            private String middleName;

            public String getFullName() {
                return fullName;
            }

            public void setFullName(String fullName) {
                this.fullName = fullName;
            }

            public String getFirstName() {
                return firstName;
            }

            public void setFirstName(String firstName) {
                this.firstName = firstName;
            }

            public String getLastName() {
                return lastName;
            }

            public void setLastName(String lastName) {
                this.lastName = lastName;
            }

            public String getMiddleName() {
                return middleName;
            }

            public void setMiddleName(String middleName) {
                this.middleName = middleName;
            }
        }


        public String getShippingCarrier() {
            return shippingCarrier;
        }

        public void setShippingCarrier(String shippingCarrier) {
            this.shippingCarrier = shippingCarrier;
        }

        public Env getEnv() {
            return env;
        }

        public void setEnv(Env env) {
            this.env = env;
        }

        public static class Env {
            private String cookieId;
            private String clientIp;
            private String deviceTokenId;
            private String osType;
            private String terminalType;
            private String userAgent;

            public String getClientIp() {
                return clientIp;
            }

            public void setClientIp(String clientIp) {
                this.clientIp = clientIp;
            }

            public String getDeviceTokenId() {
                return deviceTokenId;
            }

            public void setDeviceTokenId(String deviceTokenId) {
                this.deviceTokenId = deviceTokenId;
            }

            public String getOsType() {
                return osType;
            }

            public void setOsType(String osType) {
                this.osType = osType;
            }

            public String getTerminalType() {
                return terminalType;
            }

            public void setTerminalType(String terminalType) {
                this.terminalType = terminalType;
            }

            public String getUserAgent() {
                return userAgent;
            }

            public void setUserAgent(String userAgent) {
                this.userAgent = userAgent;
            }

            public String getCookieId() {
                return cookieId;
            }

            public void setCookieId(String cookieId) {
                this.cookieId = cookieId;
            }
        }

        public OrderAmount getOrderAmount() {
        return orderAmount;
    }

        public void setOrderAmount(OrderAmount orderAmount) {
        this.orderAmount = orderAmount;
    }

        public Merchant getMerchant() {
            return merchant;
        }

        public void setMerchant(Merchant merchant) {
            this.merchant = merchant;
        }

        public List<Goods> getGoods() {
            return goods;
        }

        public void setGoods(List<Goods> goods) {
            this.goods = goods;
        }

        public ShippingAddress getShippingAddress() {
            return shippingAddress;
        }

        public void setShippingAddress(ShippingAddress shippingAddress) {
            this.shippingAddress = shippingAddress;
        }

        public Buyer getBuyer() {
            return buyer;
        }

        public void setBuyer(Buyer buyer) {
            this.buyer = buyer;
        }

        public static class Buyer {
            private String referenceBuyerId;
            private BuyerName buyerName;
            private String buyerEmail;
            private String buyerPhoneNo;

            public String getReferenceBuyerId() {
                return referenceBuyerId;
            }

            public void setReferenceBuyerId(String referenceBuyerId) {
                this.referenceBuyerId = referenceBuyerId;
            }

            public String getBuyerEmail() {
                return buyerEmail;
            }

            public void setBuyerEmail(String buyerEmail) {
                this.buyerEmail = buyerEmail;
            }

            public String getBuyerPhoneNo() {
                return buyerPhoneNo;
            }

            public void setBuyerPhoneNo(String buyerPhoneNo) {
                this.buyerPhoneNo = buyerPhoneNo;
            }

            public BuyerName getBuyerName() {
                return buyerName;
            }

            public void setBuyerName(BuyerName buyerName) {
                this.buyerName = buyerName;
            }

            public static class BuyerName {
                private String fullName;
                private String firstName;
                private String lastName;
                private String middleName;
                
                public String getFirstName() {
                    return firstName;
                }

                public void setFirstName(String firstName) {
                    this.firstName = firstName;
                }

                public String getLastName() {
                    return lastName;
                }

                public void setLastName(String lastName) {
                    this.lastName = lastName;
                }

                public String getMiddleName() {
                    return middleName;
                }

                public void setMiddleName(String middleName) {
                    this.middleName = middleName;
                }
                
                public String getFullName() {
                    return fullName;
                }

                public void setFullName(String fullName) {
                    this.fullName = fullName;
                }
            }
        }

        public static class ShippingAddress {
            private String address1;
            private String address2;
            private String city;
            private String region;
            private String state;
            private String zipCode;

            public static class ShippingName {
                private String fullName;
                private String firstName;
                private String lastName;
                private String middleName;

                public String getFirstName() {
                    return firstName;
                }

                public void setFirstName(String firstName) {
                    this.firstName = firstName;
                }

                public String getLastName() {
                    return lastName;
                }

                public void setLastName(String lastName) {
                    this.lastName = lastName;
                }

                public String getMiddleName() {
                    return middleName;
                }

                public void setMiddleName(String middleName) {
                    this.middleName = middleName;
                }

                public String getFullName() {
                    return fullName;
                }

                public void setFullName(String fullName) {
                    this.fullName = fullName;
                }
            }

            public String getAddress1() {
                return address1;
            }

            public void setAddress1(String address1) {
                this.address1 = address1;
            }

            public String getAddress2() {
                return address2;
            }

            public void setAddress2(String address2) {
                this.address2 = address2;
            }

            public String getCity() {
                return city;
            }

            public void setCity(String city) {
                this.city = city;
            }

            public String getState() {
                return state;
            }

            public void setState(String state) {
                this.state = state;
            }

            public String getZipCode() {
                return zipCode;
            }

            public void setZipCode(String zipCode) {
                this.zipCode = zipCode;
            }

            public String getRegion() {
                return region;
            }

            public void setRegion(String region) {
                this.region = region;
            }
        }

        public static class Goods {
            private String referenceGoodsId;
            private String goodsName;
            private String goodsBrand;
            private String goodsCategory;
            private String goodsQuantity;
            private GoodsUnitAmount goodsUnitAmount;

            public String getGoodsQuantity() {
                return goodsQuantity;
            }

            public void setGoodsQuantity(String goodsQuantity) {
                this.goodsQuantity = goodsQuantity;
            }
            
            public String getGoodsBrand() {
                return goodsBrand;
            }

            public void setGoodsBrand(String goodsBrand) {
                this.goodsBrand = goodsBrand;
            }

            public String getGoodsCategory() {
                return goodsCategory;
            }

            public void setGoodsCategory(String goodsCategory) {
                this.goodsCategory = goodsCategory;
            }

            public String getReferenceGoodsId() {
                return referenceGoodsId;
            }

            public void setReferenceGoodsId(String referenceGoodsId) {
                this.referenceGoodsId = referenceGoodsId;
            }
            
            public String getGoodsName() {
                return goodsName;
            }

            public void setGoodsName(String goodsName) {
                this.goodsName = goodsName;
            }

                    public GoodsUnitAmount getGoodsUnitAmount() {
                return goodsUnitAmount;
            }

                    public void setGoodsUnitAmount(GoodsUnitAmount goodsUnitAmount) {
                this.goodsUnitAmount = goodsUnitAmount;
            }

            public static class GoodsUnitAmount {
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

        public static class OrderAmount {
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

        public static class Merchant {
            private String referenceMerchantId;
            private String merchantMCC;
            private String merchantName;
            private String merchantDisplayName;
            private MerchantAddress merchantAddress;
            private Store store;
            
            public MerchantAddress getMerchantAddress() {
                return merchantAddress;
            }

            public void setMerchantAddress(MerchantAddress merchantAddress) {
                this.merchantAddress = merchantAddress;
            }

            public Store getStore() {
                return store;
            }

            public void setStore(Store store) {
                this.store = store;
            }
    
            public static class Store {
                private String referenceStoreId;
                private String storeName;
                private String storeMCC;
                private String storeDisplayName;
                private String storeTerminalId;
                private StoreAddress storeAddress;

                public String getStoreTerminalId() {
                    return storeTerminalId;
                }

                public void setStoreTerminalId(String storeTerminalId) {
                    this.storeTerminalId = storeTerminalId;
                }

                public String getStoreDisplayName() {
                    return storeDisplayName;
                }

                public void setStoreDisplayName(String storeDisplayName) {
                    this.storeDisplayName = storeDisplayName;
                }

                public StoreAddress getStoreAddress() {
                    return storeAddress;
                }

                public void setStoreAddress(StoreAddress storeAddress) {
                    this.storeAddress = storeAddress;
                }

                public static class StoreAddress {
                    private String region;
                    private String city;
                    private String address1;
                    private String address2;
                    private String state;
                    private String zipCode;

                    public String getAddress1() {
                        return address1;
                    }

                    public void setAddress1(String address1) {
                        this.address1 = address1;
                    }

                    public String getAddress2() {
                        return address2;
                    }

                    public void setAddress2(String address2) {
                        this.address2 = address2;
                    }

                    public String getState() {
                        return state;
                    }

                    public void setState(String state) {
                        this.state = state;
                    }

                    public String getZipCode() {
                        return zipCode;
                    }

                    public void setZipCode(String zipCode) {
                        this.zipCode = zipCode;
                    }

                    public String getRegion() {
                        return region;
                    }

                    public void setRegion(String region) {
                        this.region = region;
                    }

                    public String getCity() {
                        return city;
                    }

                    public void setCity(String city) {
                        this.city = city;
                    }
                }

                public String getReferenceStoreId() {
                    return referenceStoreId;
                }
    
                public void setReferenceStoreId(String referenceStoreId) {
                    this.referenceStoreId = referenceStoreId;
                }
    
                public String getStoreName() {
                    return storeName;
                }
    
                public void setStoreName(String storeName) {
                    this.storeName = storeName;
                }
    
                public String getStoreMCC() {
                    return storeMCC;
                }
    
                public void setStoreMCC(String storeMCC) {
                    this.storeMCC = storeMCC;
                }
            }
    
            public static class MerchantAddress {
                private String region;
                private String city;
                private String address1;
                private String address2;
                private String state;
                private String zipCode;

                public String getAddress1() {
                    return address1;
                }

                public void setAddress1(String address1) {
                    this.address1 = address1;
                }

                public String getAddress2() {
                    return address2;
                }

                public void setAddress2(String address2) {
                    this.address2 = address2;
                }

                public String getState() {
                    return state;
                }

                public void setState(String state) {
                    this.state = state;
                }

                public String getZipCode() {
                    return zipCode;
                }

                public void setZipCode(String zipCode) {
                    this.zipCode = zipCode;
                }
                public String getRegion() {
                    return region;
                }
    
                public void setRegion(String region) {
                    this.region = region;
                }
    
                public String getCity() {
                    return city;
                }
    
                public void setCity(String city) {
                    this.city = city;
                }
            }
    
            public String getReferenceMerchantId() {
                return referenceMerchantId;
            }
    
            public void setReferenceMerchantId(String referenceMerchantId) {
                this.referenceMerchantId = referenceMerchantId;
            }
    
            public String getMerchantMCC() {
                return merchantMCC;
            }
    
            public void setMerchantMCC(String merchantMCC) {
                this.merchantMCC = merchantMCC;
            }
    
            public String getMerchantName() {
                return merchantName;
            }
    
            public void setMerchantName(String merchantName) {
                this.merchantName = merchantName;
            }
    
            public String getMerchantDisplayName() {
                return merchantDisplayName;
            }
    
            public void setMerchantDisplayName(String merchantDisplayName) {
                this.merchantDisplayName = merchantDisplayName;
            }
        }

        public String getReferenceOrderId() {
            return referenceOrderId;
        }

        public void setReferenceOrderId(String referenceOrderId) {
            this.referenceOrderId = referenceOrderId;
        }

        public String getOrderDescription() {
            return orderDescription;
        }

        public void setOrderDescription(String orderDescription) {
            this.orderDescription = orderDescription;
        }
    }

    public static class OrderAmount {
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

    public static class PaymentAmount {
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

    public static class PaymentMethod {
        private String paymentMethodType;
        private String paymentMethodId;
        private String customerId;
        private PaymentMethodMetaData paymentMethodMetaData;

        public PaymentMethodMetaData getPaymentMethodMetaData() {
            return paymentMethodMetaData;
        }

        public void setPaymentMethodMetaData(PaymentMethodMetaData paymentMethodMetaData) {
            this.paymentMethodMetaData = paymentMethodMetaData;
        }

        public static class PaymentMethodMetaData {
            private String authClientId;
            private String paymentCodeRegion;
            private String userLoginId;
            private String userLoginIdType;

            public String getAuthClientId() {
                return authClientId;
            }

            public void setAuthClientId(String authClientId) {
                this.authClientId = authClientId;
            }

            public String getPaymentCodeRegion() {
                return paymentCodeRegion;
            }

            public void setPaymentCodeRegion(String paymentCodeRegion) {
                this.paymentCodeRegion = paymentCodeRegion;
            }

            public String getUserLoginId() {
                return userLoginId;
            }

            public void setUserLoginId(String userLoginId) {
                this.userLoginId = userLoginId;
            }

            public String getUserLoginIdType() {
                return userLoginIdType;
            }

            public void setUserLoginIdType(String userLoginIdType) {
                this.userLoginIdType = userLoginIdType;
            }
        }


    public String getPaymentMethodType() {
        return paymentMethodType;
    }

    public void setPaymentMethodType(String paymentMethodType) {
        this.paymentMethodType = paymentMethodType;
    }

    public String getPaymentMethodId() {
        return paymentMethodId;
    }

        public String getCustomerId() {
            return customerId;
        }

        public void setCustomerId(String customerId) {
            this.customerId = customerId;
        }
    }

    public static class PayToAmount {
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

    public static class PaymentQuote {
        private String quoteId;
        private String quoteCurrencyPair;
        private String quotePrice;
        private String quoteExpiryTime;
        private String quoteStartTime;

        public String getQuoteStartTime() {
            return quoteStartTime;
        }

        public void setQuoteStartTime(String quoteStartTime) {
            this.quoteStartTime = quoteStartTime;
        }

        public String getQuoteExpiryTime() {
            return quoteExpiryTime;
        }

        public void setQuoteExpiryTime(String quoteExpiryTime) {
            this.quoteExpiryTime = quoteExpiryTime;
        }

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

    public static class SurchargeInfo {
        private SurchargeAmount surchargeAmount;
        private SurchargeQuote surchargeQuote;

        public SurchargeAmount getSurchargeAmount() {
            return surchargeAmount;
        }

        public void setSurchargeAmount(SurchargeAmount surchargeAmount) {
            this.surchargeAmount = surchargeAmount;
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
    }

    public static class PaymentFactor {
        private String isInStorePayment;
        private String inStorePaymentScenario;
        private String needSurcharge;
        private String isPaymentEvaluation;
        private String isCashierPayment;
        private String isAgreementPayment;

        public String getIsInStorePayment() {
            return isInStorePayment;
        }

        public void setIsInStorePayment(String isInStorePayment) {
            this.isInStorePayment = isInStorePayment;
        }

        public String getInStorePaymentScenario() {
            return inStorePaymentScenario;
        }

        public void setInStorePaymentScenario(String inStorePaymentScenario) {
            this.inStorePaymentScenario = inStorePaymentScenario;
        }

        public String getNeedSurcharge() {
            return needSurcharge;
        }

        public void setNeedSurcharge(String needSurcharge) {
            this.needSurcharge = needSurcharge;
        }

        public String getIsPaymentEvaluation() {
            return isPaymentEvaluation;
        }

        public void setIsPaymentEvaluation(String isPaymentEvaluation) {
            this.isPaymentEvaluation = isPaymentEvaluation;
        }

        public String getIsCashierPayment() {
            return isCashierPayment;
        }

        public void setIsCashierPayment(String isCashierPayment) {
            this.isCashierPayment = isCashierPayment;
        }

        public String getIsAgreementPayment() {
            return isAgreementPayment;
        }

        public void setIsAgreementPayment(String isAgreementPayment) {
            this.isAgreementPayment = isAgreementPayment;
        }
    }

    public static class PaymentPromoInfo {
        private List<PaymentPromoDetails> paymentPromoDetails;

        public List<PaymentPromoDetails> getPaymentPromoDetails() {
            return paymentPromoDetails;
        }

        public void setPaymentPromoDetails(List<PaymentPromoDetails> paymentPromoDetails) {
            this.paymentPromoDetails = paymentPromoDetails;
        }

        public static class PaymentPromoDetails {
            private String promoId;
            private String promoType;
            private String promoName;
            private SavingsAmount savingsAmount;

            public SavingsAmount getSavingsAmount() {
                return savingsAmount;
            }

            public void setSavingsAmount(SavingsAmount savingsAmount) {
                this.savingsAmount = savingsAmount;
            }

            public static class SavingsAmount {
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
        }
    }

    //getters and setters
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

    public String getPaymentExpiryTime() {
        return paymentExpiryTime;
    }

    public void setPaymentExpiryTime(String paymentExpiryTime) {
        this.paymentExpiryTime = paymentExpiryTime;
    }

    public PaymentAmount getPaymentAmount() {
        return paymentAmount;
    }

    public void setPaymentAmount(PaymentAmount paymentAmount) {
        this.paymentAmount = paymentAmount;
    }

    public Order getOrder() {
        return order;
    }

    public void setOrder(Order order) {
        this.order = order;
    }

    public PaymentMethod getPaymentMethod() {
        return paymentMethod;
    }

    public void setPaymentMethod(PaymentMethod paymentMethod) {
        this.paymentMethod = paymentMethod;
    }

    public SurchargeInfo getSurchargeInfo() {
        return surchargeInfo;
    }

    public void setSurchargeInfo(SurchargeInfo surchargeInfo) {
        this.surchargeInfo = surchargeInfo;
    }

    public PayToAmount getPayToAmount() {
        return payToAmount;
    }

    public void setPayToAmount(PayToAmount payToAmount) {
        this.payToAmount = payToAmount;
    }

    public PaymentQuote getPaymentQuote() {
        return paymentQuote;
    }

    public void setPaymentQuote(PaymentQuote paymentQuote) {
        this.paymentQuote = paymentQuote;
    }

    public PaymentFactor getPaymentFactor() {
        return paymentFactor;
    }

    public void setPaymentFactor(PaymentFactor paymentFactor) {
        this.paymentFactor = paymentFactor;
    }

    public PaymentPromoInfo getPaymentPromoInfo() {
        return paymentPromoInfo;
    }

    public void setPaymentPromoInfo(PaymentPromoInfo paymentPromoInfo) {
        this.paymentPromoInfo = paymentPromoInfo;
    }
}
