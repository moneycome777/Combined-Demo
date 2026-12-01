/*
2026-12-01 - CN QR handleAction and callback decode flow.
*/

package com.wallet.goldpay.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.goldpay.entity.TransactionInfo;
import com.wallet.goldpay.entity.UserInfo;
import com.wallet.goldpay.exception.PaymentProcessingException;
import com.wallet.goldpay.model.PaymentResponse;
import com.wallet.goldpay.model.QRCodeRequest;
import com.wallet.goldpay.model.QRCodeResponse;
import com.wallet.goldpay.model.pushConfirmRequest;
import com.wallet.goldpay.model.pushNotifyRequest;
import com.wallet.goldpay.model.pushNotifyResponse;
import com.wallet.goldpay.model.pushPaymentResponse;
import com.wallet.goldpay.model.pushPaymentResult;
import com.wallet.goldpay.repository.TransactionRepository;
import com.wallet.goldpay.repository.UserRepository;
import com.wallet.goldpay.sdk.AlipayPlusSDK;
import com.wallet.goldpay.utils.SignatureUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import javax.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import sdk.code.model.request.CodeIdentificationRequest;
import sdk.code.model.result.CodeIdentificationResult;
import sdk.code.service.impl.CodeIdentificationServiceImpl;

/**
 * Push mode (MPP-initiated payment).
 *
 * <pre>
 * scan code → identifyCode → userInitiatedPay (order + amounts)
 *           → GoldPay amount page (this service returns the data, the app renders it)
 *           → pushPayment → Alipay+ → payer
 *           → notifyPushPayment (Alipay+) or inquiryPushPayment (poll)
 * </pre>
 *
 * The wallet debit happens on the final SUCCESS, not when pushPayment is sent:
 * pushPayment only accepts the request, the outcome arrives asynchronously.
 */
@Service
public class PushPaymentService {

    private static final Logger logger = LoggerFactory.getLogger(PushPaymentService.class);
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00"));
    private static final String USER_INITIATED_PAY = "/aps/api/v1/payments/userInitiatedPay";
    private static final String PUSH_PAYMENT = "/aps/api/v1/payments/pushPayment";
    private static final String INQUIRY_PUSH_PAYMENT = "/aps/api/v1/payments/inquiryPushPayment";

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final TransactionRepository transactionRepository;
    private final UserRepository userRepository;
    private final EntityManager entityManager;
    private final SignatureUtils signatureUtils;
    private final AlipayPlusSDK sdk;
    private final RestTemplate restTemplate;
    private final String clientId;
    private final String apiUrl;

    public PushPaymentService(TransactionRepository transactionRepository,
                              UserRepository userRepository,
                              EntityManager entityManager,
                              SignatureUtils signatureUtils,
                              AlipayPlusSDK sdk,
                              RestTemplate restTemplate,
                              @Value("${alipay.client.id}") String clientId,
                              @Value("${alipay.api.url}") String apiUrl) {
        this.transactionRepository = transactionRepository;
        this.userRepository = userRepository;
        this.entityManager = entityManager;
        this.signatureUtils = signatureUtils;
        this.sdk = sdk;
        this.restTemplate = restTemplate;
        this.clientId = clientId;
        this.apiUrl = apiUrl;
    }

    // ---------------------------------------------------------------- prepare

