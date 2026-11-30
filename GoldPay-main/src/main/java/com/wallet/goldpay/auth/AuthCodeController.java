package com.wallet.goldpay.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Client-facing half of the CN QR flow: the GoldPay app asks this endpoint
 * for an auth code, then returns it to the Alipay+ client SDK.
 *
 * <p>Also exposes read-only views used by the web portal so the whole
 * handshake is observable while testing with a real device.
 */
@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*", allowedHeaders = "*",
        methods = {RequestMethod.GET, RequestMethod.POST, RequestMethod.DELETE})
public class AuthCodeController {

    private static final Logger logger = LoggerFactory.getLogger(AuthCodeController.class);

    private final AuthCodeService authCodeService;

    public AuthCodeController(AuthCodeService authCodeService) {
        this.authCodeService = authCodeService;
    }

    /** Step 4 of the CN QR flow: client → backend, returns a 28177813… code. */
    @PostMapping("/authCode")
    public ResponseEntity<AuthCodeResponse> issueAuthCode(@RequestBody(required = false) AuthCodeRequest request) {
        logger.info("POST /api/authCode customerId={} authClientId={} scopes={}",
                request == null ? null : request.getCustomerId(),
                request == null ? null : request.getAuthClientId(),
                request == null ? null : request.getScopes());
        try {
            return ResponseEntity.ok(authCodeService.issueAuthCode(request));
        } catch (AuthException e) {
            logger.warn("Auth code request rejected [{}]: {}", e.getResultCode(), e.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                    .body(AuthCodeResponse.failure(e.getResultCode(), e.getMessage()));
        } catch (Exception e) {
            logger.error("Auth code request failed", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(AuthCodeResponse.failure("UNKNOWN_EXCEPTION", e.getMessage()));
        }
    }

    /** Portal view: recently issued codes and whether they were consumed. */
    @GetMapping("/authCode/recent")
    public Map<String, Object> recentAuthCodes(@RequestParam(defaultValue = "20") int limit) {
        List<Map<String, Object>> rows = authCodeService.recentAuthCodes(limit).stream()
                .map(record -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("authCode", record.getAuthCode());
                    row.put("customerId", record.getCustomerId());
                    row.put("authClientId", record.getAuthClientId());
                    row.put("scopes", record.getScopes());
                    row.put("createdAt", AuthTime.format(record.getCreatedAt()));
                    row.put("expiresAt", AuthTime.format(record.getExpiresAt()));
                    row.put("used", record.isUsed());
                    row.put("usedAt", record.getUsedAt() == null ? null : AuthTime.format(record.getUsedAt()));
                    return row;
                })
                .collect(Collectors.toList());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("authCodePrefix", AuthCodeService.AUTH_CODE_PREFIX);
        body.put("authCodeTtlSeconds", AuthCodeService.AUTH_CODE_TTL.toSeconds());
        body.put("accessTokenTtlSeconds", AuthCodeService.ACCESS_TOKEN_TTL.toSeconds());
        body.put("refreshTokenTtlSeconds", AuthCodeService.REFRESH_TOKEN_TTL.toSeconds());
        body.put("codes", rows);
        return body;
    }

    /** Portal view: issued token pairs, in full so they can be copied for testing. */
    @GetMapping("/authCode/tokens")
    public Map<String, Object> recentTokens(@RequestParam(defaultValue = "20") int limit) {
        List<Map<String, Object>> rows = authCodeService.recentTokens(limit).stream()
                .map(token -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("accessToken", token.getAccessToken());
                    row.put("refreshToken", token.getRefreshToken());
                    row.put("customerId", token.getCustomerId());
                    row.put("authClientId", token.getAuthClientId());
                    row.put("issuedAt", AuthTime.format(token.getIssuedAt()));
                    row.put("accessTokenExpiryTime", AuthTime.format(token.getAccessTokenExpiresAt()));
                    row.put("refreshTokenExpiryTime", AuthTime.format(token.getRefreshTokenExpiresAt()));
                    row.put("revoked", token.isRevoked());
                    return row;
                })
                .collect(Collectors.toList());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("tokens", rows);
        return body;
    }

    /** Portal action: wipe demo code/token state (useful before a live test). */
    @RequestMapping(value = "/authCode/store", method = RequestMethod.DELETE)
    public Map<String, Object> clearStore() {
        authCodeService.clear();
        logger.info("Auth code/token store cleared from portal");
        return Map.of("result", Map.of(
                "resultCode", "SUCCESS",
                "resultStatus", "S",
                "resultMessage", "Auth code and token store cleared"));
    }
}
