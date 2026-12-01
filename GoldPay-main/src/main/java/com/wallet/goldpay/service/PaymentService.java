/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/

package com.wallet.goldpay.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import javax.persistence.EntityManager;
import javax.persistence.Query;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;
import org.springframework.beans.factory.annotation.Value;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.goldpay.entity.RefundInfo;
import com.wallet.goldpay.entity.TransactionInfo;
import com.wallet.goldpay.entity.UserInfo;
import com.wallet.goldpay.event.PaymentCompletedEvent;
import com.wallet.goldpay.exception.PaymentProcessingException;
import com.wallet.goldpay.model.PaymentResponse;
import com.wallet.goldpay.model.QRCodeRequest;
import com.wallet.goldpay.model.QRCodeResponse;
import com.wallet.goldpay.model.QRCodeResponse.ActionForm;
import com.wallet.goldpay.model.QRPayResponse;
import com.wallet.goldpay.model.cancelRequest;
import com.wallet.goldpay.model.cancelResponse;
import com.wallet.goldpay.model.notifyRequest;
import com.wallet.goldpay.model.notifyResponse;
import com.wallet.goldpay.model.payRequest;
import com.wallet.goldpay.model.payResponse;
import com.wallet.goldpay.model.refundRequest;
import com.wallet.goldpay.model.refundResponse;
import com.wallet.goldpay.portal.DemoSettings;
import com.wallet.goldpay.repository.RefundRepository;
import com.wallet.goldpay.repository.TransactionRepository;
import com.wallet.goldpay.repository.UserRepository;
import com.wallet.goldpay.sdk.AlipayPlusSDK;
import com.wallet.goldpay.utils.SignatureUtils;

import sdk.code.model.request.CodeIdentificationRequest;
import sdk.code.model.result.CodeIdentificationResult;
import sdk.code.service.impl.CodeIdentificationServiceImpl;

