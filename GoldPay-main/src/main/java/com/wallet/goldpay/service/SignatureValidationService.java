package com.wallet.goldpay.service;

import com.wallet.goldpay.utils.SignatureUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class SignatureValidationService {
    private static final Logger logger = LoggerFactory.getLogger(SignatureValidationService.class);

    private final SignatureUtils signatureUtils;
    
    @Value("${app.security.public-key}")
    private String publicKey;

    public SignatureValidationService(SignatureUtils signatureUtils) {
        this.signatureUtils = signatureUtils;
    }

    /**
     * Verifies if the signature is valid for the given data using the configured public key
     * @param data The original data
     * @param signature The Base64 encoded signature to verify
     * @return true if the signature is valid, false otherwise
     */
    public boolean verifySignature(String data, String signature) {
        try {
            return signatureUtils.verify(data, signature, publicKey);
        } catch (Exception e) {
            logger.error("Error verifying signature: " + e.getMessage());
            throw new RuntimeException("Failed to verify signature", e);
        }
    }

    /**
     * Verifies the signature of HTTP request data
     *
     * @param httpMethod The HTTP method (GET, POST, etc.)
     * @param requestUri The request URI
     * @param requestBody The request body
     * @param clientId The client ID
     * @param requestTime The request time in ISO format with UTC+8 offset
     * @param signature The signature to verify
     * @return true if the signature is valid, false otherwise
     */
    public boolean verifyHttpRequestSignature(String httpMethod, 
                                            String requestUri, 
                                            String requestBody, 
                                            String clientId,
                                            String requestTime,
                                            String signature) {
        logger.debug("Starting signature verification");
        logger.debug("Method: " + httpMethod);
        logger.debug("URI: " + requestUri);
        logger.debug("Client ID: " + clientId);
        logger.debug("Request Time: " + requestTime);
        logger.debug("Signature: " + signature);
        
        try {
            StringBuilder contentToVerify = new StringBuilder();
            contentToVerify.append(httpMethod.toUpperCase()).append(" ").append(requestUri).append("\n");
            contentToVerify.append(clientId).append(".")
                          .append(requestTime).append(".")
                          .append(requestBody != null ? requestBody : "");

            String verificationContent = contentToVerify.toString();
            logger.debug("Content to verify: " + verificationContent);

            boolean isValid = signatureUtils.verify(verificationContent, signature, publicKey);
            logger.debug("Signature verification result: " + isValid);
            
            return isValid;
        } catch (Exception e) {
            logger.error("Error verifying HTTP request signature: " + e.getMessage());
            throw new RuntimeException("Failed to verify HTTP request signature", e);
        }
    }
} 