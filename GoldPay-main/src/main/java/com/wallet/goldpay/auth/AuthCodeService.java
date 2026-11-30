package com.wallet.goldpay.auth;

import com.wallet.goldpay.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * In-memory store for the CN QR authorization-code flow.
 *
 * <p>Flow:
 * <ol>
 *   <li>GoldPay client calls {@code POST /api/authCode} and receives a code
 *       starting with {@code 28177813} (32 chars total).</li>
 *   <li>The client hands the code to the Alipay+ client SDK
 *       ({@code getAuthCode}).</li>
 *   <li>Alipay+ server calls {@code POST /aps/api/v1/authorizations/applyToken}
 *       with that code and receives an access/refresh token plus customerId.</li>
 * </ol>
 *
 * <p>Everything here is demo state: restarting the app clears codes/tokens,
 * which is acceptable because both are short-lived and re-issued on demand.
 */
@Service
public class AuthCodeService {

    private static final Logger logger = LoggerFactory.getLogger(AuthCodeService.class);

    /** Mandatory prefix for GoldPay auth codes. */
    public static final String AUTH_CODE_PREFIX = "28177813";
    /** Alipay+ accepts up to 32 chars, so the prefix + 24 digits fills it. */
    private static final int AUTH_CODE_LENGTH = 32;

    public static final Duration AUTH_CODE_TTL = Duration.ofMinutes(5);
    public static final Duration ACCESS_TOKEN_TTL = Duration.ofHours(2);
    public static final Duration REFRESH_TOKEN_TTL = Duration.ofDays(30);

    public static final String GRANT_AUTHORIZATION_CODE = "AUTHORIZATION_CODE";
    public static final String GRANT_REFRESH_TOKEN = "REFRESH_TOKEN";

    private final SecureRandom random = new SecureRandom();
    private final Map<String, AuthCodeRecord> authCodes = new ConcurrentHashMap<>();
    private final Map<String, TokenRecord> tokensByAccess = new ConcurrentHashMap<>();
    private final Map<String, TokenRecord> tokensByRefresh = new ConcurrentHashMap<>();

    private final UserRepository userRepository;

    public AuthCodeService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    // ---------------------------------------------------------------------
    // Auth code issuance
    // ---------------------------------------------------------------------

    public AuthCodeResponse issueAuthCode(AuthCodeRequest request) {
        if (request == null || isBlank(request.getCustomerId())) {
            throw new AuthException("PARAM_ILLEGAL", "customerId is required");
        }
        String customerId = request.getCustomerId().trim();
        if (userRepository.findById(customerId).isEmpty()) {
            throw new AuthException("USER_NOT_EXIST", "No GoldPay user with customerId=" + customerId);
        }

        // Housekeeping keeps the demo store bounded without a scheduler.
        purgeExpired(Instant.now());

        Instant now = Instant.now();
        String authCode = generateAuthCode();
        AuthCodeRecord record = new AuthCodeRecord(
                authCode,
                customerId,
                isBlank(request.getAuthClientId()) ? null : request.getAuthClientId().trim(),
                request.getScopes(),
                now,
                now.plus(AUTH_CODE_TTL));
        authCodes.put(authCode, record);

        logger.info("Issued auth code {} for customerId={} (expires in {}s)",
                authCode, customerId, AUTH_CODE_TTL.toSeconds());
        return AuthCodeResponse.success(record, AUTH_CODE_TTL.toSeconds(),
                AuthTime.format(record.getExpiresAt()));
    }

    private String generateAuthCode() {
        StringBuilder builder = new StringBuilder(AUTH_CODE_PREFIX);
        while (builder.length() < AUTH_CODE_LENGTH) {
            builder.append(random.nextInt(10));
        }
        // Astronomically unlikely, but never hand out a duplicate.
        String code = builder.toString();
        while (authCodes.containsKey(code)) {
            code = generateAuthCode();
        }
        return code;
    }

    // ---------------------------------------------------------------------
    // applyToken
    // ---------------------------------------------------------------------

    /**
     * Implements both grant types of the Alipay+ applyToken API. Business
     * failures are returned as an {@link ApplyTokenResponse} with
     * {@code result.resultStatus = F} (Alipay+ reads resultCode), never as
     * an HTTP error, so the caller can log the exact reason.
     */
    public ApplyTokenResponse applyToken(ApplyTokenRequest request) {
        if (request == null || isBlank(request.getGrantType())) {
            return ApplyTokenResponse.failure("PARAM_ILLEGAL", "grantType is required");
        }
        String grantType = request.getGrantType().trim().toUpperCase();
        Instant now = Instant.now();
        try {
            if (GRANT_AUTHORIZATION_CODE.equals(grantType)) {
                return applyWithAuthCode(request, now);
            }
            if (GRANT_REFRESH_TOKEN.equals(grantType)) {
                return applyWithRefreshToken(request, now);
            }
            return ApplyTokenResponse.failure("PARAM_ILLEGAL",
                    "Unsupported grantType=" + request.getGrantType()
                            + " (expected AUTHORIZATION_CODE or REFRESH_TOKEN)");
        } catch (AuthException e) {
            logger.warn("applyToken rejected: code={} message={}", e.getResultCode(), e.getMessage());
            return ApplyTokenResponse.failure(e.getResultCode(), e.getMessage());
        } catch (Exception e) {
            logger.error("applyToken failed unexpectedly", e);
            return ApplyTokenResponse.failure("UNKNOWN_EXCEPTION", e.getMessage());
        }
    }