    /**
     * Step 1 of push mode: identify the code, fetch the order from Alipay+, and
     * persist a PENDING row. The returned amounts feed GoldPay's own amount page.
     */
    @Transactional
    public PaymentResponse prepare(QRCodeRequest request) {
        if (request == null || isBlank(request.getCodeValue())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "codeValue is required");
        }
        if (isBlank(request.getCustomerId())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "customerId is required");
        }

        CodeIdentificationServiceImpl service = sdk.getService();
        if (service == null) {
            throw new PaymentProcessingException("QR code service is not initialized");
        }

        // CN order codes reach the wallet with a CN_ORDER_ prefix that Alipay+
        // does not accept on identifyCode/userInitiatedPay.
        String codeValue = request.getCodeValue();
        if (codeValue != null && codeValue.startsWith("CN_ORDER_")) {
            codeValue = codeValue.substring("CN_ORDER_".length());
            request.setCodeValue(codeValue);
            logger.info("push prepare: CN_ORDER_ prefix detected and removed → {}", codeValue);
        }

        CodeIdentificationRequest codeRequest = new CodeIdentificationRequest();
        codeRequest.setCodeValue(codeValue);
        CodeIdentificationResult identified = service.identifyCode(codeRequest);
        if (identified == null || identified.getResult() == null) {
            throw new PaymentProcessingException("CODE_IDENTIFY_FAILED",
                    "No result returned by the code identification service");
        }
        if (!"S".equals(identified.getResult().getResultStatus())) {
            throw new PaymentProcessingException(
                    identified.getResult().getResultCode() == null
                            ? "CODE_IDENTIFY_FAILED" : identified.getResult().getResultCode(),
                    "Code identification failed: " + identified.getResult().getResultMessage());
        }
        if (!Boolean.TRUE.equals(identified.getSupported())) {
            throw new PaymentProcessingException("CODE_NOT_SUPPORTED",
                    "This QR code is not supported by this MPP"
                            + (identified.getPostCodeMatchActionType() == null
                                    ? "" : " (action=" + identified.getPostCodeMatchActionType() + ")"));
        }

        QRCodeResponse order = callUserInitiatedPay(request);
        if (isSdkActionOnFailure(order)) {
            logger.info("push prepare: userInitiatedPay {} → HANDLE_BY_SDK (codeType={}); no payment row created",
                order.getResult().getResultCode(), order.getCodeType());
            return sdkActionOnFailure(order);
        }
        TransactionInfo transaction = buildTransaction(order, request.getCustomerId());
        // A fixed-amount code may only carry orderAmount; the payer still pays it.
        if (isBlank(transaction.getPayToAmount()) && !isBlank(transaction.getOrderAmount())) {
            transaction.setPayToAmount(transaction.getOrderAmount());
            if (isBlank(transaction.getPayToAmountCurrency())) {
                transaction.setPayToAmountCurrency(transaction.getOrderCurrency());
            }
        }
        if (isBlank(transaction.getPaymentAmount()) && !isBlank(transaction.getPayToAmount())) {
            transaction.setPaymentAmount(transaction.getPayToAmount());
            if (isBlank(transaction.getPaymentAmountCurrency())) {
                transaction.setPaymentAmountCurrency(transaction.getPayToAmountCurrency());
            }
        }
        // Entry codes carry no amount: the payer types it in paymentCurrency.
        if (transaction.getPaymentAmountCurrency() == null) {
            transaction.setPaymentAmountCurrency(firstNonBlank(order.getPaymentCurrency(), order.getPayToCurrency()));
        }
        if (transaction.getPayToAmountCurrency() == null) {
            transaction.setPayToAmountCurrency(firstNonBlank(order.getPayToCurrency(), order.getPaymentCurrency()));
        }
        transaction.setPushPaymentId(newPushPaymentId());
        transactionRepository.save(transaction);
        entityManager.flush();

        logger.info("push prepare: paymentRequestId={} pushPaymentId={} orderAmount={} {} payToAmount={} {}",
                transaction.getPaymentRequestId(), transaction.getPushPaymentId(),
                transaction.getOrderAmount(), transaction.getOrderCurrency(),
                transaction.getPayToAmount(), transaction.getPayToAmountCurrency());

        return buildPushReadyResponse(transaction, order);
    }

    /**
     * Alipay+ documents {@code U / UNKNOWN_EXCEPTION} on this API as "decoding is
     * in processing — retry the same request", so a single attempt is too eager.
     */
    private QRCodeResponse callUserInitiatedPay(QRCodeRequest request) {
        QRCodeResponse body = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                body = postSigned(USER_INITIATED_PAY, request, QRCodeResponse.class);
            } catch (Exception e) {
                throw new PaymentProcessingException("PROCESS_FAIL",
                        "userInitiatedPay call failed: " + e.getMessage(), e);
            }
            if (body == null) {
                throw new PaymentProcessingException("PROCESS_FAIL", "userInitiatedPay returned an empty body");
            }
            if (body.getResult() == null) {
                throw new PaymentProcessingException("PROCESS_FAIL", "userInitiatedPay returned no result envelope");
            }
            if ("S".equals(body.getResult().getResultStatus())) {
                return body;
            }
            if(isSdkActionOnFailure(body)) {
                return body;
            }
            boolean retryable = "U".equals(body.getResult().getResultStatus());
            logger.warn("userInitiatedPay attempt {}/3: {} {}",
                    attempt, body.getResult().getResultCode(), body.getResult().getResultMessage());
            if (!retryable || attempt == 3) {
                break;
            }
            try {
                Thread.sleep(400L * attempt);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                break;
            }
        }

        String code = body.getResult().getResultCode();
        String message = body.getResult().getResultMessage();
        if ("UNKNOWN_EXCEPTION".equals(code)) {
            message = "Alipay+ could not decode this code (UNKNOWN_EXCEPTION after 3 attempts). "
                    + "Push mode decodes the scanned code with userInitiatedPay; a code that only "
                    + "works through the Alipay+ client SDK launch (such as an entry page URL) is "
                    + "not decodable here. Try an order code, and check the entry URL still carries "
                    + "the paymentCurrency parameter.";
        }
        throw new PaymentProcessingException(code == null ? "PROCESS_FAIL" : code,
                "userInitiatedPay failed: " + message);
    }

     /**
     * Alipay+ can fail the payment (resultStatus F) and still return a
     * HANDLE_BY_SDK action that the wallet must render, for example the payer's
     * daily-limit page. That is not a backend error: hand the payload to the app.
     */
    private static boolean isSdkActionOnFailure(QRCodeResponse body) {
        if (body == null || body.getResult() == null) {
            return false;
        }
        QRCodeResponse.ActionForm form = body.getActionForm();
        return "F".equals(body.getResult().getResultStatus())
                && form != null
                && "HANDLE_BY_SDK".equals(form.getActionType())
                && form.getSdkActionPayload() != null;
    }

    private PaymentResponse sdkActionOnFailure(QRCodeResponse body) {
        String payload;
        try {
            Object raw = body.getActionForm().getSdkActionPayload();
            payload = raw instanceof String ? (String) raw : objectMapper.writeValueAsString(raw);
        } catch (Exception e) {
            throw new PaymentProcessingException("PROCESS_FAIL",
                    "Could not serialize the sdkActionPayload of a failed userInitiatedPay: " + e.getMessage(), e);
        }

        PaymentResponse response = new PaymentResponse();
        response.setStatus("HANDLE_BY_SDK");
        response.setMessage(body.getResult().getResultMessage());
        response.setResultStatus(body.getResult().getResultStatus());
        response.setResultCode(body.getResult().getResultCode());
        response.setResultMessage(body.getResult().getResultMessage());
        response.setCodeType(body.getCodeType());
        response.setSdkActionPayload(payload);
        return response;
    }

    private TransactionInfo buildTransaction(QRCodeResponse body, String customerId) {
        TransactionInfo tx = new TransactionInfo();
        String now = TIME_FORMATTER.format(Instant.now());
        tx.setPaymentRequestId(body.getPaymentRequestId());
        tx.setInitialTransactionDate(now);
        tx.setUpdateTimestamp(now);
        tx.setUserId(customerId);
        tx.setTransactionType("PAYMENT");
        tx.setTransactionStatus("PENDING");
        tx.setPaymentDescription("Push payment prepared on the GoldPay amount page");
        tx.setAcquirerId(body.getAcquirerId());
        tx.setPspId(body.getPspId());
        tx.setPaymentExpiryTime(body.getPaymentExpiryTime());

        if (body.getOrder() != null) {
            QRCodeResponse.Order order = body.getOrder();
            tx.setReferenceOrderId(order.getReferenceOrderId());
            tx.setOrderDescription(order.getOrderDescription());
            if (order.getOrderAmount() != null) {
                tx.setOrderAmount(order.getOrderAmount().getValue());
                tx.setOrderCurrency(order.getOrderAmount().getCurrency());
            }
            if (order.getMerchant() != null) {
                tx.setReferenceMerchantId(order.getMerchant().getReferenceMerchantId());
                tx.setMerchantMcc(order.getMerchant().getMerchantMCC());
                tx.setMerchantName(order.getMerchant().getMerchantName());
                tx.setMerchantDisplayName(order.getMerchant().getMerchantDisplayName());
                if (order.getMerchant().getMerchantAddress() != null) {
                    tx.setMerchantRegion(order.getMerchant().getMerchantAddress().getRegion());
                    tx.setMerchantCity(order.getMerchant().getMerchantAddress().getCity());
                }
                if (order.getMerchant().getStore() != null) {
                    tx.setReferenceStoreId(order.getMerchant().getStore().getReferenceStoreId());
                    tx.setStoreName(order.getMerchant().getStore().getStoreName());
                    tx.setStoreMcc(order.getMerchant().getStore().getStoreMCC());
                    if (order.getMerchant().getStore().getStoreAddress() != null) {
                        tx.setStoreRegion(order.getMerchant().getStore().getStoreAddress().getRegion());
                        tx.setStoreCity(order.getMerchant().getStore().getStoreAddress().getCity());
                    }
                }
            }
            if (order.getGoods() != null && !order.getGoods().isEmpty()) {
                QRCodeResponse.Order.Goods goods = order.getGoods().get(0);
                tx.setReferenceGoodsId(goods.getReferenceGoodsId());
                tx.setGoodsName(goods.getGoodsName());
                if (goods.getGoodsUnitAmount() != null) {
                    tx.setGoodsUnitAmount(goods.getGoodsUnitAmount().getValue());
                    tx.setGoodsUnitAmountCurrency(goods.getGoodsUnitAmount().getCurrency());
                }
            }
        } else if (body.getMerchant() != null) {
            // Entry codes return the merchant at the top level (no order object).
            QRCodeResponse.Order.Merchant merchant = body.getMerchant();
            tx.setReferenceMerchantId(merchant.getReferenceMerchantId());
            tx.setMerchantMcc(merchant.getMerchantMCC());
            tx.setMerchantName(merchant.getMerchantName());
            tx.setMerchantDisplayName(merchant.getMerchantDisplayName());
            if (merchant.getMerchantAddress() != null) {
                tx.setMerchantRegion(merchant.getMerchantAddress().getRegion());
                tx.setMerchantCity(merchant.getMerchantAddress().getCity());
            }
        }
        if (body.getMinPaymentAmount() != null) {
            tx.setPaymentMinAmount(body.getMinPaymentAmount().getValue());
        }
        if (body.getMaxPaymentAmount() != null) {
            tx.setPaymentMaxAmount(body.getMaxPaymentAmount().getValue());
        }

        if (body.getPaymentAmount() != null) {
            tx.setPaymentAmount(body.getPaymentAmount().getValue());
            tx.setPaymentAmountCurrency(body.getPaymentAmount().getCurrency());
        }
        if (body.getPayToAmount() != null) {
            tx.setPayToAmount(body.getPayToAmount().getValue());
            tx.setPayToAmountCurrency(body.getPayToAmount().getCurrency());
        }
        if (body.getPaymentQuote() != null) {
            tx.setPaymentQuoteId(body.getPaymentQuote().getQuoteId());
            tx.setPaymentQuoteCurrencyPair(body.getPaymentQuote().getQuoteCurrencyPair());
            tx.setPaymentQuotePrice(body.getPaymentQuote().getQuotePrice());
        }
        if (body.getSurchargeInfo() != null) {
            if (body.getSurchargeInfo().getSurchargeAmount() != null) {
                tx.setSurchargeAmount(body.getSurchargeInfo().getSurchargeAmount().getValue());
                tx.setSurchargeAmountCurrency(body.getSurchargeInfo().getSurchargeAmount().getCurrency());
            }
            if (body.getSurchargeInfo().getSurchargeQuote() != null) {
                tx.setSurchargeQuoteId(body.getSurchargeInfo().getSurchargeQuote().getQuoteId());
                tx.setSurchargeQuoteCurrencyPair(body.getSurchargeInfo().getSurchargeQuote().getQuoteCurrencyPair());
                tx.setSurchargeQuotePrice(body.getSurchargeInfo().getSurchargeQuote().getQuotePrice());
            }
        }
        return tx;
    }

    private PaymentResponse buildPushReadyResponse(TransactionInfo tx, QRCodeResponse body) {
        String payToValue = tx.getPayToAmount();
        String payToCurrency = firstNonBlank(tx.getPayToAmountCurrency(), body.getPayToCurrency(),
                tx.getOrderCurrency(), tx.getPaymentAmountCurrency());
        String paymentValue = tx.getPaymentAmount();
        String paymentCurrency = firstNonBlank(tx.getPaymentAmountCurrency(), tx.getOrderCurrency(), payToCurrency);

        boolean fixedAmount = decimalOrZero(payToValue).signum() > 0
                || decimalOrZero(tx.getOrderAmount()).signum() > 0;

        PaymentResponse response = new PaymentResponse();
        response.setStatus("PUSH_READY");
        response.setMode("PUSH");
        response.setMessage(fixedAmount
                ? "Review the order, then send it with pushPayment"
                : "Enter the amount to pay, then send it with pushPayment");
        response.setPushPaymentId(tx.getPushPaymentId());
        response.setPaymentRequestId(tx.getPaymentRequestId());
        response.setTransactionId(tx.getTransactionId() == null ? null : tx.getTransactionId().toString());
        response.setMerchantName(tx.getMerchantName());
        response.setPaymentExpiryTime(tx.getPaymentExpiryTime());

        response.setOrderAmountValue(tx.getOrderAmount());
        response.setOrderCurrency(tx.getOrderCurrency());
        response.setPaymentAmountValue(paymentValue);
        response.setPaymentCurrency(paymentCurrency);
        response.setPayToAmountValue(firstNonBlank(payToValue, tx.getOrderAmount()));
        response.setPayToCurrency(payToCurrency);
        response.setMinAmountValue(tx.getPaymentMinAmount());
        response.setMinAmountCurrency(tx.getPaymentMinAmount() == null ? null : paymentCurrency);
        response.setMaxAmountValue(tx.getPaymentMaxAmount());
        response.setMaxAmountCurrency(tx.getPaymentMaxAmount() == null ? null : paymentCurrency);
        response.setAmountEditable(!fixedAmount);

        // Display helpers kept in the same shape as the pull response.
        if (!isBlank(tx.getOrderAmount())) {
            response.setOrderAmount(tx.getOrderAmount() + " " + nullToEmpty(tx.getOrderCurrency()));
        }
        if (!isBlank(tx.getPayToAmount())) {
            response.setTotalToPay(tx.getPayToAmount() + " " + nullToEmpty(tx.getPayToAmountCurrency()));
        }
        if (tx.getPaymentQuoteCurrencyPair() != null && tx.getPaymentQuotePrice() != null) {
            String[] pair = tx.getPaymentQuoteCurrencyPair().split("/");
            if (pair.length == 2) {
                response.setExchangeRate("1 " + pair[0] + " = " + tx.getPaymentQuotePrice() + " " + pair[1]);
            }
        }
        return response;
    }

    // ---------------------------------------------------------------- confirm

    /** Step 2: the payer confirmed the amount; send pushPayment to Alipay+. */
    @Transactional
    public pushPaymentResult confirm(pushConfirmRequest request) {
        if (request == null || isBlank(request.getPaymentId())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "paymentId is required");
        }
        TransactionInfo tx = findByPushPaymentId(request.getPaymentId());
        if (tx == null) {
            throw new PaymentProcessingException("ORDER_NOT_EXIST",
                    "No push payment for paymentId=" + request.getPaymentId());
        }
        if ("SUCCESS".equals(tx.getTransactionStatus())) {
            logger.info("pushPayment {} already SUCCESS, returning the stored result", request.getPaymentId());
            return toResult(tx, "Payment already succeeded", null);
        }
        if ("CANCELLED".equals(tx.getTransactionStatus())) {
            throw new PaymentProcessingException("ORDER_IS_CLOSED",
                    "Push payment " + request.getPaymentId() + " was cancelled");
        }
        if (isBlank(tx.getPaymentRequestId())) {
            throw new PaymentProcessingException("ORDER_NOT_EXIST",
                    "Push payment " + request.getPaymentId() + " has no Alipay+ paymentRequestId");
        }

        String paymentCurrency = firstNonBlank(tx.getPaymentAmountCurrency(), tx.getPayToAmountCurrency());
        String amount = firstNonBlank(request.getAmount(), tx.getPaymentAmount(), tx.getPayToAmount());
        String currency = firstNonBlank(request.getCurrency(), paymentCurrency);
        if (isBlank(amount)) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    "amount is required: this code carries no fixed amount");
        }
        BigDecimal amountValue = parseAmount(amount, "amount");
        if (!isBlank(paymentCurrency) && !isBlank(currency)
                && !paymentCurrency.equalsIgnoreCase(currency.trim())) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    "currency must be " + paymentCurrency + " for this payment");
        }
        if (!isBlank(tx.getPaymentMinAmount()) && amountValue.compareTo(parseAmount(tx.getPaymentMinAmount(), "min")) < 0) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    "amount must be at least " + tx.getPaymentMinAmount() + " " + nullToEmpty(currency));
        }
        if (!isBlank(tx.getPaymentMaxAmount()) && amountValue.compareTo(parseAmount(tx.getPaymentMaxAmount(), "max")) > 0) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    "amount must be at most " + tx.getPaymentMaxAmount() + " " + nullToEmpty(currency));
        }

        tx.setPaymentAmount(amount.trim());
        tx.setPaymentAmountCurrency(currency);
        String payTo = resolvePayToAmount(tx, request, amount, currency);
        tx.setPayToAmount(payTo);
        if (isBlank(tx.getPayToAmountCurrency())) {
            tx.setPayToAmountCurrency(currency);
        }
        tx.setUpdateTimestamp(TIME_FORMATTER.format(Instant.now()));
        tx.setPaymentDescription("pushPayment sent to Alipay+");
        transactionRepository.save(tx);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentId", tx.getPushPaymentId());
        body.put("paymentRequestId", tx.getPaymentRequestId());
        body.put("customerId", tx.getUserId());
        body.put("paymentAmount", amountOf(tx.getPaymentAmount(), tx.getPaymentAmountCurrency()));
        body.put("payToAmount", amountOf(tx.getPayToAmount(), tx.getPayToAmountCurrency()));
        body.put("paymentTime", tx.getUpdateTimestamp());

        logger.info("pushPayment: paymentId={} paymentRequestId={} amount={} {}",
                tx.getPushPaymentId(), tx.getPaymentRequestId(), tx.getPayToAmount(), tx.getPayToAmountCurrency());

        pushPaymentResponse response;
        try {
            response = postSigned(PUSH_PAYMENT, body, pushPaymentResponse.class);
        } catch (JsonProcessingException e) {
            throw new PaymentProcessingException("PROCESS_FAIL",
                    "Could not serialize pushPayment: " + e.getMessage(), e);
        } catch (Exception e) {
            // The call may have reached Alipay+. Keep PENDING so the same
            // paymentId can be retried (it is the idempotency key there).
            tx.setPaymentDescription("pushPayment call failed; retry with the same paymentId");
            transactionRepository.save(tx);
            logger.error("pushPayment call failed for {}: {}", tx.getPushPaymentId(), e.getMessage());
            throw new PaymentProcessingException("PROCESS_FAIL",
                    "pushPayment call failed: " + e.getMessage(), e);
        }

        if (response == null || response.getResult() == null) {
            tx.setPaymentDescription("pushPayment returned an empty result; awaiting notifyPushPayment");
            transactionRepository.save(tx);
            return toResult(tx, "Alipay+ accepted the call but returned no result; waiting for notifyPushPayment", null);
        }

        String resultStatus = response.getResult().getResultStatus();
        String resultCode = response.getResult().getResultCode();
        String resultMessage = response.getResult().getResultMessage();
        logger.info("pushPayment response: status={} code={} message={} acquirerId={} pspId={}",
                resultStatus, resultCode, resultMessage, response.getAcquirerId(), response.getPspId());

        if (response.getAcquirerId() != null) {
            tx.setAcquirerId(response.getAcquirerId());
        }
        if (response.getPspId() != null) {
            tx.setPspId(response.getPspId());
        }

        String message;
        if ("F".equals(resultStatus)) {
            tx.setTransactionStatus("FAILED");
            tx.setPaymentDescription("pushPayment rejected by Alipay+: "
                    + (resultCode == null ? "FAILED" : resultCode));
            message = resultMessage == null ? "Alipay+ rejected the push payment" : resultMessage;
        } else if ("U".equals(resultStatus) || "PAYMENT_IN_PROCESS".equals(resultCode)) {
            tx.setPaymentDescription("Alipay+ is processing the push payment; awaiting notifyPushPayment");
            message = "Alipay+ is processing the payment";
        } else {
            tx.setPaymentDescription("pushPayment accepted; awaiting notifyPushPayment");
            message = "Push payment sent to Alipay+. Waiting for the payer's result.";
        }
        tx.setUpdateTimestamp(TIME_FORMATTER.format(Instant.now()));
        transactionRepository.save(tx);

        pushPaymentResult.Result raw = new pushPaymentResult.Result();
        raw.setResultCode(resultCode);
        raw.setResultStatus(resultStatus);
        raw.setResultMessage(resultMessage);
        return toResult(tx, message, raw);
    }

    // ----------------------------------------------------------------- notify

    /** Alipay+ → MPP: final result. Must be acknowledged or Alipay+ retries. */
    @Transactional
    public pushNotifyResponse handleNotification(pushNotifyRequest request) {
        if (request == null || (isBlank(request.getPaymentId()) && isBlank(request.getPaymentRequestId()))) {
            logger.warn("notifyPushPayment rejected: paymentId and paymentRequestId are missing");
            return new pushNotifyResponse("PARAM_ILLEGAL", "F", "paymentId or paymentRequestId is required");
        }

        TransactionInfo tx = isBlank(request.getPaymentId())
                ? findByPaymentRequestId(request.getPaymentRequestId())
                : findByPushPaymentId(request.getPaymentId());
        if (tx == null) {
            logger.warn("notifyPushPayment: no transaction for paymentId={} paymentRequestId={}",
                    request.getPaymentId(), request.getPaymentRequestId());
            return new pushNotifyResponse("ORDER_NOT_EXIST", "F",
                    "No transaction for paymentId=" + request.getPaymentId());
        }

        String status = request.getPaymentResult() == null ? null : request.getPaymentResult().getResultStatus();
        String code = request.getPaymentResult() == null ? null : request.getPaymentResult().getResultCode();
        String message = request.getPaymentResult() == null ? null : request.getPaymentResult().getResultMessage();
        boolean success = "S".equalsIgnoreCase(status) || "SUCCESS".equalsIgnoreCase(status)
                || "SUCCESS".equalsIgnoreCase(code) || "S".equalsIgnoreCase(code);

        logger.info("notifyPushPayment: paymentId={} result={}/{} \"{}\"",
                tx.getPushPaymentId(), status, code, message);

        if (success) {
            if ("SUCCESS".equals(tx.getTransactionStatus())) {
                logger.info("notifyPushPayment: {} already SUCCESS, acknowledging again", tx.getPushPaymentId());
                return new pushNotifyResponse("SUCCESS", "S", "success");
            }
            String debitFailure = debitWallet(tx);
            if (debitFailure != null) {
                markFailed(tx, debitFailure, debitFailureMessage(debitFailure));
            } else {
                tx.setTransactionStatus("SUCCESS");
                tx.setPaymentDescription("Push payment succeeded (notifyPushPayment)");
                tx.setPaymentTime(firstNonBlank(request.getPaymentTime(), TIME_FORMATTER.format(Instant.now())));
                tx.setUpdateTimestamp(TIME_FORMATTER.format(Instant.now()));
                transactionRepository.save(tx);
            }
        } else if (!"SUCCESS".equals(tx.getTransactionStatus())) {
            markFailed(tx, isBlank(code) ? "PROCESS_FAIL" : code,
                    isBlank(message) ? "Push payment failed (notifyPushPayment)" : message);
        } else {
            logger.warn("notifyPushPayment: ignoring failure for already-SUCCESS payment {}", tx.getPushPaymentId());
        }

        return new pushNotifyResponse("SUCCESS", "S", "success");
    }

    // ---------------------------------------------------------------- inquiry

    /** Polls Alipay+ for a push payment whose notify has not arrived yet. */
    @Transactional
    public pushPaymentResult inquire(String paymentId) {
        if (isBlank(paymentId)) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "paymentId is required");
        }
        TransactionInfo tx = findByPushPaymentId(paymentId);
        if (tx == null) {
            throw new PaymentProcessingException("ORDER_NOT_EXIST", "No push payment for paymentId=" + paymentId);
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("paymentId", tx.getPushPaymentId());
        body.put("paymentRequestId", tx.getPaymentRequestId());

        logger.info("inquiryPushPayment: paymentId={}", tx.getPushPaymentId());
        Map<?, ?> response;
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> sent = postSigned(INQUIRY_PUSH_PAYMENT, body, Map.class);
            response = sent;
        } catch (Exception e) {
            logger.error("inquiryPushPayment failed for {}: {}", tx.getPushPaymentId(), e.getMessage());
            throw new PaymentProcessingException("PROCESS_FAIL",
                    "inquiryPushPayment failed: " + e.getMessage(), e);
        }

        pushPaymentResult.Result raw = new pushPaymentResult.Result();
        Map<?, ?> envelope = asMap(response == null ? null : response.get("result"));
        if (envelope != null) {
            raw.setResultCode(stringValue(envelope.get("resultCode")));
            raw.setResultStatus(stringValue(envelope.get("resultStatus")));
            raw.setResultMessage(stringValue(envelope.get("resultMessage")));
        }
        if (response != null) {
            logger.info("inquiryPushPayment response: {}", safeJson(response));
        }

        String finalStatus = paymentStatusOf(response);
        if (finalStatus == null) {
            // A failed envelope means Alipay+ rejected the inquiry itself; the
            // payment state is unknown, so the local row stays PENDING.
            if ("F".equalsIgnoreCase(raw.getResultStatus()) && !isBlank(raw.getResultCode())) {
                return toResult(tx, "inquiryPushPayment rejected [" + raw.getResultCode() + "]: "
                        + firstNonBlank(raw.getResultMessage(), "Alipay+ could not find this payment"), raw);
            }
            return toResult(tx, "Alipay+ has not reached a final result yet", raw);
        }
        if ("S".equalsIgnoreCase(finalStatus)) {
            if (!"SUCCESS".equals(tx.getTransactionStatus())) {
                String debitFailure = debitWallet(tx);
                if (debitFailure == null) {
                    tx.setTransactionStatus("SUCCESS");
                    tx.setPaymentDescription("Push payment succeeded (inquiryPushPayment)");
                    tx.setPaymentTime(firstNonBlank(stringValue(response.get("paymentTime")),
                            TIME_FORMATTER.format(Instant.now())));
                    tx.setUpdateTimestamp(TIME_FORMATTER.format(Instant.now()));
                    transactionRepository.save(tx);
                } else {
                    markFailed(tx, debitFailure, debitFailureMessage(debitFailure));
                }
            }
            return toResult(tx, "Push payment succeeded", raw);
        }
        if ("F".equalsIgnoreCase(finalStatus)) {
            if (!"SUCCESS".equals(tx.getTransactionStatus())) {
                markFailed(tx, "PROCESS_FAIL", "Push payment failed (inquiryPushPayment)");
            }
            return toResult(tx, "Push payment failed", raw);
        }
        return toResult(tx, "Alipay+ reports the payment is still processing", raw);
    }

    /** Local status only; no Alipay+ call, safe for the app to poll. */
    public pushPaymentResult status(String paymentId) {
        if (isBlank(paymentId)) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", "paymentId is required");
        }
        TransactionInfo tx = findByPushPaymentId(paymentId);
        if (tx == null) {
            throw new PaymentProcessingException("ORDER_NOT_EXIST", "No push payment for paymentId=" + paymentId);
        }
        return toResult(tx, tx.getPaymentDescription(), null);
    }

    // ---------------------------------------------------------------- helpers

    /** Debits the wallet. Returns null on success, or the failure code for markFailed. */
    private String debitWallet(TransactionInfo tx) {
        if (isBlank(tx.getPayToAmount())) {
            logger.error("Cannot debit push payment {}: payToAmount is missing", tx.getPushPaymentId());
            return "PAY_TO_AMOUNT_MISSING";
        }
        BigDecimal amount = new BigDecimal(tx.getPayToAmount());
        // payToAmount/surchargeAmount are already in wallet (major) units here.
        if (!isBlank(tx.getSurchargeAmount())) {
            amount = amount.add(decimalOrZero(tx.getSurchargeAmount()));
        }

        List<UserInfo> users = userRepository.findByUserIdCustom(tx.getUserId());
        if (users.isEmpty()) {
            logger.error("Cannot debit push payment {}: user {} not found", tx.getPushPaymentId(), tx.getUserId());
            return "USER_NOT_FOUND";
        }
        UserInfo user = users.get(0);
        if (user.getBalance().compareTo(amount) < 0) {
            logger.warn("Push payment {} needs {} but user {} only has {}",
                    tx.getPushPaymentId(), amount, user.getId(), user.getBalance());
            return "USER_BALANCE_NOT_ENOUGH";
        }
        BigDecimal newBalance = user.getBalance().subtract(amount);
        if (userRepository.updateBalance(user.getId(), newBalance) == 0) {
            logger.error("Balance update returned 0 rows for user {}", user.getId());
            return "BALANCE_UPDATE_FAILED";
        }
        logger.info("pushPayment {} debited {} from user {}; new balance {}",
                tx.getPushPaymentId(), amount, user.getId(), newBalance);
        return null;
    }

    private static String debitFailureMessage(String code) {
        switch (code) {
            case "USER_BALANCE_NOT_ENOUGH":
                return "Wallet balance is not enough for this push payment";
            case "PAY_TO_AMOUNT_MISSING":
                return "This push payment has no payToAmount, so the wallet cannot be debited";
            case "USER_NOT_FOUND":
                return "No wallet customer matches this push payment";
            default:
                return "The wallet balance could not be updated";
        }
    }

    private void markFailed(TransactionInfo tx, String code, String description) {
        tx.setTransactionStatus("FAILED");
        tx.setPaymentDescription(description + " [" + code + "]");
        tx.setUpdateTimestamp(TIME_FORMATTER.format(Instant.now()));
        transactionRepository.save(tx);
        logger.warn("pushPayment {} failed [{}]: {}", tx.getPushPaymentId(), code, description);
    }

    private TransactionInfo findByPushPaymentId(String pushPaymentId) {
        List<TransactionInfo> rows = entityManager.createQuery(
                        "SELECT t FROM TransactionInfo t WHERE t.pushPaymentId = :id "
                                + "AND t.transactionType = 'PAYMENT' ORDER BY t.transactionId DESC",
                        TransactionInfo.class)
                .setParameter("id", pushPaymentId)
                .setMaxResults(1)
                .getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private TransactionInfo findByPaymentRequestId(String paymentRequestId) {
        List<TransactionInfo> rows = entityManager.createQuery(
                        "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :id "
                                + "AND t.transactionType = 'PAYMENT' ORDER BY t.transactionId DESC",
                        TransactionInfo.class)
                .setParameter("id", paymentRequestId)
                .setMaxResults(1)
                .getResultList();
        return rows.isEmpty() ? null : rows.get(0);
    }

    private pushPaymentResult toResult(TransactionInfo tx, String message, pushPaymentResult.Result raw) {
        pushPaymentResult result = new pushPaymentResult();
        result.setStatus(tx.getTransactionStatus());
        result.setMessage(message);
        result.setPaymentId(tx.getPushPaymentId());
        result.setPaymentRequestId(tx.getPaymentRequestId());
        result.setCustomerId(tx.getUserId());
        result.setAmount(tx.getPayToAmount());
        result.setCurrency(tx.getPayToAmountCurrency());
        result.setPaymentTime(tx.getPaymentTime() == null
                ? tx.getInitialTransactionDate() : tx.getPaymentTime());
        result.setTransactionId(tx.getTransactionId() == null ? null : tx.getTransactionId().toString());
        result.setResult(raw);
        return result;
    }

    private <T> T postSigned(String path, Object body, Class<T> responseType) throws Exception {
        String requestTime = TIME_FORMATTER.format(Instant.now());
        String json = objectMapper.writeValueAsString(body);
        String signature = signatureUtils.generateSignature("POST", path, requestTime, json);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Request-Time", requestTime);
        headers.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
        headers.set("Client-Id", clientId);

        logger.info("POST {} body={}", path, json);
        ResponseEntity<T> response = restTemplate.exchange(
                apiUrl + path, HttpMethod.POST, new HttpEntity<>(body, headers), responseType);
        if (response.getBody() == null) {
            logger.warn("POST {} returned an empty body (HTTP {})", path, response.getStatusCodeValue());
        }
        return response.getBody();
    }

    /**
     * Wallet-side amount for pushPayment. Same-currency payments mirror the typed
     * amount; for a cross-currency order code Alipay+ already quoted payToAmount;
     * otherwise the quote on the prepared order converts it.
     */
    private String resolvePayToAmount(TransactionInfo tx, pushConfirmRequest request,
                                      String amount, String currency) {
        if (isBlank(tx.getPayToAmountCurrency()) || equalsIgnoreCase(tx.getPayToAmountCurrency(), currency)) {
            return amount.trim();
        }
        if (!isBlank(request.getPayAmount())) {
            parseAmount(request.getPayAmount(), "payAmount");
            return request.getPayAmount().trim();
        }
        if (!isBlank(tx.getPayToAmount())
                && (isBlank(request.getAmount()) || equalsIgnoreCase(request.getAmount(), tx.getPaymentAmount()))) {
            return tx.getPayToAmount();
        }
        String pair = tx.getPaymentQuoteCurrencyPair();
        String price = tx.getPaymentQuotePrice();
        if (!isBlank(pair) && !isBlank(price) && pair.contains("/")) {
            String[] legs = pair.split("/");
            if (legs.length == 2 && equalsIgnoreCase(legs[0], currency)
                    && equalsIgnoreCase(legs[1], tx.getPayToAmountCurrency())) {
                BigDecimal converted = parseAmount(amount, "amount")
                        .multiply(new BigDecimal(price.trim()))
                        .setScale(2, java.math.RoundingMode.HALF_UP);
                logger.info("payToAmount converted with the Alipay+ quote: {} {} x {} = {} {}",
                        amount, currency, price, converted, tx.getPayToAmountCurrency());
                return converted.toPlainString();
            }
        }
        throw new PaymentProcessingException("PARAM_ILLEGAL",
                "payAmount is required: currency is " + currency
                        + " but the wallet pays in " + tx.getPayToAmountCurrency());
    }

    private static BigDecimal parseAmount(String value, String field) {
        BigDecimal parsed;
        try {
            parsed = new BigDecimal(value == null ? "" : value.trim());
        } catch (NumberFormatException e) {
            throw new PaymentProcessingException("PARAM_ILLEGAL",
                    field + " must be a number: " + value);
        }
        if (parsed.signum() <= 0) {
            throw new PaymentProcessingException("PARAM_ILLEGAL", field + " must be greater than zero");
        }
        return parsed;
    }

    private static BigDecimal decimalOrZero(String value) {
        if (isBlank(value)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String newPushPaymentId() {
        return "GP" + DateTimeFormatter.ofPattern("yyyyMMddHHmmss")
                .withZone(ZoneOffset.of("+08:00")).format(Instant.now())
                + String.format("%04d", ThreadLocalRandom.current().nextInt(10_000));
    }

    private static Map<String, String> amountOf(String value, String currency) {
        Map<String, String> amount = new LinkedHashMap<>();
        amount.put("value", value);
        amount.put("currency", currency);
        return amount;
    }

    /** Reads paymentResult.resultStatus from inquiryPushPayment, whose shape varies. */
    private static String paymentStatusOf(Map<?, ?> response) {
        if (response == null) {
            return null;
        }
        Object paymentResult = response.get("paymentResult");
        if (paymentResult instanceof Map) {
            Map<?, ?> nested = (Map<?, ?>) paymentResult;
            String status = stringValue(nested.get("resultStatus"));
            if (!isBlank(status)) {
                return status;
            }
            return stringValue(nested.get("resultCode"));
        }
        if (paymentResult instanceof String) {
            return (String) paymentResult;
        }
        return stringValue(response.get("paymentResultStatus"));
    }

    private String safeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return String.valueOf(value);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<?, ?> asMap(Object value) {
        return value instanceof Map ? (Map<?, ?>) value : null;
    }

    private static String stringValue(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static boolean equalsIgnoreCase(String left, String right) {
        return left == null ? right == null : right != null && left.equalsIgnoreCase(right);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (!isBlank(value)) {
                return value;
            }
        }
        return null;
    }
}
