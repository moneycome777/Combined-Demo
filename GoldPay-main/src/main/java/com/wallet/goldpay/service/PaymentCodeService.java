package com.wallet.goldpay.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.wallet.goldpay.model.PaymentCodeRequest;
import com.wallet.goldpay.model.PaymentCodeResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.goldpay.utils.SignatureUtils;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

@Service
public class PaymentCodeService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentCodeService.class);
    private static final String PATH = "/aps/api/v1/codes/getPaymentCode";
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00"));

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SignatureUtils signatureUtils;
    private final RestTemplate restTemplate;
    private final String clientId;
    private final String apiUrl;

    public PaymentCodeService(SignatureUtils signatureUtils,
                              RestTemplate restTemplate,
                              @Value("${alipay.client.id}") String clientId,
                              @Value("${alipay.api.url}") String apiUrl) {
        this.signatureUtils = signatureUtils;
        this.restTemplate = restTemplate;
        this.clientId = clientId;
        this.apiUrl = apiUrl;
    }

    public PaymentCodeResponse generatePaymentCode(PaymentCodeRequest request) throws Exception {
        if (request == null || isBlank(request.getCustomerId()) || isBlank(request.getRegion())) {
            throw new IllegalArgumentException("region and customerId are required");
        }

        // Request-Time must be the actual wall clock in the signing timezone.
        // The previous `Instant.now().toString().replace("Z", "+08:00")` kept
        // the UTC clock and only relabeled it, producing times 8 hours in the
        // past that Alipay+ rejects as expired.
        String requestTime = TIME_FORMATTER.format(Instant.now());
        String bodyString = objectMapper.writeValueAsString(request);
        String signature = signatureUtils.generateSignature("POST", PATH, requestTime, bodyString);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Client-Id", clientId);
        headers.set("Request-Time", requestTime);
        headers.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);

        HttpEntity<String> entity = new HttpEntity<>(bodyString, headers);
        logger.info("POST {}{} customerId={} codeQuantity={}", apiUrl, PATH,
                request.getCustomerId(), request.getCodeQuantity());

        try {
            ResponseEntity<PaymentCodeResponse> response = restTemplate.exchange(
                    apiUrl + PATH, HttpMethod.POST, entity, PaymentCodeResponse.class);

            PaymentCodeResponse body = response.getBody();
            if (body == null) {
                throw new IllegalStateException("getPaymentCode returned an empty body");
            }
            if (body.getResult() != null) {
                logger.info("getPaymentCode result: {} {} \"{}\"",
                        body.getResult().getResultStatus(),
                        body.getResult().getResultCode(),
                        body.getResult().getResultMessage());
            }
            return body;
        } catch (HttpStatusCodeException e) {
            logger.error("getPaymentCode HTTP {}: {}", e.getRawStatusCode(), e.getResponseBodyAsString());
            throw e;
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