@Service
public class PaymentService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentService.class);
    private static final int MAX_REFUND_DAYS = 366;
    private static final int MAX_NOTIFY_ATTEMPTS = 3;
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00"));
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final ApplicationEventPublisher eventPublisher;

    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final RefundRepository refundRepository;
    private final EntityManager entityManager;
    private final SignatureUtils signatureUtils;
    private final AlipayPlusSDK sdk;
    private final RestTemplate restTemplate;
    private final String clientId;
    private final String apiUrl;
    private final DemoSettings demoSettings;

    @Autowired
    public PaymentService(
            TransactionRepository transactionRepository,
            UserRepository userRepository,
            RefundRepository refundRepository,
            EntityManager entityManager,
            SignatureUtils signatureUtils,
            AlipayPlusSDK sdk,
            ApplicationEventPublisher eventPublisher,
            RestTemplate restTemplate,
            DemoSettings demoSettings,
            @Value("${alipay.client.id}") String clientId,
            @Value("${alipay.api.url}") String apiUrl) {
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.refundRepository = refundRepository;
        this.entityManager = entityManager;
        this.signatureUtils = signatureUtils;
        this.sdk = sdk;
        this.eventPublisher = eventPublisher;
        this.restTemplate = restTemplate;
        this.demoSettings = demoSettings;
        this.clientId = clientId;
        this.apiUrl = apiUrl;
    }

    /**
     * One concise line per query. The full result set is only rendered at
     * DEBUG because it contains balances and KYC details.
     */
    public void logQueryResults(String query, Object[] params, int resultCount, List<?> result) {
        logger.debug("Query [{}] params={} rows={}", query, params == null ? "-" : java.util.Arrays.toString(params), resultCount);
        if (logger.isDebugEnabled() && result != null && !result.isEmpty()) {
            try {
                logger.debug("Query result: {}", objectMapper.writeValueAsString(result));
            } catch (Exception e) {
                logger.debug("Query result (unserializable): {}", result);
            }
        }
    }

    private void logInsertOperation(TransactionInfo transaction) {
        logger.info("Inserting transaction: paymentRequestId={} userId={} status={} orderAmount={} {} payToAmount={} {}",
                transaction.getPaymentRequestId(),
                transaction.getUserId(),
                transaction.getTransactionStatus(),
                transaction.getOrderAmount(),
                transaction.getOrderCurrency(),
                transaction.getPayToAmount(),
                transaction.getPayToAmountCurrency());
    }

    private void logInsertRefundOperation(RefundInfo refund) {
        logger.info("Inserting refund: refundRequestId={} originalPaymentRequestId={} userId={} amount={} {} from={} {}",
                refund.getRefundRequestId(),
                refund.getOriginalPaymentRequestId(),
                refund.getUserId(),
                refund.getRefundAmount(),
                refund.getRefundCurrency(),
                refund.getRefundFromAmount(),
                refund.getRefundFromCurrency());
    }

    @Transactional
    public payResponse processPayment(payRequest request) {
        try {
            logger.info("Raw Payment Request: " + objectMapper.writeValueAsString(request));

            logger.info("Processing payment for order: " + request.getOrder().getReferenceOrderId());

            // Check if transaction already exists
            String checkTransactionQuery = "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId";
            Query query = entityManager.createQuery(checkTransactionQuery);
            query.setParameter("paymentRequestId", request.getPaymentRequestId());
            List<TransactionInfo> existingTransactions = query.getResultList();
            logQueryResults(checkTransactionQuery, new Object[]{request.getPaymentRequestId()}, existingTransactions.size(), existingTransactions);

            if (!existingTransactions.isEmpty()) {
                if(existingTransactions.get(0).getTransactionStatus().equals("CANCELLED")) {
                    return new payResponse(
                        new payResponse.Result("ORDER_IS_CLOSED", "F", "Order is closed"),
                        existingTransactions.get(0).getTransactionId().toString()
                    );
                }

                logger.info("Transaction already exists for order: " + request.getPaymentRequestId());
                return new payResponse(
                    new payResponse.Result(existingTransactions.get(0).getTransactionStatus(), existingTransactions.get(0).getTransactionStatus().equals("SUCCESS") ? "S" : "F", existingTransactions.get(0).getPaymentDescription()),
                    existingTransactions.get(0).getTransactionId().toString(),
                    existingTransactions.get(0).getInitialTransactionDate(),
                    existingTransactions.get(0).getUserId()
                );
            }

            // Without a payment method there is nobody to debit; fail early
            // instead of throwing an NPE halfway through the flow.
            if (request.getPaymentMethod() == null
                    || request.getPaymentMethod().getCustomerId() == null
                    || request.getPaymentMethod().getCustomerId().trim().isEmpty()) {
                logger.warn("Rejecting payment {}: paymentMethod.customerId is missing", request.getPaymentRequestId());
                return new payResponse(
                    new payResponse.Result("PARAM_ILLEGAL", "F", "paymentMethod.customerId is required")
                );
            }

            // Create new transaction
            TransactionInfo transaction = new TransactionInfo();

            transaction.setPaymentRequestId(request.getPaymentRequestId());

            // Set initial transaction date
            transaction.setInitialTransactionDate(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
            transaction.setUpdateTimestamp(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
            // Set other transaction details
            transaction.setReferenceOrderId(request.getOrder().getReferenceOrderId());
            transaction.setOrderDescription(request.getOrder().getOrderDescription());
            transaction.setOrderAmount(request.getOrder().getOrderAmount() != null ? request.getOrder().getOrderAmount().getValue() : "0");
            transaction.setOrderCurrency(request.getOrder().getOrderAmount() != null ? request.getOrder().getOrderAmount().getCurrency() : "");

            // Merchant details
            if(request.getOrder().getMerchant() != null) {
                transaction.setReferenceMerchantId(request.getOrder().getMerchant().getReferenceMerchantId());
                transaction.setMerchantMcc(request.getOrder().getMerchant().getMerchantMCC());
                transaction.setMerchantName(request.getOrder().getMerchant().getMerchantName());
                transaction.setMerchantDisplayName(request.getOrder().getMerchant().getMerchantDisplayName());
                
                if(request.getOrder().getMerchant().getMerchantAddress() != null) {
                    transaction.setMerchantRegion(request.getOrder().getMerchant().getMerchantAddress().getRegion());
                    transaction.setMerchantCity(request.getOrder().getMerchant().getMerchantAddress().getCity());
                }
                
                if(request.getOrder().getMerchant().getStore() != null) {
                    transaction.setReferenceStoreId(request.getOrder().getMerchant().getStore().getReferenceStoreId());
                    transaction.setStoreName(request.getOrder().getMerchant().getStore().getStoreName());
                    transaction.setStoreMcc(request.getOrder().getMerchant().getStore().getStoreMCC());
                    
                    if(request.getOrder().getMerchant().getStore().getStoreAddress() != null) {
                        transaction.setStoreRegion(request.getOrder().getMerchant().getStore().getStoreAddress().getRegion());
                        transaction.setStoreCity(request.getOrder().getMerchant().getStore().getStoreAddress().getCity());
                    }
                }
            }

            // Goods details
            if(request.getOrder().getGoods() != null && !request.getOrder().getGoods().isEmpty()) {
                transaction.setReferenceGoodsId(request.getOrder().getGoods().get(0).getReferenceGoodsId());
                transaction.setGoodsName(request.getOrder().getGoods().get(0).getGoodsName());
                if(request.getOrder().getGoods().get(0).getGoodsUnitAmount() != null) {
                    transaction.setGoodsUnitAmount(request.getOrder().getGoods().get(0).getGoodsUnitAmount().getValue());
                    transaction.setGoodsUnitAmountCurrency(request.getOrder().getGoods().get(0).getGoodsUnitAmount().getCurrency());
                }
            }

            // Shipping details
            if(request.getOrder().getShippingName() != null) {
                if(request.getOrder().getShippingName().getFullName() != null) {
                    transaction.setShippingFullName(request.getOrder().getShippingName().getFullName());
                }
                if(request.getOrder().getShippingAddress() != null) {
                    transaction.setShippingRegion(request.getOrder().getShippingAddress().getRegion());
                    transaction.setShippingCity(request.getOrder().getShippingAddress().getCity());
                }
            }

            // Buyer details
            if(request.getOrder().getBuyer() != null && request.getOrder().getBuyer().getBuyerName() != null) {
                transaction.setBuyerFullName(request.getOrder().getBuyer().getBuyerName().getFullName());
            }

            // Set payment details
            transaction.setAcquirerId(request.getAcquirerId());
            transaction.setPspId(request.getPspId());
            transaction.setPaymentExpiryTime(request.getPaymentExpiryTime());
            transaction.setPaymentAmount(request.getPaymentAmount() != null ? request.getPaymentAmount().getValue() : "");
            transaction.setPaymentAmountCurrency(request.getPaymentAmount() != null ? request.getPaymentAmount().getCurrency() : "");

            if(request.getPayToAmount() != null) {
                transaction.setPayToAmount(request.getPayToAmount().getValue());
                transaction.setPayToAmountCurrency(request.getPayToAmount().getCurrency());
            }

            if(request.getPaymentQuote() != null) {
                transaction.setPaymentQuoteId(request.getPaymentQuote().getQuoteId());
                transaction.setPaymentQuoteCurrencyPair(request.getPaymentQuote().getQuoteCurrencyPair());
                transaction.setPaymentQuotePrice(request.getPaymentQuote().getQuotePrice());
            }

            if(request.getSurchargeInfo() != null) {
                if(request.getSurchargeInfo().getSurchargeAmount() != null) {
                    transaction.setSurchargeAmount(request.getSurchargeInfo().getSurchargeAmount().getValue());
                    transaction.setSurchargeAmountCurrency(request.getSurchargeInfo().getSurchargeAmount().getCurrency());
                }
                if(request.getSurchargeInfo().getSurchargeQuote() != null) {
                    transaction.setSurchargeQuoteId(request.getSurchargeInfo().getSurchargeQuote().getQuoteId());
                    transaction.setSurchargeQuoteCurrencyPair(request.getSurchargeInfo().getSurchargeQuote().getQuoteCurrencyPair());
                    transaction.setSurchargeQuotePrice(request.getSurchargeInfo().getSurchargeQuote().getQuotePrice());
                }
            }

            if(request.getPaymentMethod() != null) {
                transaction.setPaymentMethodType(request.getPaymentMethod().getPaymentMethodType());
                transaction.setPaymentMethodId(request.getPaymentMethod().getPaymentMethodId());
            }

            if(request.getPaymentFactor() != null) {
                transaction.setIsInStorePayment(Boolean.parseBoolean(request.getPaymentFactor().getIsInStorePayment()));
            }

            if(request.getPaymentPromoInfo() != null && request.getPaymentPromoInfo().getPaymentPromoDetails() != null) {
                transaction.setPromoId(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoId());
                transaction.setPromoType(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoType());
                transaction.setPromoName(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoName());
                if(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount() != null) {
                    transaction.setSavingAmount(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount().getValue());
                    transaction.setSavingAmountCurrency(request.getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount().getCurrency());
                }
            }

            transaction.setUserId(request.getPaymentMethod().getCustomerId());
            transaction.setTransactionType("PAYMENT");
            transaction.setTransactionStatus("PENDING");
            transaction.setPaymentDescription("Payment initiated");


            logInsertOperation(transaction);

            // Save transaction
            TransactionInfo savedTransaction = transactionRepository.save(transaction);
            logger.info("Transaction {} saved as PENDING (paymentRequestId={})",
                    savedTransaction.getTransactionId(), savedTransaction.getPaymentRequestId());

            // Scenario override from the portal: fail this payment on purpose
            // (failNextPayments or forceResultEnabled) without code changes.
            String forcedResult = demoSettings.consumeForcedFailure();
            if (forcedResult != null) {
                markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                        "FAILED", "Forced by demo settings: " + forcedResult);
                return new payResponse(
                        new payResponse.Result(forcedResult, "F", "Forced by demo settings"),
                        transaction.getTransactionId().toString(),
                        transaction.getInitialTransactionDate(),
                        transaction.getUserId());
            }

            // Demo shortcut used by the iOS test matrix: 88888888 stays pending.
            if(request.getPaymentMethod().getCustomerId().equals("88888888")) {
                logger.info("Demo customer 88888888: keeping payment {} PENDING", request.getPaymentRequestId());
                return new payResponse(
                        new payResponse.Result("PAYMENT_IN_PROCESS", "U", "Payment in process"),
                        transaction.getTransactionId().toString(),
                        transaction.getInitialTransactionDate(),
                        transaction.getUserId()
                    );
            }

            // Demo shortcut used by the iOS test matrix: 77777777 is KYC-failed.
            if(request.getPaymentMethod().getCustomerId().equals("77777777")) {
                logger.info("Demo customer 77777777: forcing KYC failure for {}", request.getPaymentRequestId());
                markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                        "KYC_FAILED", "USER_KYC_NOT_QUALIFIED");
                return new payResponse(
                        new payResponse.Result("USER_KYC_NOT_QUALIFIED", "F", "USER_KYC_NOT_QUALIFIED"),
                        transaction.getTransactionId().toString(),
                        transaction.getInitialTransactionDate(),
                        transaction.getUserId()
                    );
            }

            //Update User Balance
            String userQuery = "SELECT u FROM UserInfo u WHERE u.id = :userId";
            Query userSearchQuery = entityManager.createQuery(userQuery);
            userSearchQuery.setParameter("userId", request.getPaymentMethod().getCustomerId());
            List<UserInfo> userInfo = userSearchQuery.getResultList();
            logQueryResults(userQuery, new Object[]{request.getPaymentMethod().getCustomerId()}, userInfo.size(), userInfo);
            
            if (userInfo != null && !userInfo.isEmpty()) {
                BigDecimal surchargeAmount = BigDecimal.ZERO;
                BigDecimal paymentToAmount = BigDecimal.ZERO;

                if(request.getSurchargeInfo() != null && request.getSurchargeInfo().getSurchargeAmount() != null) {
                    surchargeAmount = CustomFunction.formatCurrency(request.getSurchargeInfo().getSurchargeAmount().getCurrency(), request.getSurchargeInfo().getSurchargeAmount().getValue());
                }
                if(request.getPayToAmount() != null) {
                    paymentToAmount = CustomFunction.formatCurrency(request.getPayToAmount().getCurrency(), request.getPayToAmount().getValue());
                }

                // What the user actually pays: MPP amount plus any surcharge.
                // The previous code replaced one with the other, so payments
                // with a surcharge silently skipped the order amount.
                BigDecimal amountToDeduct = paymentToAmount.add(surchargeAmount);

                // Portal scenario: charge a specific amount to reproduce a
                // client report without touching the code.
                BigDecimal override = demoSettings.getAmountOverride();
                if (override != null) {
                    logger.warn("Demo amount override active: charging {} instead of {} for {}",
                            override, amountToDeduct, request.getPaymentRequestId());
                    amountToDeduct = override;
                }

                logger.info("Amount to deduct: {} (payToAmount={}, surcharge={}), user balance: {}",
                        amountToDeduct, paymentToAmount, surchargeAmount, userInfo.get(0).getBalance());

                TransactionInfo updateTransaction = new TransactionInfo();
                updateTransaction.setPaymentRequestId(transaction.getPaymentRequestId());

                if (userInfo.get(0).getBalance().compareTo(amountToDeduct) < 0) {
                    // Update existing transaction status
                    String updateQuery = "UPDATE TransactionInfo t SET t.transactionStatus = :transactionStatus, t.paymentDescription = :paymentDescription, t.updateTimestamp = :updateTimestamp WHERE t.paymentRequestId = :paymentRequestId and t.userId = :userId";
                    Query updateTransactionQuery = entityManager.createQuery(updateQuery);
                    updateTransactionQuery.setParameter("paymentRequestId", transaction.getPaymentRequestId());
                    updateTransactionQuery.setParameter("userId", transaction.getUserId());
                    updateTransactionQuery.setParameter("updateTimestamp", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                    updateTransactionQuery.setParameter("transactionStatus", "USER_BALANCE_NOT_ENOUGH");
                    updateTransactionQuery.setParameter("paymentDescription", "USER_BALANCE_NOT_ENOUGH");

                    logger.info("Executing transaction status update query: {}", updateQuery);
                    logger.info("Update parameters - transactionStatus: USER_BALANCE_NOT_ENOUGH, paymentDescription: USER_BALANCE_NOT_ENOUGH, updateTimestamp: {}", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                    int updatedRows = updateTransactionQuery.executeUpdate();
                    logger.info("Transaction status update completed. Rows affected: {}", updatedRows);

                    updateTransaction.setTransactionStatus("USER_BALANCE_NOT_ENOUGH");
                    updateTransaction.setPaymentDescription("USER_BALANCE_NOT_ENOUGH");
                    
                    return new payResponse(
                        new payResponse.Result(updateTransaction.getTransactionStatus(), "F", updateTransaction.getPaymentDescription()),
                        transaction.getTransactionId().toString(),
                        transaction.getInitialTransactionDate(),
                        transaction.getUserId()
                    );
                }
                BigDecimal userBalance = userInfo.get(0).getBalance().subtract(amountToDeduct);
                userInfo.get(0).setBalance(userBalance);

                BigDecimal newBalance = userInfo.get(0).getBalance();

                logger.info("Start updating user balance: {}", newBalance);
                if(userRepository.updateBalance(userInfo.get(0).getId().toString(), newBalance) > 0) {
                    // Update existing transaction status
                    logger.info("User balance updated successfully");
                    String updateQuery = "UPDATE TransactionInfo t SET t.transactionStatus = :transactionStatus, t.paymentDescription = :paymentDescription, t.updateTimestamp = :updateTimestamp WHERE t.paymentRequestId = :paymentRequestId and t.userId = :userId";
                    Query updateTransactionQuery = entityManager.createQuery(updateQuery);
                    updateTransactionQuery.setParameter("paymentRequestId", transaction.getPaymentRequestId());
                    updateTransactionQuery.setParameter("userId", transaction.getUserId());
                    updateTransactionQuery.setParameter("updateTimestamp", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                    updateTransactionQuery.setParameter("transactionStatus", "SUCCESS");
                    updateTransactionQuery.setParameter("paymentDescription", "Payment processed successfully");
                    
                    logger.info("Executing transaction status update query: {}", updateQuery);
                    logger.info("Update parameters - transactionStatus: SUCCESS, paymentDescription: Payment processed successfully, updateTimestamp: {}", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                    int updatedRows = updateTransactionQuery.executeUpdate();
                    logger.info("Transaction status update completed. Rows affected: {}", updatedRows);
                    
                    updateTransaction.setTransactionStatus("SUCCESS");
                    updateTransaction.setPaymentDescription("Payment processed successfully");
                    // Return success response
                    return new payResponse(
                        new payResponse.Result(updateTransaction.getTransactionStatus(), "S", updateTransaction.getPaymentDescription()),
                        transaction.getTransactionId().toString(),
                        transaction.getInitialTransactionDate(),
                        transaction.getUserId()
                    );
                }
            }else{
                markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                        "FAILED", "USER_NOT_EXIST");
                return new payResponse(
                        new payResponse.Result("USER_NOT_EXIST", "F", "User " + request.getPaymentMethod().getCustomerId() + " not found")
                    );
            }

            markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                    "FAILED", "Internal Server Error");
            return new payResponse(
                new payResponse.Result("PROCESS_FAIL", "F", "Internal Server Error")
            );
            
        } catch (PaymentProcessingException e) {
            logger.warn("Payment {} rejected [{}]: {}", request.getPaymentRequestId(), e.getResultCode(), e.getMessage());
            throw e;
        } catch (Exception e) {
            logger.error("Error processing payment {}", request.getPaymentRequestId(), e);
            throw new PaymentProcessingException("PROCESS_FAIL", "Failed to process payment: " + e.getMessage(), e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    /** Accepts both offset ("...+08:00") and offset-less timestamps. */
    private static Instant parseTimestamp(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("timestamp is missing");
        }
        String trimmed = value.trim();
        try {
            return OffsetDateTime.parse(trimmed, DateTimeFormatter.ISO_DATE_TIME).toInstant();
        } catch (DateTimeParseException ignored) {
            // fall through to the offset-less form
        }
        try {
            return LocalDateTime.parse(trimmed, DateTimeFormatter.ISO_DATE_TIME)
                    .toInstant(ZoneOffset.of("+08:00"));
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Unrecognized timestamp: " + value);
        }
    }

    /** Sets status/description on one transaction; used for terminal outcomes. */
    private void markTransaction(String paymentRequestId, String userId, String status, String description) {
        Query query = entityManager.createQuery(
                "UPDATE TransactionInfo t SET t.transactionStatus = :status, t.paymentDescription = :description, "
                        + "t.updateTimestamp = :updated WHERE t.paymentRequestId = :paymentRequestId AND t.userId = :userId");
        query.setParameter("status", status);
        query.setParameter("description", description);
        query.setParameter("updated", TIME_FORMATTER.format(Instant.now()));
        query.setParameter("paymentRequestId", paymentRequestId);
        query.setParameter("userId", userId);
        int rows = query.executeUpdate();
        logger.info("Transaction {} -> {} ({} row(s))", paymentRequestId, status, rows);
    }

    @Transactional
    public refundResponse processRefund(refundRequest request) {
        try {
            logger.info("Raw Refund Request: {}", objectMapper.writeValueAsString(request));
        } catch (Exception e) {
            logger.error("Error logging refund request: {}", e.getMessage());
        }
        
        try {
            // Validate refund request
            if (request.getPaymentRequestId() == null || request.getRefundRequestId() == null || 
                request.getRefundAmount() == null || request.getRefundAmount().getValue() == null) {
                logger.error("Missing required fields in refund request");
                return new refundResponse(
                    new refundResponse.Result("FAILED", "F", "Missing required fields")
                );
            }

            // Check if refund already exists
            String checkRefundQuery = "SELECT r FROM RefundInfo r WHERE r.refundRequestId = :refundRequestId";
            Query refundQuery = entityManager.createQuery(checkRefundQuery);
            refundQuery.setParameter("refundRequestId", request.getRefundRequestId());
            List<RefundInfo> existingRefunds = refundQuery.getResultList();
            logQueryResults(checkRefundQuery, new Object[]{request.getRefundRequestId()}, existingRefunds.size(), existingRefunds);
            
            if (existingRefunds != null && existingRefunds.size() > 0) {
                RefundInfo existingRefund = existingRefunds.get(0);
                return new refundResponse(
                    new refundResponse.Result("SUCCESS", "S", "Refund processed successfully"),
                    existingRefund.getRefundId().toString(),
                    existingRefund.getRefundTime()
                );
            }

            // Find original transaction
            String checkTransactionQuery = "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId AND t.transactionType = 'PAYMENT' AND t.transactionStatus = 'SUCCESS'";
            Query transactionQuery = entityManager.createQuery(checkTransactionQuery);
            transactionQuery.setParameter("paymentRequestId", request.getPaymentRequestId());
            List<TransactionInfo> transactions = transactionQuery.getResultList();
            logQueryResults(checkTransactionQuery, new Object[]{request.getPaymentRequestId()}, transactions.size(), transactions);

            if (transactions.isEmpty()) {
                return new refundResponse(
                    new refundResponse.Result("FAILED", "F", "Original transaction not found or not successful")
                );
            }

            TransactionInfo originalTransaction = transactions.get(0);

            // Check refund period. Transaction timestamps are stored with an
            // offset ("...T11:00:00+08:00"); parsing them as LocalDateTime
            // throws, which used to fail every refund on this path.
            Instant transactionInstant = parseTimestamp(originalTransaction.getInitialTransactionDate());
            long daysBetween = ChronoUnit.DAYS.between(transactionInstant, Instant.now());
            
            if (daysBetween > MAX_REFUND_DAYS) {
                return new refundResponse(
                    new refundResponse.Result("FAILED", "F", "Refund period expired (max 366 days)")
                );
            }

            // Check existing refunds
            String checkExistingRefundsQuery = "SELECT r FROM RefundInfo r WHERE r.originalTransactionId = :originalTransactionId AND r.refundStatus = 'SUCCESS'";
            Query existingRefundsQuery = entityManager.createQuery(checkExistingRefundsQuery);
            existingRefundsQuery.setParameter("originalTransactionId", originalTransaction.getTransactionId().toString());
            List<RefundInfo> successfulRefunds = existingRefundsQuery.getResultList();
            logQueryResults(checkExistingRefundsQuery, new Object[]{originalTransaction.getTransactionId().toString()}, successfulRefunds.size(), successfulRefunds);
            BigDecimal totalRefunded = BigDecimal.ZERO;
            if(successfulRefunds != null && successfulRefunds.size() > 0) {
                for (RefundInfo existingRefund : successfulRefunds) {
                    totalRefunded = totalRefunded.add(CustomFunction.formatCurrency(existingRefund.getRefundFromCurrency(), existingRefund.getRefundFromAmount()));
                }
            }
            logger.info("Total refunded amount: {}", totalRefunded);

            BigDecimal currentRefundAmount = BigDecimal.ZERO;

            // Create refund record
            RefundInfo refund = new RefundInfo();

            if(request.getSurchargeInfo() != null && request.getSurchargeInfo().getSurchargeAmount() != null) {
                currentRefundAmount = CustomFunction.formatCurrency(request.getSurchargeInfo().getSurchargeAmount().getCurrency(), request.getSurchargeInfo().getSurchargeAmount().getValue());
                //Set surcharge refund amount
                refund.setRefundSurchargeAmount(request.getSurchargeInfo().getSurchargeAmount().getValue());
                refund.setRefundSurchargeCurrency(request.getSurchargeInfo().getSurchargeAmount().getCurrency());
                if(request.getSurchargeInfo().getSurchargeQuote() != null) {
                    refund.setRefundSurchargeQuoteId(request.getSurchargeInfo().getSurchargeQuote().getQuoteId());
                    refund.setRefundSurchargeQuoteCurrencyPair(request.getSurchargeInfo().getSurchargeQuote().getQuoteCurrencyPair());
                    refund.setRefundSurchargeQuotePrice(request.getSurchargeInfo().getSurchargeQuote().getQuotePrice());
                }
            }else{
                if(request.getRefundFromAmount() == null) {
                    return new refundResponse(
                        new refundResponse.Result("PARAM_ILLEGAL", "F", "refundFromAmount is required")
                    );
                }
                currentRefundAmount = CustomFunction.formatCurrency(request.getRefundFromAmount().getCurrency(), request.getRefundFromAmount().getValue());
                //MPP refund amount
                refund.setRefundFromAmount(request.getRefundFromAmount().getValue());
                refund.setRefundFromCurrency(request.getRefundFromAmount().getCurrency());
            }

            if(currentRefundAmount.compareTo(BigDecimal.ZERO) <= 0) {
                return new refundResponse(
                    new refundResponse.Result("PARAM_ILLEGAL", "F", "Refund amount must be greater than zero")
                );
            }

            logger.info("Current refund amount: {}", currentRefundAmount);

            BigDecimal originalAmount = CustomFunction.formatCurrency(originalTransaction.getPayToAmountCurrency(), originalTransaction.getPayToAmount());

            // Check if refund amount exceeds remaining refundable amount
            if (totalRefunded.add(currentRefundAmount).compareTo(originalAmount) > 0) {
                return new refundResponse(
                    new refundResponse.Result("FAILED", "F", "Refund amount exceeds remaining refundable amount")
                );
            }

            refund.setOriginalTransactionId(originalTransaction.getTransactionId().toString());
            refund.setUserId(originalTransaction.getUserId());
            refund.setOriginalPaymentRequestId(originalTransaction.getPaymentRequestId());
            refund.setRefundRequestId(request.getRefundRequestId());
            //merchant refund amount
            refund.setRefundAmount(request.getRefundAmount().getValue());
            refund.setRefundCurrency(request.getRefundAmount().getCurrency());
            refund.setRefundTime(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
            refund.setUpdateTimestamp(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));

            if(request.getPromoInfo() != null && request.getPromoInfo().getPromoDetails() != null) {
                refund.setRefundPromoId(request.getPromoInfo().getPromoDetails().getPromoId());
                refund.setRefundPromoType(request.getPromoInfo().getPromoDetails().getPromoType());
                if(request.getPromoInfo().getPromoDetails().getRefundPromoAmount() != null) {
                    refund.setRefundPromoAmount(request.getPromoInfo().getPromoDetails().getRefundPromoAmount().getValue());
                    refund.setRefundPromoCurrency(request.getPromoInfo().getPromoDetails().getRefundPromoAmount().getCurrency());
                }
                refund.setRefundPromoName(request.getPromoInfo().getPromoDetails().getPromoName());
            }
            refund.setRefundStatus("PENDING");
            refund.setRefundDescription("Refund processing");

            logInsertRefundOperation(refund);

            // Save refund
            RefundInfo refundResult = refundRepository.save(refund);
            logger.info("Refund saved successfully with ID: {}", refundResult.getRefundId());

            // Update user balance
            String userQuery = "SELECT u FROM UserInfo u WHERE u.id = :userId";
            Query userSearchQuery = entityManager.createQuery(userQuery);
            userSearchQuery.setParameter("userId", originalTransaction.getUserId());
            List<UserInfo> userInfo = userSearchQuery.getResultList();
            
            if (userInfo != null && !userInfo.isEmpty()) {
                UserInfo user = userInfo.get(0);

                String updateQuery = "UPDATE UserInfo u SET u.balance = :balance WHERE u.id = :userId";
                Query updateUserQuery = entityManager.createQuery(updateQuery);
                updateUserQuery.setParameter("balance", user.getBalance().add(currentRefundAmount));
                updateUserQuery.setParameter("userId", originalTransaction.getUserId());
                
                logger.info("Crediting refund {} {} to user {}", currentRefundAmount, originalTransaction.getPayToAmountCurrency(), originalTransaction.getUserId());
                int updatedRows = updateUserQuery.executeUpdate();
                if (updatedRows == 0) {
                    // Roll back: the refund record must not say SUCCESS if no
                    // balance was credited.
                    throw new PaymentProcessingException("USER_NOT_EXIST",
                            "Refund could not credit user " + originalTransaction.getUserId());
                }
            } else {
                throw new PaymentProcessingException("USER_NOT_EXIST",
                        "Original payer " + originalTransaction.getUserId() + " no longer exists");
            }

            String updateRefundStatusQuery = "UPDATE RefundInfo r SET r.refundStatus = :refundStatus, r.updateTimestamp = :updateTimestamp, r.refundDescription = :refundDescription WHERE r.refundRequestId = :refundRequestId";
            Query updateRefundQuery = entityManager.createQuery(updateRefundStatusQuery);
            updateRefundQuery.setParameter("refundStatus", "SUCCESS");
            updateRefundQuery.setParameter("updateTimestamp", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
            updateRefundQuery.setParameter("refundDescription", "Refund processed successfully");
            updateRefundQuery.setParameter("refundRequestId", request.getRefundRequestId());
            
            logger.info("Executing refund status update query: {}", updateRefundStatusQuery);
            logger.info("Update parameters - refundStatus: SUCCESS, updateTimestamp: {}", DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
            
            int updatedRefundRows = updateRefundQuery.executeUpdate();
            logger.info("Refund status update completed. Rows affected: {}", updatedRefundRows);

            return new refundResponse(
                new refundResponse.Result("SUCCESS", "S", "Refund processed successfully"),
                refund.getRefundId().toString(),
                refund.getRefundTime()
            );

        } catch (PaymentProcessingException e) {
            logger.warn("Refund {} rejected [{}]: {}", request.getRefundRequestId(), e.getResultCode(), e.getMessage());
            throw e;
        } catch (Exception e) {
            logger.error("Error processing refund {}", request.getRefundRequestId(), e);
            throw new PaymentProcessingException("PROCESS_FAIL", "Failed to process refund: " + e.getMessage(), e);
        }
    }


    @Transactional
    public cancelResponse processCancel(cancelRequest request) {
        try {

            String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
            logger.info("Raw Cancel Request: {}", objectMapper.writeValueAsString(request));

            if(request.getPaymentRequestId() == null) {
                return new cancelResponse(
                    new cancelResponse.Result("FAILED", "F", "Missing required fields")
                );
            }

            String checkTransactionQuery = "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId";
            Query transactionQuery = entityManager.createQuery(checkTransactionQuery);
            transactionQuery.setParameter("paymentRequestId", request.getPaymentRequestId());
            List<TransactionInfo> transactions = transactionQuery.getResultList();
            logQueryResults(checkTransactionQuery, new Object[]{request.getPaymentRequestId()}, transactions.size(), transactions);

            if(transactions.isEmpty()) {
                logger.info("Transaction not found");

                // Create a new transaction record
                TransactionInfo newTransaction = new TransactionInfo();
                newTransaction.setAcquirerId(request.getAcquirerId());
                newTransaction.setPspId(request.getPspId());
                newTransaction.setPaymentRequestId(request.getPaymentRequestId());
                newTransaction.setTransactionStatus("CANCELLED");
                newTransaction.setInitialTransactionDate(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                newTransaction.setPaymentDescription("Transaction not found, no need to cancel");
                newTransaction.setTransactionType("CANCEL");
                newTransaction.setUpdateTimestamp(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));

                logInsertOperation(newTransaction);

                // Save transaction
                TransactionInfo savedTransaction = transactionRepository.save(newTransaction);
                logger.info("New transaction record created with status: CANCELLED");

                return new cancelResponse(
                    new cancelResponse.Result("SUCCESS", "S", "Transaction not found, no need to cancel")
                );
            }

            TransactionInfo transaction = transactions.get(0);

            if(transaction != null) {
                if(transaction.getPaymentRequestId().equals(request.getPaymentRequestId()) && transaction.getTransactionStatus().equals("CANCELLED")) {
                    //transaction already cancelled
                    return new cancelResponse(
                        new cancelResponse.Result("SUCCESS", "S", "Transaction cancelled successfully")
                    );
                }

                if("SUCCESS".equals(transaction.getTransactionStatus()) && "PAYMENT".equals(transaction.getTransactionType()) && transaction.getPaymentRequestId() != null) {
                    // /api/refund leaves the original payment SUCCESS, so cancelling
                    // a refunded payment would credit the wallet a second time.
                    // A+ is expected to refund a paid order, not cancel it.
                    Long refunded = entityManager.createQuery(
                                    "SELECT COUNT(r) FROM RefundInfo r WHERE r.originalPaymentRequestId = :paymentRequestId "
                                            + "AND r.refundStatus = 'SUCCESS'", Long.class)
                            .setParameter("paymentRequestId", request.getPaymentRequestId())
                            .getSingleResult();
                    if (refunded != null && refunded > 0) {
                        logger.warn("Cancel {} rejected: payment already has {} successful refund(s)", request.getPaymentRequestId(), refunded);
                        return new cancelResponse(new cancelResponse.Result(
                                "ORDER_STATUS_INCONSISTENT", "F",
                                "Payment already has a successful refund; use /api/refund for further refunds"));
                    }

                    //refund the payment
                    BigDecimal refundAmount = CustomFunction.formatCurrency(transaction.getPayToAmountCurrency(), transaction.getPayToAmount());

                    String refundSQLQuery = "UPDATE UserInfo u SET u.balance = u.balance + :refundAmount WHERE u.id = :userId";
                    Query refundQuery = entityManager.createQuery(refundSQLQuery);
                    refundQuery.setParameter("refundAmount", refundAmount);
                    refundQuery.setParameter("userId", transaction.getUserId());
                    logger.info("Executing refund query: {}", refundSQLQuery);
                    logger.info("Update parameters - refundAmount: {}, userId: {}", refundAmount, transaction.getUserId());

                    int updatedRefundRows = refundQuery.executeUpdate();
                    logger.info("Refund status update completed. Rows affected: {}", updatedRefundRows);

                    //insert a record to refund table
                    RefundInfo insertRefundQuery = new RefundInfo();
                    insertRefundQuery.setRefundRequestId(request.getPaymentRequestId());
                    insertRefundQuery.setRefundStatus("SUCCESS");
                    insertRefundQuery.setRefundTime(time);
                    insertRefundQuery.setRefundDescription("Refund processed successfully");
                    insertRefundQuery.setRefundCurrency(transaction.getPaymentAmountCurrency());
                    insertRefundQuery.setRefundAmount(transaction.getPaymentAmount());
                    insertRefundQuery.setRefundFromCurrency(transaction.getPayToAmountCurrency());
                    insertRefundQuery.setRefundFromAmount(transaction.getPayToAmount());
                    insertRefundQuery.setOriginalTransactionId(transaction.getTransactionId().toString());
                    insertRefundQuery.setUserId(transaction.getUserId());
                    insertRefundQuery.setOriginalPaymentRequestId(transaction.getPaymentRequestId());
                    insertRefundQuery.setUpdateTimestamp(time);

                    logInsertRefundOperation(insertRefundQuery);
                    
                    RefundInfo refundResult = refundRepository.save(insertRefundQuery);
                    logger.info("Refund saved successfully with ID: {}", refundResult.getRefundId());
                }
            }   

            String updateQuery = "UPDATE TransactionInfo t SET t.transactionStatus = :transactionStatus, t.paymentDescription = :paymentDescription, t.transactionType = :transactionType, t.updateTimestamp = :updateTimestamp WHERE t.paymentRequestId = :paymentRequestId";
            Query updateTransactionQuery = entityManager.createQuery(updateQuery);
            updateTransactionQuery.setParameter("transactionStatus", "CANCELLED");
            updateTransactionQuery.setParameter("paymentDescription", "Transaction cancelled successfully");
            updateTransactionQuery.setParameter("transactionType", "CANCEL");
            updateTransactionQuery.setParameter("updateTimestamp", time);
            updateTransactionQuery.setParameter("paymentRequestId", request.getPaymentRequestId());

            logger.info("Executing transaction status update query: {}", updateQuery);
            logger.info("Update parameters - transactionStatus: CANCELLED, paymentDescription: Transaction cancelled successfully, transactionType: CANCEL, updateTimestamp: {}", time);
            int updatedRows = updateTransactionQuery.executeUpdate();
            logger.info("Transaction status update completed. Rows affected: {}", updatedRows);
            
            return new cancelResponse(
                new cancelResponse.Result("SUCCESS", "S", "Transaction cancelled successfully")
            );
            
        } catch (Exception e) {
            logger.error("Error processing cancel: {}", e.getMessage(), e);
            return new cancelResponse(
                new cancelResponse.Result("FAILED", "F", "Failed to process cancel: " + e.getMessage())
            );
        }
    }

    @Async
    public void sendNotificationAsync(String paymentRequestId, payResponse response) {
        if (!demoSettings.isNotifyEnabled()) {
            logger.info("notifyPayment disabled in demo settings (paymentRequestId={})", paymentRequestId);
            return;
        }
        long delayMs = demoSettings.getNotifyDelayMs();
        try {
            // Cheap way to let the client finish rendering before A+ receives
            // the result; configurable so local testing is not slowed down.
            if (delayMs > 0) {
                Thread.sleep(delayMs);
            }
            logger.info("Sending notifyPayment for {} resultCode={}", paymentRequestId,
                    response.getResult() == null ? null : response.getResult().getResultCode());

            List<TransactionInfo> transactions = entityManager
                    .createQuery("SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId", TransactionInfo.class)
                    .setParameter("paymentRequestId", paymentRequestId)
                    .getResultList();

            if (transactions.isEmpty()) {
                logger.warn("notifyPayment skipped: no transaction for {}", paymentRequestId);
                return;
            }
            TransactionInfo transaction = transactions.get(0);

            String resultCode = response.getResult() == null ? "UNKNOWN" : response.getResult().getResultCode();
            String resultStatus = response.getResult() == null ? "U" : response.getResult().getResultStatus();
            String resultMessage = response.getResult() == null ? "Unknown error" : response.getResult().getResultMessage();

            notifyRequest notifyRequest = new notifyRequest();
            notifyRequest.setPaymentRequestId(paymentRequestId);
            notifyRequest.setPaymentId(transaction.getTransactionId().toString());
            notifyRequest.getPayToAmount().setValue(transaction.getPayToAmount());
            notifyRequest.getPayToAmount().setCurrency(transaction.getPayToAmountCurrency());
            notifyRequest.getPaymentAmount().setValue(transaction.getPaymentAmount());
            notifyRequest.getPaymentAmount().setCurrency(transaction.getPaymentAmountCurrency());
            notifyRequest.getPaymentResult().setResultCode(resultCode);
            notifyRequest.getPaymentResult().setResultMessage(resultMessage);
            notifyRequest.getPaymentResult().setResultStatus(resultStatus);
            notifyRequest.setPaymentTime(transaction.getInitialTransactionDate());
            notifyRequest.setCustomerId(transaction.getUserId());

            if (sendNotification(notifyRequest)) {
                logger.info("notifyPayment delivered for {} [{}]", paymentRequestId, resultCode);
            } else {
                logger.error("notifyPayment FAILED for {} after {} attempt(s) [{}]", paymentRequestId, MAX_NOTIFY_ATTEMPTS, resultCode);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warn("notifyPayment interrupted for {}", paymentRequestId);
        } catch (Exception e) {
            logger.error("notifyPayment error for {}", paymentRequestId, e);
        }
    }

    /**
     * Sends the payment result to Alipay+. Each attempt is signed; a non-S
     * result is not retried (A+ made a decision), transport errors are.
     */
    private boolean sendNotification(notifyRequest notifyRequest) {
        String path = "/aps/api/v1/payments/notifyPayment";
        String url = apiUrl + path;
        for (int attempt = 1; attempt <= MAX_NOTIFY_ATTEMPTS; attempt++) {
            try {
                String requestTime = TIME_FORMATTER.format(Instant.now());
                String body = objectMapper.writeValueAsString(notifyRequest);
                // Alipay+ URL-decodes the Signature header, so the base64 must be
                // URL-encoded. Sending raw base64 makes A+ reject the call with
                // "OpenapiV2签名字段异常" as soon as the signature contains + or /.
                String signature = signatureUtils.generateSignature("POST", path, requestTime, body);

                HttpHeaders headers = new HttpHeaders();
                headers.setContentType(MediaType.APPLICATION_JSON);
                headers.set("Request-Time", requestTime);
                headers.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
                headers.set("Client-Id", clientId);

                logger.info("notifyPayment POST {} (attempt {}/{})", url, attempt, MAX_NOTIFY_ATTEMPTS);
                ResponseEntity<notifyResponse> responseEntity = restTemplate.exchange(
                        url, HttpMethod.POST, new HttpEntity<>(notifyRequest, headers), notifyResponse.class);

                notifyResponse bodyResponse = responseEntity.getBody();
                if (bodyResponse == null || bodyResponse.result == null) {
                    logger.warn("notifyPayment returned an empty body (HTTP {})", responseEntity.getStatusCodeValue());
                } else {
                    logger.info("notifyPayment response: {} {} \"{}\"",
                            bodyResponse.result.resultStatus,
                            bodyResponse.result.resultCode,
                            bodyResponse.result.resultMessage);
                    if ("S".equals(bodyResponse.result.resultStatus)
                            || "SUCCESS".equals(bodyResponse.result.resultCode)) {
                        return true;
                    }
                    // A definitive rejection will not change on retry.
                    return false;
                }
            } catch (Exception e) {
                logger.warn("notifyPayment attempt {}/{} failed: {}", attempt, MAX_NOTIFY_ATTEMPTS, e.getMessage());
            }
            if (attempt < MAX_NOTIFY_ATTEMPTS && demoSettings.getNotifyDelayMs() > 0) {
                try {
                    Thread.sleep(demoSettings.getNotifyDelayMs());
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return false;
                }
            }
        }
        return false;
    }

    @Transactional
    public PaymentResponse processQRCode(QRCodeRequest userInitiatedPayRequest) {
        if (userInitiatedPayRequest == null || isBlank(userInitiatedPayRequest.getCodeValue())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "codeValue is required");
        }
        if (isBlank(userInitiatedPayRequest.getCustomerId())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "customerId is required");
        }
        try {
            // Get the initialized service from AlipayPlusSDK
            CodeIdentificationServiceImpl service = sdk.getService();
            if (service == null) {
                throw new PaymentProcessingException("QR code service is not initialized");
            }

            PaymentResponse response = new PaymentResponse();

            // Create and process the request
            CodeIdentificationRequest codeRequest = new CodeIdentificationRequest();
            
            // Process codeValue: check and remove CN_ORDER_ prefix if present
            String codeValue = userInitiatedPayRequest.getCodeValue();
            if (codeValue != null && codeValue.startsWith("CN_ORDER_")) {
                codeValue = codeValue.substring("CN_ORDER_".length());
                logger.info("CN_ORDER_ prefix detected and removed: {} → {}", userInitiatedPayRequest.getCodeValue(), codeValue);
            }
            codeRequest.setCodeValue(codeValue);

            // Call identify code
            CodeIdentificationResult result = service.identifyCode(codeRequest);

            // Initialize transaction object early
            TransactionInfo transaction = new TransactionInfo();

            // Handle the result
            if (result == null) {
                throw new PaymentProcessingException("CODE_IDENTIFY_FAILED",
                        "No response received from the code identification service");
            }
            if (result.getResult() == null) {
                throw new PaymentProcessingException("CODE_IDENTIFY_FAILED",
                        "Code identification returned no result envelope");
            }
            if (!"S".equals(result.getResult().getResultStatus())) {
                throw new PaymentProcessingException(
                        result.getResult().getResultCode() == null ? "CODE_IDENTIFY_FAILED" : result.getResult().getResultCode(),
                        "Code identification failed: " + result.getResult().getResultMessage()
                                + " (" + result.getResult().getResultCode() + ")");
            }
            if (!Boolean.TRUE.equals(result.getSupported())) {
                // Previously this branch "updated" a transaction that was
                // never saved (null paymentRequestId), then returned an empty
                // 200 response. A code we cannot handle must be an explicit
                // CODE_NOT_SUPPORTED error so the app can tell the user.
                throw new PaymentProcessingException("CODE_NOT_SUPPORTED",
                        "This QR code is not supported by this MPP"
                                + (result.getPostCodeMatchActionType() == null
                                        ? "" : " (action=" + result.getPostCodeMatchActionType() + ")"));
            }

            String postAction = result.getPostCodeMatchActionType();
            if ("DECODE".equals(postAction)) {
                        //call userInitiatedPay API
                        // Update userInitiatedPayRequest with the processed codeValue (without prefix)
                        userInitiatedPayRequest.setCodeValue(codeValue);
                        
                        String method = "POST";
                        String path = "/aps/api/v1/payments/userInitiatedPay";
                        String requestTime = TIME_FORMATTER.format(Instant.now());
                        String body = objectMapper.writeValueAsString(userInitiatedPayRequest);
                        logger.info("POST {} body={}", path, body);
                        String signature = signatureUtils.generateSignature(method, path, requestTime, body);
                        
                        HttpHeaders headers = new HttpHeaders();
                        headers.setContentType(MediaType.APPLICATION_JSON);
                        headers.set("Request-Time", requestTime);
                        headers.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
                        headers.set("Client-Id", clientId);
                        
                        HttpEntity<QRCodeRequest> userInitiatedPayEntity = new HttpEntity<>(userInitiatedPayRequest, headers);
                        
                        ResponseEntity<QRCodeResponse> userInitiatedPayResponse = restTemplate.exchange(
                            apiUrl + path,
                            HttpMethod.POST,
                            userInitiatedPayEntity,
                            QRCodeResponse.class
                        );

                        logger.info("userInitiatedPay response: {}", objectMapper.writeValueAsString(userInitiatedPayResponse.getBody()));

                        if (userInitiatedPayResponse.getBody() == null) {
                            throw new PaymentProcessingException("PROCESS_FAIL", "No response received from userInitiatedPay API");
                        }
                        QRCodeResponse payBody = userInitiatedPayResponse.getBody();
                        if (payBody.getResult() != null
                                && !"S".equals(payBody.getResult().getResultStatus())) {
                            // Alipay+ rejects some payments (for example the payer's daily
                            // limit) but still asks the wallet to render the outcome in the
                            // SDK container. Return that payload so the client can complete
                            // its SDK handoff instead of showing a generic error.
                            PaymentResponse sdkAction = sdkActionOnFailure(payBody);
                            if (sdkAction != null) {
                                logger.info("userInitiatedPay {} → returning sdkActionPayload to the client (codeType={})",
                                        payBody.getResult().getResultCode(), payBody.getCodeType());
                                return sdkAction;
                            }
                            throw new PaymentProcessingException(
                                    payBody.getResult().getResultCode() == null
                                            ? "PROCESS_FAIL"
                                            : payBody.getResult().getResultCode(),
                                    "userInitiatedPay failed: "
                                            + payBody.getResult().getResultMessage());
                        }

                        transaction.setPaymentRequestId(payBody.getPaymentRequestId());

                        // Set initial transaction date
                        transaction.setInitialTransactionDate(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                        transaction.setUpdateTimestamp(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now()));
                        // Set other transaction details with null checks
                        if (userInitiatedPayResponse.getBody().getOrder() != null) {
                            transaction.setReferenceOrderId(userInitiatedPayResponse.getBody().getOrder().getReferenceOrderId());
                            transaction.setOrderDescription(userInitiatedPayResponse.getBody().getOrder().getOrderDescription());
                            
                            if (userInitiatedPayResponse.getBody().getOrder().getOrderAmount() != null) {
                                transaction.setOrderAmount(userInitiatedPayResponse.getBody().getOrder().getOrderAmount().getValue());
                                transaction.setOrderCurrency(userInitiatedPayResponse.getBody().getOrder().getOrderAmount().getCurrency());
                            }

                            // Merchant details with null checks
                            if (userInitiatedPayResponse.getBody().getOrder().getMerchant() != null) {
                                transaction.setReferenceMerchantId(userInitiatedPayResponse.getBody().getOrder().getMerchant().getReferenceMerchantId());
                                transaction.setMerchantMcc(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantMCC());
                                transaction.setMerchantName(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantName());
                                transaction.setMerchantDisplayName(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantDisplayName());
                                
                                if (userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantAddress() != null) {
                                    transaction.setMerchantRegion(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantAddress().getRegion());
                                    transaction.setMerchantCity(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantAddress().getCity());
                                }
                            }
                            
                            if(userInitiatedPayResponse.getBody().getOrder().getMerchant() != null
                                    && userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore() != null) {
                                transaction.setReferenceStoreId(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getReferenceStoreId());
                                transaction.setStoreName(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getStoreName());
                                transaction.setStoreMcc(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getStoreMCC());
                                
                                if(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getStoreAddress() != null) {
                                    transaction.setStoreRegion(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getStoreAddress().getRegion());
                                    transaction.setStoreCity(userInitiatedPayResponse.getBody().getOrder().getMerchant().getStore().getStoreAddress().getCity());
                                }
                            }

                        // Goods details
                        if(userInitiatedPayResponse.getBody().getOrder().getGoods() != null
                                && !userInitiatedPayResponse.getBody().getOrder().getGoods().isEmpty()) {
                            transaction.setReferenceGoodsId(userInitiatedPayResponse.getBody().getOrder().getGoods().get(0).getReferenceGoodsId());
                            transaction.setGoodsName(userInitiatedPayResponse.getBody().getOrder().getGoods().get(0).getGoodsName());
                            if(userInitiatedPayResponse.getBody().getOrder().getGoods().get(0).getGoodsUnitAmount() != null) {
                                transaction.setGoodsUnitAmount(userInitiatedPayResponse.getBody().getOrder().getGoods().get(0).getGoodsUnitAmount().getValue());
                                transaction.setGoodsUnitAmountCurrency(userInitiatedPayResponse.getBody().getOrder().getGoods().get(0).getGoodsUnitAmount().getCurrency());
                            }
                        }

                        // Shipping details
                        if(userInitiatedPayResponse.getBody().getOrder().getShippingName() != null) {
                            if(userInitiatedPayResponse.getBody().getOrder().getShippingName().getFullName() != null) {
                                transaction.setShippingFullName(userInitiatedPayResponse.getBody().getOrder().getShippingName().getFullName());
                            }
                            if(userInitiatedPayResponse.getBody().getOrder().getShippingAddress() != null) {
                                transaction.setShippingRegion(userInitiatedPayResponse.getBody().getOrder().getShippingAddress().getRegion());
                                transaction.setShippingCity(userInitiatedPayResponse.getBody().getOrder().getShippingAddress().getCity());
                            }
                        }

                        // Buyer details
                        if(userInitiatedPayResponse.getBody().getOrder().getBuyer() != null && userInitiatedPayResponse.getBody().getOrder().getBuyer().getBuyerName() != null) {
                            transaction.setBuyerFullName(userInitiatedPayResponse.getBody().getOrder().getBuyer().getBuyerName().getFullName());
                        }
                    }

                        // Set payment details
                        if(userInitiatedPayResponse.getBody().getAcquirerId() != null){
                            transaction.setAcquirerId(userInitiatedPayResponse.getBody().getAcquirerId());
                        }
                        
                        if(userInitiatedPayResponse.getBody().getPspId() != null){
                            transaction.setPspId(userInitiatedPayResponse.getBody().getPspId());
                        }
                        
                        if(userInitiatedPayResponse.getBody().getPaymentExpiryTime() != null){
                            transaction.setPaymentExpiryTime(userInitiatedPayResponse.getBody().getPaymentExpiryTime());
                        }
                        
                        
                        if (userInitiatedPayResponse.getBody().getPaymentAmount() != null) {
                            transaction.setPaymentAmount(userInitiatedPayResponse.getBody().getPaymentAmount().getValue());
                            transaction.setPaymentAmountCurrency(userInitiatedPayResponse.getBody().getPaymentAmount().getCurrency());
                        }

                        if (userInitiatedPayResponse.getBody().getPayToAmount() != null) {
                            transaction.setPayToAmount(userInitiatedPayResponse.getBody().getPayToAmount().getValue());
                            transaction.setPayToAmountCurrency(userInitiatedPayResponse.getBody().getPayToAmount().getCurrency());
                        }

                        if(userInitiatedPayResponse.getBody().getPaymentQuote() != null) {
                            transaction.setPaymentQuoteId(userInitiatedPayResponse.getBody().getPaymentQuote().getQuoteId());
                            transaction.setPaymentQuoteCurrencyPair(userInitiatedPayResponse.getBody().getPaymentQuote().getQuoteCurrencyPair());
                            transaction.setPaymentQuotePrice(userInitiatedPayResponse.getBody().getPaymentQuote().getQuotePrice());
                        }

                        if(userInitiatedPayResponse.getBody().getSurchargeInfo() != null) {
                            if(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeAmount() != null) {
                                transaction.setSurchargeAmount(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeAmount().getValue());
                                transaction.setSurchargeAmountCurrency(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeAmount().getCurrency());
                            }
                            if(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeQuote() != null) {
                                transaction.setSurchargeQuoteId(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeQuote().getQuoteId());
                                transaction.setSurchargeQuoteCurrencyPair(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeQuote().getQuoteCurrencyPair());
                                transaction.setSurchargeQuotePrice(userInitiatedPayResponse.getBody().getSurchargeInfo().getSurchargeQuote().getQuotePrice());
                            }
                        }

                        if(userInitiatedPayResponse.getBody().getPaymentFactor() != null) {
                            transaction.setIsInStorePayment(Boolean.parseBoolean(userInitiatedPayResponse.getBody().getPaymentFactor().getIsInStorePayment()));
                        }

                        if(userInitiatedPayResponse.getBody().getPaymentPromoInfo() != null && userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails() != null) {
                            transaction.setPromoId(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoId());
                            transaction.setPromoType(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoType());
                            transaction.setPromoName(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getPromoName());
                            if(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount() != null) {
                                transaction.setSavingAmount(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount().getValue());
                                transaction.setSavingAmountCurrency(userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount().getCurrency());
                            }
                        }

                        transaction.setUserId(userInitiatedPayRequest.getCustomerId());
                        transaction.setTransactionType("PAYMENT");
                        transaction.setTransactionStatus("PENDING");
                        transaction.setPaymentDescription("Payment initiated");


                        logInsertOperation(transaction);

                        // Save transaction.
                        // `save()` is enough: TransactionInfo has an assigned @Id (never null),
                        // so Spring Data routes it through entityManager.merge(), which already
                        // puts a managed copy in the persistence context. Calling
                        // entityManager.persist(transaction) on the original instance afterwards
                        // attached a second object with the same identifier and aborted the whole
                        // request with NonUniqueObjectException ("A different object with the same
                        // identifier value was already associated with the session:
                        // [TransactionInfo#1]"). Every other save site in this class uses save()
                        // alone; this one now matches them. See runbook S12.
                        TransactionInfo savedTransaction = transactionRepository.save(transaction);
                        entityManager.flush();

                        // Log the result of the insert operation
                        logger.info("INSERT operation completed:");
                        logger.info("Rows affected: 1");
                        logger.info("Inserted transaction ID: {}", savedTransaction.getPaymentRequestId());
                        logger.info("Transaction status: {}", savedTransaction.getTransactionStatus());
                        
                        logger.info("Transaction created successfully with ID(MPP): {}", transaction.getTransactionId());
                        logger.info("Transaction saved successfully with ID(A+): {}", savedTransaction.getPaymentRequestId());
                
                        response.setStatus("SUCCESS");
                        response.setMessage("QR code processed successfully");
                        
                        // Set merchant information if available
                        if (userInitiatedPayResponse.getBody().getOrder() != null && 
                            userInitiatedPayResponse.getBody().getOrder().getMerchant() != null) {
                            response.setMerchantName(userInitiatedPayResponse.getBody().getOrder().getMerchant().getMerchantName());
                        }
                        
                        // Set order amount with currency if available
                        if (userInitiatedPayResponse.getBody().getOrder() != null && 
                            userInitiatedPayResponse.getBody().getOrder().getOrderAmount() != null) {
                            String orderAmount = userInitiatedPayResponse.getBody().getOrder().getOrderAmount().getValue() + " " + 
                                               userInitiatedPayResponse.getBody().getOrder().getOrderAmount().getCurrency();
                            String paymentAmount = "";
                            if (userInitiatedPayResponse.getBody().getPaymentAmount() != null) {
                                paymentAmount = "(" + userInitiatedPayResponse.getBody().getPaymentAmount().getValue() + " " + 
                                              userInitiatedPayResponse.getBody().getPaymentAmount().getCurrency() + ")";
                            }
                            response.setOrderAmount(orderAmount + " " + paymentAmount);
                        }
                        
                        // Set exchange rate if available
                        if (userInitiatedPayResponse.getBody().getPaymentQuote() != null) {
                            String currencyPair = userInitiatedPayResponse.getBody().getPaymentQuote().getQuoteCurrencyPair();
                            String quotePrice = userInitiatedPayResponse.getBody().getPaymentQuote().getQuotePrice();
                            if (currencyPair != null && quotePrice != null) {
                                String[] currencies = currencyPair.split("/");
                                response.setExchangeRate("1 " + currencies[0] + " = " + quotePrice + " " + currencies[1]);
                            }
                        }
                        
                        // Set Alipay+ discount if available
                        if (userInitiatedPayResponse.getBody().getPaymentPromoInfo() != null && 
                            userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails() != null &&
                            userInitiatedPayResponse.getBody().getPaymentPromoInfo().getPaymentPromoDetails().get(0).getSavingsAmount() != null) {
                            String discount = userInitiatedPayResponse.getBody().getPaymentPromoInfo()
                                .getPaymentPromoDetails().get(0).getSavingsAmount().getValue() + " " +
                                userInitiatedPayResponse.getBody().getPaymentPromoInfo()
                                .getPaymentPromoDetails().get(0).getSavingsAmount().getCurrency();
                            response.setAlipayDiscount(discount);
                        }
                        
                        // Set total to pay if available
                        if (userInitiatedPayResponse.getBody().getPayToAmount() != null) {
                            String totalToPay = userInitiatedPayResponse.getBody().getPayToAmount().getValue() + " " + 
                                              userInitiatedPayResponse.getBody().getPayToAmount().getCurrency();
                            response.setTotalToPay(totalToPay);
                        }
                        
                        // Store payment request ID for later use
                        response.setPaymentRequestId(userInitiatedPayResponse.getBody().getPaymentRequestId());
                        response.setTransactionId(transaction.getTransactionId().toString());

                        ActionForm actionForm = userInitiatedPayResponse.getBody().getActionForm();
                        if (actionForm == null) {
                            throw new PaymentProcessingException("ACTION_NOT_SUPPORTED",
                                    "userInitiatedPay returned no actionForm");
                        }
                        String actionType = actionForm.getActionType();
                        if ("HANDLE_BY_PSP".equals(actionType)) {
                            // Return response to FE, to render the payment confirmation page.
                            response.setStatus("HANDLE_BY_PSP");
                            response.setMessage("Confirm the payment on GoldPay");
                            response.setCodeType(payBody.getCodeType());
                            return response;
                        }
                        if ("HANDLE_BY_SDK".equals(actionType)) {
                            // Return info to FE; FE must hand the payload back to the SDK.
                            response.setStatus("HANDLE_BY_SDK");
                            response.setMessage("Please handle payment using SDK");

                            Object sdkActionPayload = actionForm.getSdkActionPayload();
                            if (sdkActionPayload != null) {
                                response.setSdkActionPayload(sdkActionPayload instanceof String
                                        ? (String) sdkActionPayload
                                        : objectMapper.writeValueAsString(sdkActionPayload));
                            }

                            logger.info("HANDLE_BY_SDK action detected, sdkActionPayload={}", response.getSdkActionPayload());
                            return response;
                        }
                        throw new PaymentProcessingException("ACTION_NOT_SUPPORTED",
                                "Unsupported actionType=" + actionType + " (codeType=" + userInitiatedPayResponse.getBody().getCodeType() + ")");
                    } else if ("OPEN_URL".equals(postAction)) {
                        // Populate response with URL redirect information
                        response.setStatus("REDIRECT");
                        response.setMessage("Redirect to external URL for payment");
                        
                        // Handle acDecodeConfig - parse JSON string to Map
                        Object acDecodeConfigObj = result.getAcDecodeConfig();
                        if (acDecodeConfigObj != null) {
                            try {
                                if (acDecodeConfigObj instanceof String) {
                                    // Parse JSON string to Map
                                    @SuppressWarnings("unchecked")
                                    Map<String, Object> acDecodeConfigMap = objectMapper.readValue((String) acDecodeConfigObj, Map.class);
                                    response.setAcDecodeConfig(acDecodeConfigMap);
                                } else if (acDecodeConfigObj instanceof Map) {
                                    @SuppressWarnings("unchecked")
                                    Map<String, Object> acDecodeConfigMap = (Map<String, Object>) acDecodeConfigObj;
                                    response.setAcDecodeConfig(acDecodeConfigMap);
                                } else {
                                    // Convert to Map if needed
                                    @SuppressWarnings("unchecked")
                                    Map<String, Object> convertedMap = objectMapper.convertValue(acDecodeConfigObj, Map.class);
                                    response.setAcDecodeConfig(convertedMap);
                                }
                            } catch (Exception e) {
                                logger.error("Error parsing acDecodeConfig: " + e.getMessage(), e);
                                response.setAcDecodeConfig(null);
                            }
                        }
                        
                        response.setRedirectUrl(result.getRedirectUrl());
                        response.setUserAgent(result.getUserAgent());
                        
                        logger.info("OPEN_URL action detected. Returning redirect response.");
                        logger.info("AcDecodeConfig: {}", result.getAcDecodeConfig());
                        logger.info("RedirectUrl: {}", result.getRedirectUrl());
                        logger.info("UserAgent: {}", result.getUserAgent());
                        
                        return response;
                    }

                    // Supported code, but an action this demo cannot perform.
                    throw new PaymentProcessingException("ACTION_NOT_SUPPORTED",
                            "Unsupported postCodeMatchActionType=" + postAction);
        } catch (PaymentProcessingException e) {
            logger.warn("QR processing rejected [{}]: {}", e.getResultCode(), e.getMessage());
            throw e;
        } catch (Exception e) {
            logger.error("Unexpected error processing QR code", e);
            throw new PaymentProcessingException("PROCESS_FAIL",
                    "Unexpected error processing QR code: " + e.getMessage(), e);
        }
    }

     /**
     * Builds the client response for a failed userInitiatedPay that still carries a
     * HANDLE_BY_SDK action. No transaction row is written: the payment did not start.
     */
    private PaymentResponse sdkActionOnFailure(QRCodeResponse payBody) {
        ActionForm form = payBody.getActionForm();
        if (form == null
                || !"HANDLE_BY_SDK".equals(form.getActionType())
                || form.getSdkActionPayload() == null) {
            return null;
        }
        String payload;
        try {
            payload = form.getSdkActionPayload() instanceof String
                    ? (String) form.getSdkActionPayload()
                    : objectMapper.writeValueAsString(form.getSdkActionPayload());
        } catch (Exception e) {
            logger.error("Could not serialize sdkActionPayload from a failed userInitiatedPay", e);
            return null;
        }

        PaymentResponse response = new PaymentResponse();
        response.setStatus("HANDLE_BY_SDK");
        response.setMessage(payBody.getResult().getResultMessage());
        response.setResultStatus(payBody.getResult().getResultStatus());
        response.setResultCode(payBody.getResult().getResultCode());
        response.setResultMessage(payBody.getResult().getResultMessage());
        response.setCodeType(payBody.getCodeType());
        response.setSdkActionPayload(payload);
        return response;
    }


    @Transactional
    public QRPayResponse completeScanQRPayment(String paymentRequestId) {
        if (isBlank(paymentRequestId)) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "paymentRequestId is required");
        }
        // Find the payment transaction (cancel placeholders share the id).
        List<TransactionInfo> transactions = entityManager
                .createQuery("SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId "
                        + "AND t.transactionType = 'PAYMENT' ORDER BY t.transactionId DESC", TransactionInfo.class)
                .setParameter("paymentRequestId", paymentRequestId)
                .setMaxResults(1)
                .getResultList();

        if (transactions.isEmpty()) {
            throw new PaymentProcessingException("ORDER_NOT_EXIST",
                    "No payment transaction for paymentRequestId=" + paymentRequestId);
        }

        TransactionInfo transaction = transactions.get(0);

        // Idempotency: a repeated confirm must not debit the wallet twice and
        // must not send a second notifyPayment for the same payment.
        if ("SUCCESS".equals(transaction.getTransactionStatus())) {
            logger.info("Payment {} already SUCCESS, returning the stored result", paymentRequestId);
            return buildQRPayResponse(transaction, "Payment successful");
        }
        if ("CANCELLED".equals(transaction.getTransactionStatus())) {
            throw new PaymentProcessingException("ORDER_IS_CLOSED",
                    "Payment " + paymentRequestId + " was cancelled");
        }

        //Update User Balance
        String userQuery = "SELECT u FROM UserInfo u WHERE u.id = :userId";
        Query userSearchQuery = entityManager.createQuery(userQuery);
        userSearchQuery.setParameter("userId", transaction.getUserId());
        List<UserInfo> userInfo = userSearchQuery.getResultList();
        logQueryResults(userQuery, new Object[]{transaction.getUserId()}, userInfo.size(), userInfo);

        if (userInfo == null || userInfo.isEmpty()) {
            throw new PaymentProcessingException("USER_NOT_EXIST",
                    "User " + transaction.getUserId() + " no longer exists");
        }

        BigDecimal surchargeAmount = BigDecimal.ZERO;
        BigDecimal paymentToAmount = BigDecimal.ZERO;

        if(transaction.getSurchargeAmount() != null && transaction.getSurchargeAmountCurrency() != null) {
            surchargeAmount = CustomFunction.formatCurrency(transaction.getSurchargeAmountCurrency(), transaction.getSurchargeAmount());
        }
        if(transaction.getPayToAmount() != null && transaction.getPayToAmountCurrency() != null) {
            paymentToAmount = CustomFunction.formatCurrency(transaction.getPayToAmountCurrency(), transaction.getPayToAmount());
        }

        // Same rule as /api/pay: the user pays payToAmount plus any surcharge.
        BigDecimal amountToDeduct = paymentToAmount.add(surchargeAmount);
        BigDecimal override = demoSettings.getAmountOverride();
        if (override != null) {
            logger.warn("Demo amount override active: charging {} instead of {} for {}",
                    override, amountToDeduct, paymentRequestId);
            amountToDeduct = override;
        }
        if (amountToDeduct.compareTo(BigDecimal.ZERO) <= 0) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    "Nothing to charge: payToAmount=" + transaction.getPayToAmount()
                            + " surcharge=" + transaction.getSurchargeAmount());
        }

        logger.info("Confirming {}: amount={} (payToAmount={}, surcharge={}), balance={}",
                paymentRequestId, amountToDeduct, paymentToAmount, surchargeAmount, userInfo.get(0).getBalance());

        if (userInfo.get(0).getBalance().compareTo(amountToDeduct) < 0) {
            markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                    "USER_BALANCE_NOT_ENOUGH", "USER_BALANCE_NOT_ENOUGH");
            publishNotification(transaction, "USER_BALANCE_NOT_ENOUGH", "F", "USER_BALANCE_NOT_ENOUGH");
            return buildQRPayResponse(transaction, "User Balance Not Enough", "F", "USER_BALANCE_NOT_ENOUGH");
        }

        BigDecimal newBalance = userInfo.get(0).getBalance().subtract(amountToDeduct);
        if (userRepository.updateBalance(userInfo.get(0).getId(), newBalance) == 0) {
            throw new PaymentProcessingException("USER_NOT_EXIST",
                    "Balance update failed for user " + transaction.getUserId());
        }
        logger.info("Debited {} from user {}; new balance {}", amountToDeduct, transaction.getUserId(), newBalance);

        markTransaction(transaction.getPaymentRequestId(), transaction.getUserId(),
                "SUCCESS", "Payment processed successfully");
        transaction.setTransactionStatus("SUCCESS");
        transaction.setPaymentDescription("Payment processed successfully");

        publishNotification(transaction, "SUCCESS", "S", "Payment processed successfully");
        return buildQRPayResponse(transaction, "Payment successful");
    }

    /** Builds the result the app shows after confirming a scanned payment. */
    private QRPayResponse buildQRPayResponse(TransactionInfo transaction, String message) {
        return buildQRPayResponse(transaction, message, "S", "SUCCESS");
    }

    private QRPayResponse buildQRPayResponse(TransactionInfo transaction, String message,
                                             String resultStatus, String resultCode) {
        String[] currencies = transaction.getPaymentQuoteCurrencyPair() == null
                ? null
                : transaction.getPaymentQuoteCurrencyPair().split("/");
        String exchangeRate = currencies != null && currencies.length == 2
                ? "1 " + currencies[0] + " = " + transaction.getPaymentQuotePrice() + " " + currencies[1]
                : "";
        String saving = transaction.getSavingAmount() != null && transaction.getSavingAmountCurrency() != null
                ? transaction.getSavingAmount() + " " + transaction.getSavingAmountCurrency()
                : "";
        return new QRPayResponse(
                new QRPayResponse.Result(resultCode, resultStatus, transaction.getPaymentDescription()),
                transaction.getTransactionId().toString(),
                transaction.getInitialTransactionDate(),
                transaction.getUserId(),
                message,
                transaction.getPayToAmount() + " " + transaction.getPayToAmountCurrency(),
                transaction.getOrderAmount() + " " + transaction.getOrderCurrency(),
                exchangeRate,
                saving);
    }

    private void publishNotification(TransactionInfo transaction, String resultCode,
                                     String resultStatus, String resultMessage) {
        payResponse notification = new payResponse();
        notification.setResult(new payResponse.Result());
        notification.getResult().setResultCode(resultCode);
        notification.getResult().setResultStatus(resultStatus);
        notification.getResult().setResultMessage(resultMessage);
        notification.setCustomerId(transaction.getUserId());
        notification.setPaymentId(transaction.getTransactionId().toString());
        notification.setPaymentTime(transaction.getInitialTransactionDate());
        eventPublisher.publishEvent(new PaymentCompletedEvent(transaction.getPaymentRequestId(), notification));
    }
}
