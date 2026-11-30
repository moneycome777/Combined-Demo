package com.wallet.goldpay.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.wallet.goldpay.utils.SignatureUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Server-facing half of the CN QR flow.
 *
 * <p>Alipay+ calls {@code POST /aps/api/v1/authorizations/applyToken} with the
 * auth code the client obtained via {@code getAuthCode}. The response carries
 * an access token, refresh token and customerId, and is signed with the same
 * RSA key used for the other MPP APIs.
 *
 * <p>While the demo backend is not publicly hosted, the portal can invoke
 * this endpoint directly to prove the contract before Alipay+ is wired in.
 */
@RestController
@CrossOrigin(origins = "*", allowedHeaders = "*", methods = {RequestMethod.POST})
public class ApplyTokenController {

    private static final Logger logger = LoggerFactory.getLogger(ApplyTokenController.class);
    private static final String PATH = "/aps/api/v1/authorizations/applyToken";
    private static final DateTimeFormatter TIME_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssXXX").withZone(ZoneOffset.of("+08:00"));

    private final AuthCodeService authCodeService;
    private final SignatureUtils signatureUtils;
    private final ObjectMapper objectMapper;
    private final String clientId;

    public ApplyTokenController(AuthCodeService authCodeService,
                                SignatureUtils signatureUtils,
                                ObjectMapper objectMapper,
                                @Value("${alipay.client.id}") String clientId) {
        this.authCodeService = authCodeService;
        this.signatureUtils = signatureUtils;
        this.objectMapper = objectMapper;
        this.clientId = clientId;
    }

    @PostMapping(PATH)
    public ResponseEntity<String> applyToken(
            @RequestBody(required = false) ApplyTokenRequest request,
            @RequestHeader(value = "Client-Id", required = false) String requestClientId,
            @RequestHeader(value = "Request-Time", required = false) String requestTime,
            @RequestHeader(value = "Signature", required = false) String requestSignature) {

        logger.info("POST {} grantType={} authCode={} refreshTokenPresent={} (Client-Id={}, Request-Time={}, Signature present={})",
                PATH,
                request == null ? null : request.getGrantType(),
                request == null ? null : request.getAuthCode(),
                request != null && request.getRefreshToken() != null && !request.getRefreshToken().isEmpty(),
                requestClientId,
                requestTime,
                requestSignature != null && !requestSignature.isEmpty());

        ApplyTokenResponse response = authCodeService.applyToken(request);

        String body;
        try {
            body = objectMapper.writeValueAsString(response);
        } catch (Exception e) {
            logger.error("Failed to serialize applyToken response", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }

        String responseTime = TIME_FORMATTER.format(Instant.now());
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Client-Id", clientId);
        headers.set("Response-Time", responseTime);
        try {
            String signature = signatureUtils.generateSignature("POST", PATH, responseTime, body);
            headers.set("Signature", "algorithm=RSA256,keyVersion=1,signature=" + signature);
        } catch (Exception e) {
            // Still return the body: losing the result is worse than an unsigned
            // reply, and the caller logs make the signing failure obvious.
            logger.error("Failed to sign applyToken response: {}", e.getMessage(), e);
        }

        logger.info("applyToken resultCode={} customerId={}",
                response.getResult() == null ? null : response.getResult().getResultCode(),
                response.getCustomerId());
        return new ResponseEntity<>(body, headers, HttpStatus.OK);
    }
}
