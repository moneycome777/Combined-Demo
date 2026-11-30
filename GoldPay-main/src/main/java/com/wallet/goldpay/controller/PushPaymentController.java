package com.wallet.goldpay.controller;

import com.wallet.goldpay.exception.PaymentProcessingException;
import com.wallet.goldpay.model.ErrorResponse;
import com.wallet.goldpay.model.pushConfirmRequest;
import com.wallet.goldpay.model.pushNotifyRequest;
import com.wallet.goldpay.model.pushNotifyResponse;
import com.wallet.goldpay.model.pushPaymentResult;
import com.wallet.goldpay.service.PushPaymentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * Push-mode endpoints.
 *
 * <pre>
 * POST /api/payments/push            confirm the amount page → pushPayment
 * GET  /api/payments/push/{id}       local status (polled by the app)
 * POST /api/payments/push/inquiry    ask Alipay+ via inquiryPushPayment
 * POST /api/notifyPushPayment        Alipay+ → MPP final result
 * </pre>
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*", allowedHeaders = "*",
        methods = {RequestMethod.GET, RequestMethod.POST})
public class PushPaymentController {

    private static final Logger logger = LoggerFactory.getLogger(PushPaymentController.class);

    private final PushPaymentService pushPaymentService;

    public PushPaymentController(PushPaymentService pushPaymentService) {
        this.pushPaymentService = pushPaymentService;
    }

    @PostMapping("/payments/push")
    public ResponseEntity<?> confirm(@RequestBody pushConfirmRequest request) {
        String paymentId = request == null ? null : request.getPaymentId();
        logger.info("POST /api/payments/push paymentId={} amount={} {}",
                paymentId, request == null ? null : request.getAmount(),
                request == null ? null : request.getCurrency());
        try {
            pushPaymentResult result = pushPaymentService.confirm(request);
            logger.info("pushPayment -> {} paymentId={} paymentRequestId={}",
                    result.getStatus(), result.getPaymentId(), result.getPaymentRequestId());
            return ResponseEntity.ok(result);
        } catch (PaymentProcessingException e) {
            logger.warn("pushPayment rejected [{}]: {}", e.getResultCode(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", e.getResultCode(), e.getMessage()));
        } catch (Exception e) {
            logger.error("pushPayment failed", e);
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", "PROCESS_FAIL", e.getMessage()));
        }
    }

    @GetMapping("/payments/push/{paymentId}")
    public ResponseEntity<?> status(@PathVariable String paymentId) {
        try {
            return ResponseEntity.ok(pushPaymentService.status(paymentId));
        } catch (PaymentProcessingException e) {
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", e.getResultCode(), e.getMessage()));
        }
    }

    @PostMapping("/payments/push/inquiry")
    public ResponseEntity<?> inquiry(@RequestBody Map<String, String> request) {
        String paymentId = request == null ? null : request.get("paymentId");
        logger.info("POST /api/payments/push/inquiry paymentId={}", paymentId);
        try {
            pushPaymentResult result = pushPaymentService.inquire(paymentId);
            logger.info("inquiryPushPayment -> {} paymentId={}", result.getStatus(), result.getPaymentId());
            return ResponseEntity.ok(result);
        } catch (PaymentProcessingException e) {
            logger.warn("inquiryPushPayment rejected [{}]: {}", e.getResultCode(), e.getMessage());
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", e.getResultCode(), e.getMessage()));
        } catch (Exception e) {
            logger.error("inquiryPushPayment failed", e);
            return ResponseEntity.badRequest()
                    .body(new ErrorResponse("ERROR", "PROCESS_FAIL", e.getMessage()));
        }
    }

    /**
     * Alipay+ calls this after the payment reaches a final state. A non-SUCCESS
     * reply makes Alipay+ retry (up to 7 times), so an unknown paymentId is
     * answered with ORDER_NOT_EXIST only for local/simulated calls.
     */
    @PostMapping("/notifyPushPayment")
    public pushNotifyResponse notifyPushPayment(@RequestBody pushNotifyRequest request) {
        logger.info("POST /api/notifyPushPayment paymentId={} paymentRequestId={} result={}",
                request == null ? null : request.getPaymentId(),
                request == null ? null : request.getPaymentRequestId(),
                request == null || request.getPaymentResult() == null
                        ? null : request.getPaymentResult().getResultStatus());
        try {
            return pushPaymentService.handleNotification(request);
        } catch (Exception e) {
            logger.error("notifyPushPayment failed", e);
            return new pushNotifyResponse("PROCESS_FAIL", "F", e.getMessage());
        }
    }
}
