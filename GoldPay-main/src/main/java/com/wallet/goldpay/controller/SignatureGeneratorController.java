package com.wallet.goldpay.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.wallet.goldpay.model.SignatureGenRequest;
import com.wallet.goldpay.model.SignatureGenResponse;
import com.wallet.goldpay.utils.SignatureGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;

@RestController
@RequestMapping("/api/signature")
public class SignatureGeneratorController {
    private static final Logger logger = LoggerFactory.getLogger(SignatureGeneratorController.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Autowired
    private SignatureGenerator signatureGenerator;

    @PostMapping("/generate")
    public ResponseEntity<?> signatureGenerator(@RequestBody SignatureGenRequest request) {
        try {
            logger.info("=== Signature Generation Request Received ===");
            
            if (request == null) {
                logger.error("SignatureGenRequest is null");
                return ResponseEntity.badRequest().body("Invalid request body");
            }

            // Convert body object to JSON string
            String bodyJsonString = objectMapper.writeValueAsString(request.getBody());

            logger.info("Signing {} {} for client {} at {} (body {} chars)",
                    request.getMethod(), request.getPath(), request.getClientId(),
                    request.getRequestTime(), bodyJsonString.length());
            logger.debug("String-to-sign body: {}", bodyJsonString);

            String signature = signatureGenerator.signatureGenerator(request.getMethod(), request.getPath(), request.getClientId(), request.getRequestTime(), bodyJsonString);
            
            SignatureGenResponse response = new SignatureGenResponse();
            response.setSignature(signature);
            
            logger.info("Signature generated successfully");
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            logger.error("Error generating signature: " + e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to generate signature: " + e.getMessage());
        }
    }
} 