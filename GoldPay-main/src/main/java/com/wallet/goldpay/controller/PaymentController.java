package com.wallet.goldpay.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.context.ApplicationEventPublisher;
import com.wallet.goldpay.entity.TransactionInfo;
import com.wallet.goldpay.model.payRequest;
import com.wallet.goldpay.model.payResponse;
import com.wallet.goldpay.model.refundRequest;
import com.wallet.goldpay.model.refundResponse;
import com.wallet.goldpay.model.cancelRequest;
import com.wallet.goldpay.model.cancelResponse;
import com.wallet.goldpay.service.PaymentService;
import com.wallet.goldpay.service.PushPaymentService;
import com.wallet.goldpay.portal.DemoSettings;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import javax.persistence.EntityManager;
import javax.persistence.Query;

import java.util.List;
import java.time.Instant;
import com.wallet.goldpay.utils.SignatureUtils;
import java.time.format.DateTimeFormatter;
import java.time.ZoneOffset;
import com.wallet.goldpay.model.inquiryResponse;
import com.wallet.goldpay.event.PaymentCompletedEvent;
import com.wallet.goldpay.model.QRCodeRequest;
import com.wallet.goldpay.model.QRPayRequest;
import com.wallet.goldpay.model.QRPayResponse;
import com.wallet.goldpay.model.PaymentResponse;
import com.wallet.goldpay.exception.PaymentProcessingException;
import com.wallet.goldpay.model.ErrorResponse;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*", allowedHeaders = "*", methods = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT, RequestMethod.DELETE})
public class PaymentController {
    private static final Logger logger = LoggerFactory.getLogger(PaymentController.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private final PaymentService paymentService;
    private final PushPaymentService pushPaymentService;
    private final DemoSettings demoSettings;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher eventPublisher;
    private final SignatureUtils signatureUtils;
    private final String clientId;

    @Autowired
    public PaymentController(
            PaymentService paymentService,
            PushPaymentService pushPaymentService,
            DemoSettings demoSettings,
            EntityManager entityManager,
            ApplicationEventPublisher eventPublisher,
            SignatureUtils signatureUtils,
            @Value("${alipay.client.id}") String clientId) {
        this.paymentService = paymentService;
        this.pushPaymentService = pushPaymentService;
        this.demoSettings = demoSettings;
        this.entityManager = entityManager;
        this.eventPublisher = eventPublisher;
        this.signatureUtils = signatureUtils;
        this.clientId = clientId;
    }

    @PostMapping("/pay")
    public ResponseEntity<?> processPayment(@RequestBody payRequest request) {
        try {
            logger.info("====================== Payment Request Received ======================");
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));

            if (request == null) {
                logger.error("Payment request is null");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "PARAM_ILLEGAL")
                ));
            }

            // Validate required fields
            if(request.getPaymentRequestId() == null || request.getPaymentRequestId().isEmpty()) {
                logger.error("Payment Request ID is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Payment Request ID is required")
                ));
            }
            if (request.getOrder() == null) {
                logger.error("Order is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Order is required")
                ));
            }
            if (request.getOrder().getReferenceOrderId() == null || request.getOrder().getReferenceOrderId().isEmpty()) {
                logger.error("Reference Order ID is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Reference Order ID is required")
                ));
            }
            if (request.getOrder().getOrderAmount() == null) {
                logger.error("Order Amount is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Order Amount is required")
                ));
            }
            if (request.getOrder().getOrderAmount().getValue() == null || request.getOrder().getOrderAmount().getValue().isEmpty()) {
                logger.error("Order Amount value is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Order Amount is required")
                ));
            }
            if (request.getOrder().getOrderAmount().getCurrency() == null || request.getOrder().getOrderAmount().getCurrency().isEmpty()) {
                logger.error("Order Currency is required");
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Order Currency is required")
                ));
            }

            // Process payment
            payResponse response = paymentService.processPayment(request);
            logger.info("Payment processed successfully. Response: " + objectMapper.writeValueAsString(response));

            if(response.getResult().getResultCode().equals("ORDER_IS_CLOSED")){
                String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
                String signature = signatureUtils.generateSignature("POST", "/api/pay", time, objectMapper.writeValueAsString(response));

                HttpHeaders responseHeaders = new HttpHeaders();
                responseHeaders.setContentType(MediaType.APPLICATION_JSON);
                responseHeaders.set("Response-Time", time);
                responseHeaders.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
                responseHeaders.set("Client-Id", clientId);
                responseHeaders.set("Content-Type", "application/json; charset=UTF-8");
                return new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);
            }

            String query = "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId";
            Query dbQuery = entityManager.createQuery(query);
            dbQuery.setParameter("paymentRequestId", request.getPaymentRequestId());
            List<TransactionInfo> transactions = dbQuery.getResultList();
                
            String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
            String signature = signatureUtils.generateSignature("POST", "/api/pay", time, objectMapper.writeValueAsString(response));

            // Return the response with the same headers
            HttpHeaders responseHeaders = new HttpHeaders();
            responseHeaders.setContentType(MediaType.APPLICATION_JSON);
            responseHeaders.set("Response-Time", time);
            responseHeaders.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
            responseHeaders.set("Client-Id", clientId);
            responseHeaders.set("Content-Type", "application/json; charset=UTF-8");

            ResponseEntity<payResponse> responseEntity = new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);

            // Publish event for async notification
            eventPublisher.publishEvent(new PaymentCompletedEvent(request.getPaymentRequestId(), response));

            return new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);
        } catch (Exception e) {
            logger.error("Error processing payment {}", request == null ? null : request.getPaymentRequestId(), e);
            return ResponseEntity.ok(new payResponse(
                new payResponse.Result("UNKNOWN", "U", "ERROR: " + e.getMessage())
            ));
        }
    }

    @GetMapping("/payment/status/{paymentMethodId}")   //MPP FE to call this API
    public ResponseEntity<?> getPaymentStatus(@PathVariable String paymentMethodId) {
        try {
            logger.info("Checking payment status for request ID: " + paymentMethodId);
            
            // Query the transaction status from database
            String query = "SELECT t FROM TransactionInfo t WHERE t.paymentMethodId = :paymentMethodId";
            Query dbQuery = entityManager.createQuery(query);
            dbQuery.setParameter("paymentMethodId", paymentMethodId);
            List<TransactionInfo> transactions = dbQuery.getResultList();
            paymentService.logQueryResults(query, new Object[]{dbQuery}, transactions.size(), transactions);

            
            if (transactions.isEmpty()) {
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("PENDING", "P", "Payment request not found or still pending"),
                    paymentMethodId
                ));
            }
            
            TransactionInfo transaction = transactions.get(0);
            String status = transaction.getTransactionStatus();

            if ("SUCCESS".equals(status)) {
               return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("SUCCESS", "S", "Payment completed successfully"),
                    transaction.getPaymentRequestId()
                ));
            } else if ("FAILED".equals(status)) {
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("FAILED", "F", "Payment failed"),
                    transaction.getPaymentRequestId()
                ));
            } else {
                return ResponseEntity.ok(new payResponse(
                    new payResponse.Result("PENDING", "P", "Payment is still processing"),
                    paymentMethodId
                ));
            }
        } catch (Exception e) {
            logger.error("Error checking payment status: " + e.getMessage(), e);
            return ResponseEntity.ok(new payResponse(
                new payResponse.Result("UNKNOWN", "U", "ERROR: " + e.getMessage())
            ));
        }
    }


    @PostMapping("/inquiryPayment") //A+ to call this API
    public ResponseEntity<?> inquiryPayment(@RequestBody payRequest request) {
        try {
            logger.info("=== Inquiry Payment Request Received ===");
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));
            

            if (request == null) {
                logger.error("Payment request is null");
                return ResponseEntity.ok(new inquiryResponse(
                    new inquiryResponse.Result("SUCCESS", "S", "successful"),
                    new inquiryResponse.PaymentResult("FAILED", "F", "Invalid request body"),
                    null
                ));
            }

            String paymentRequestId = request.getPaymentRequestId();
            if(paymentRequestId == null || paymentRequestId.isEmpty()) {
                logger.error("Payment request ID is null or empty");
                return ResponseEntity.ok(new inquiryResponse(
                    new inquiryResponse.Result("SUCCESS", "S", "successful"),
                    new inquiryResponse.PaymentResult("FAILED", "F", "Payment request ID is required"),
                    null
                ));
            }

            // Query the transaction status from database
            String checkTransactionQuery = "SELECT t FROM TransactionInfo t WHERE t.paymentRequestId = :paymentRequestId";
            Query query = entityManager.createQuery(checkTransactionQuery);
            query.setParameter("paymentRequestId", paymentRequestId);
            List<TransactionInfo> existingTransactions = query.getResultList();
            paymentService.logQueryResults(checkTransactionQuery, new Object[]{query}, existingTransactions.size(), existingTransactions);

            inquiryResponse response = new inquiryResponse();

            String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
            
            if(existingTransactions.isEmpty()) {
                logger.error("Payment request not found");

                response.setResult(new inquiryResponse.Result("ORDER_NOT_EXIST", "F", "ORDER_NOT_EXIST"));
            }else{
                TransactionInfo transactionInfo = existingTransactions.get(0);
                String status = transactionInfo.getTransactionStatus();
                if("SUCCESS".equals(status)) {
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                    response.setPaymentTime(transactionInfo.getInitialTransactionDate());
                    response.setCustomerId(transactionInfo.getUserId());
                    response.setPaymentAmount(new inquiryResponse.PaymentAmount(transactionInfo.getPaymentAmount().toString(), transactionInfo.getPaymentAmountCurrency()));
                    response.setPayToAmount(new inquiryResponse.PayToAmount(transactionInfo.getPayToAmount().toString(), transactionInfo.getPayToAmountCurrency()));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("SUCCESS", "S", transactionInfo.getPaymentDescription()));
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                }else if("FAILED".equals(status)) {
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("FAILED", "F", "Payment failed"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }else if("PENDING".equals(status)) {
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("PAYMENT_IN_PROCESS", "U", "Payment is still processing"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }else if("CANCELLED".equals(status)) {
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("ORDER_IS_CLOSED", "F", "Order is closed"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }else if("KYC_FAILED".equals(status)){
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("USER_KYC_NOT_QUALIFIED", "F", "USER_KYC_NOT_QUALIFIED"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }else if("USER_BALANCE_NOT_ENOUGH".equals(status)){
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("USER_BALANCE_NOT_ENOUGH", "F", "USER_BALANCE_NOT_ENOUGH"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }else{
                    response.setResult(new inquiryResponse.Result("SUCCESS", "S", "successful"));
                    response.setPaymentResult(new inquiryResponse.PaymentResult("UNKNOWN", "U", "Payment status is unknown"));
                    response.setPaymentId(transactionInfo.getTransactionId().toString());
                }
            }

            String signature = signatureUtils.generateSignature("POST", "/api/inquiryPayment", time, objectMapper.writeValueAsString(response));

            // Return the response with the same headers
            HttpHeaders responseHeaders = new HttpHeaders();
            responseHeaders.setContentType(MediaType.APPLICATION_JSON);
            responseHeaders.set("Response-Time", time);
            responseHeaders.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
            responseHeaders.set("Client-Id", clientId);
            responseHeaders.set("Content-Type", "application/json; charset=UTF-8");
            return new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);
        } catch (Exception e) {
            logger.error("Error processing inquiry payment: " + e.getMessage(), e);
            return ResponseEntity.ok(new inquiryResponse(
                new inquiryResponse.Result("SUCCESS", "S", "successful"),
                new inquiryResponse.PaymentResult("UNKNOWN", "U", "ERROR: " + e.getMessage()),
                null
            ));
        }
    }

    @PostMapping("/refund")
    public ResponseEntity<?> refund(@RequestBody refundRequest request) {
        try {
            logger.info("====================== Refund Request Received ======================");
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));

            refundResponse response = paymentService.processRefund(request);
            logger.info("Refund processed successfully. Response: " + objectMapper.writeValueAsString(response));

            String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
            String signature = signatureUtils.generateSignature("POST", "/api/refund", time, objectMapper.writeValueAsString(response));

            // Return the response with the same headers
            HttpHeaders responseHeaders = new HttpHeaders();
            responseHeaders.setContentType(MediaType.APPLICATION_JSON);
            responseHeaders.set("Response-Time", time);
            responseHeaders.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
            responseHeaders.set("Client-Id", clientId);
            responseHeaders.set("Content-Type", "application/json; charset=UTF-8");

            ResponseEntity<refundResponse> responseEntity = new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);

            return new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);
        } catch (Exception e) {
            logger.error("Error processing refund: " + e.getMessage(), e);
            logger.error("Stack trace: ", e);
            return ResponseEntity.ok(new refundResponse(
                new refundResponse.Result("UNKNOWN", "U", "ERROR: " + e.getMessage())
            ));
        }
    }

    @PostMapping("/cancel")
    public ResponseEntity<?> cancel(@RequestBody cancelRequest request) {
        try {
            logger.info("====================== Cancel Request Received ======================");
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));

            cancelResponse response = paymentService.processCancel(request);
            logger.info("Cancel processed successfully. Response: " + objectMapper.writeValueAsString(response));

            String time = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00")).format(Instant.now());
            String signature = signatureUtils.generateSignature("POST", "/api/cancel", time, objectMapper.writeValueAsString(response));

            // Return the response with the same headers
            HttpHeaders responseHeaders = new HttpHeaders();
            responseHeaders.setContentType(MediaType.APPLICATION_JSON);
            responseHeaders.set("Response-Time", time);
            responseHeaders.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
            responseHeaders.set("Client-Id", clientId);
            responseHeaders.set("Content-Type", "application/json; charset=UTF-8");

            ResponseEntity<cancelResponse> responseEntity = new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);

            return new ResponseEntity<>(response, responseHeaders, HttpStatus.OK);
        } catch (Exception e) {
            logger.error("Error processing cancel: " + e.getMessage(), e);
            cancelResponse response = new cancelResponse();
            response.getResult().setResultCode("UNKNOWN");
            response.getResult().setResultStatus("U");
            response.getResult().setResultMessage("ERROR: " + e.getMessage());
            return ResponseEntity.ok(response);
        }
    }

    @PostMapping("/payments/process-qr")
    public ResponseEntity<?> processQRCode(@RequestBody QRCodeRequest request) {
        String codeValue = request == null ? null : request.getCodeValue();
        logger.info("POST /api/payments/process-qr customerId={} codeValue={}",
                request == null ? null : request.getCustomerId(),
                codeValue == null || codeValue.length() <= 80 ? codeValue : codeValue.substring(0, 80) + "…");
        try {
            PaymentResponse response = demoSettings.getMode() == DemoSettings.Mode.PUSH
                    ? pushPaymentService.prepare(request)
                    : paymentService.processQRCode(request);
            logger.info("process-qr -> mode={} status={} paymentRequestId={}",
                    demoSettings.getMode(), response.getStatus(), response.getPaymentRequestId());
            return ResponseEntity.ok(response);
        } catch (PaymentProcessingException e) {
            logger.warn("process-qr rejected [{}]: {}", e.getResultCode(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", e.getResultCode(), e.getMessage()));
        } catch (Exception e) {
            logger.error("process-qr failed", e);
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", "PROCESS_FAIL", e.getMessage()));
        }
    }

    @PostMapping("/payments/scanQRPayment")
    public ResponseEntity<?> scanQRPayment(@RequestBody QRPayRequest request) {
        String paymentRequestId = request == null ? null : request.getPaymentRequestId();
        logger.info("POST /api/payments/scanQRPayment paymentRequestId={}", paymentRequestId);
        try {
            QRPayResponse response = paymentService.completeScanQRPayment(paymentRequestId);
            logger.info("scanQRPayment -> {} ({})", response.getPaymentResult(), response.getPaymentId());
            return ResponseEntity.ok(response);
        } catch (PaymentProcessingException e) {
            logger.warn("scanQRPayment rejected [{}]: {}", e.getResultCode(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", e.getResultCode(), e.getMessage()));
        } catch (Exception e) {
            logger.error("scanQRPayment failed", e);
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", "PROCESS_FAIL", e.getMessage()));
        }
    }

}