    private ApplyTokenResponse applyWithAuthCode(ApplyTokenRequest request, Instant now) {
        if (isBlank(request.getAuthCode())) {
            throw new AuthException("PARAM_ILLEGAL", "authCode is required when grantType=AUTHORIZATION_CODE");
        }
        String authCode = request.getAuthCode().trim();
        AuthCodeRecord record = authCodes.get(authCode);
        if (record == null) {
            throw new AuthException("INVALID_AUTHORIZATION_CODE",
                    "Unknown authCode " + authCode + " (was it issued by this server instance?)");
        }
        if (record.isExpired(now)) {
            throw new AuthException("AUTHORIZATION_CODE_EXPIRED",
                    "authCode " + authCode + " expired at " + AuthTime.format(record.getExpiresAt()));
        }
        if (!record.markUsed(now)) {
            throw new AuthException("INVALID_AUTHORIZATION_CODE",
                    "authCode " + authCode + " was already used at " + AuthTime.format(record.getUsedAt()));
        }
        if (userRepository.findById(record.getCustomerId()).isEmpty()) {
            throw new AuthException("USER_NOT_EXIST", "User " + record.getCustomerId() + " no longer exists");
        }

        TokenRecord token = issueToken(record.getCustomerId(), record.getAuthClientId(), now);
        logger.info("applyToken OK (AUTHORIZATION_CODE): customerId={} accessToken={} refreshToken={}",
                token.getCustomerId(), token.getAccessToken(), token.getRefreshToken());
        return ApplyTokenResponse.success(token, request.getPassThroughInfo());
    }

    private ApplyTokenResponse applyWithRefreshToken(ApplyTokenRequest request, Instant now) {
        if (isBlank(request.getRefreshToken())) {
            throw new AuthException("PARAM_ILLEGAL", "refreshToken is required when grantType=REFRESH_TOKEN");
        }
        TokenRecord existing = tokensByRefresh.get(request.getRefreshToken().trim());
        if (existing == null || existing.isRevoked()) {
            throw new AuthException("INVALID_REFRESH_TOKEN", "refreshToken is unknown or revoked");
        }
        if (!now.isBefore(existing.getRefreshTokenExpiresAt())) {
            throw new AuthException("REFRESH_TOKEN_EXPIRED",
                    "refreshToken expired at " + AuthTime.format(existing.getRefreshTokenExpiresAt()));
        }

        // Rotate: the old pair is revoked so a leaked refresh token only works once.
        existing.revoke();
        tokensByAccess.remove(existing.getAccessToken());
        tokensByRefresh.remove(existing.getRefreshToken());

        TokenRecord token = issueToken(existing.getCustomerId(), existing.getAuthClientId(), now);
        logger.info("applyToken OK (REFRESH_TOKEN): customerId={} newAccessToken={} newRefreshToken={}",
                token.getCustomerId(), token.getAccessToken(), token.getRefreshToken());
        return ApplyTokenResponse.success(token, request.getPassThroughInfo());
    }

    private TokenRecord issueToken(String customerId, String authClientId, Instant now) {
        TokenRecord token = new TokenRecord(
                "GPAT_" + UUID.randomUUID().toString().replace("-", ""),
                "GPRT_" + UUID.randomUUID().toString().replace("-", ""),
                customerId,
                authClientId,
                now,
                now.plus(ACCESS_TOKEN_TTL),
                now.plus(REFRESH_TOKEN_TTL));
        tokensByAccess.put(token.getAccessToken(), token);
        tokensByRefresh.put(token.getRefreshToken(), token);
        return token;
    }

    // ---------------------------------------------------------------------
    // Portal / diagnostics views
    // ---------------------------------------------------------------------

    public List<AuthCodeRecord> recentAuthCodes(int limit) {
        return authCodes.values().stream()
                .sorted(Comparator.comparing(AuthCodeRecord::getCreatedAt).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    public List<TokenRecord> recentTokens(int limit) {
        return new ArrayList<>(tokensByAccess.values()).stream()
                .sorted(Comparator.comparing(TokenRecord::getIssuedAt).reversed())
                .limit(limit)
                .collect(Collectors.toList());
    }

    public Optional<AuthCodeRecord> findAuthCode(String authCode) {
        return Optional.ofNullable(authCodes.get(authCode));
    }

    public void clear() {
        authCodes.clear();
        tokensByAccess.clear();
        tokensByRefresh.clear();
    }

    private void purgeExpired(Instant now) {
        authCodes.entrySet().removeIf(entry ->
                entry.getValue().isExpired(now) && entry.getValue().isUsed());
        tokensByRefresh.entrySet().removeIf(entry -> {
            TokenRecord token = entry.getValue();
            if (now.isBefore(token.getRefreshTokenExpiresAt()) && !token.isRevoked()) {
                return false;
            }
            tokensByAccess.remove(token.getAccessToken());
            return true;
        });
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

}
