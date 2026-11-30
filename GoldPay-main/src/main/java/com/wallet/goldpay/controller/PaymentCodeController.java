package com.wallet.goldpay.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.wallet.goldpay.model.PaymentCodeRequest;
import com.wallet.goldpay.model.PaymentCodeResponse;
import com.wallet.goldpay.service.PaymentCodeService;
import com.fasterxml.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/payment")
public class PaymentCodeController {
    private static final Logger logger = LoggerFactory.getLogger(PaymentCodeController.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private PaymentCodeService paymentCodeService;

    @GetMapping("/generate")
    public ResponseEntity<?> generatePaymentCode(
            @RequestParam String region,
            @RequestParam String customerId,
            @RequestParam String codeQuantity,
            @RequestParam(required = false) String deviceTokenId) {
        try {
            logger.info("=== Payment Code Generation Request Received ===");
            
            PaymentCodeRequest request = new PaymentCodeRequest();
            request.setRegion(region);
            request.setCustomerId(customerId);
            request.setCodeQuantity(codeQuantity);
            
            PaymentCodeRequest.Env env = new PaymentCodeRequest.Env();
            env.setDeviceTokenId(deviceTokenId != null ? deviceTokenId : customerId);
            request.setEnv(env);
            
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));
            logger.info("Region: " + request.getRegion());
            logger.info("Customer ID: " + request.getCustomerId());
            logger.info("Code Quantity: " + request.getCodeQuantity());
            logger.info("Device Token ID: " + request.getDeviceTokenId());
            
            PaymentCodeResponse response = paymentCodeService.generatePaymentCode(request);
            logOutcome(response);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Error generating payment code: " + e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to generate payment code: " + e.getMessage());
        }
    }

    @PostMapping("/generate")
    public ResponseEntity<?> generatePaymentCode(@RequestBody PaymentCodeRequest request) {
        try {
            logger.info("=== Payment Code Generation Request Received ===");
            logger.info("Raw request body: " + objectMapper.writeValueAsString(request));
            
            if (request == null) {
                logger.error("PaymentCodeRequest is null");
                return ResponseEntity.badRequest().body("Invalid request body");
            }
            
            logger.info("Region: " + request.getRegion());
            logger.info("Customer ID: " + request.getCustomerId());
            logger.info("Code Quantity: " + request.getCodeQuantity());
            logger.info("Device Token ID: " + request.getDeviceTokenId());
            
            PaymentCodeResponse response = paymentCodeService.generatePaymentCode(request);
            logOutcome(response);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Error generating payment code: " + e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to generate payment code: " + e.getMessage());
        }
    }

    /** One line that says what A+ actually returned, not just "success". */
    private static void logOutcome(PaymentCodeResponse response) {
        int count = response.getPaymentCodeInfoList() == null ? 0 : response.getPaymentCodeInfoList().size();
        if (response.getResult() != null && "S".equals(response.getResult().getResultStatus())) {
            logger.info("Payment code generated successfully ({} code(s))", count);
        } else {
            logger.warn("Payment code generation failed: {} {} \"{}\"",
                    response.getResult() == null ? null : response.getResult().getResultCode(),
                    response.getResult() == null ? null : response.getResult().getResultStatus(),
                    response.getResult() == null ? null : response.getResult().getResultMessage());
        }
    }
}